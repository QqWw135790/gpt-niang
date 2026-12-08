package io.github.gptniang

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

internal class PetView(context: Context, private val host: Host) : View(context) {
    interface Host {
        fun position(): PetState.Position
        fun move(x: Int, y: Int)
        fun finishDrag()
        fun walkDirection(): Int
        fun showMenu()
        fun dismissMenu()
    }

    private enum class Pose(val duration: Long) {
        IDLE(0), BLINK(190), WALK(1_450), NUDGE(720), PETTED(900), SLEEP(0)
    }

    private val texture = BitmapFactory.decodeResource(resources, R.drawable.dragon_idle)
    private var custom: Bitmap? = null
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val effectPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(106, 72, 148)
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    private val destination = RectF()
    private val mesh = FloatArray((MESH_COLUMNS + 1) * (MESH_ROWS + 1) * 2)
    private val configuration = ViewConfiguration.get(context)
    private val slop = configuration.scaledTouchSlop
    private var screenActive = false
    private var touching = false
    private var longPressed = false
    private var gesture = PetState.Gesture.WAITING
    private var startedInHead = false
    private var origin = PetState.Position(0, 0)
    private var downX = 0f
    private var downY = 0f
    private var lastInteraction = SystemClock.elapsedRealtime()
    private var nextWalk = lastInteraction + WALK_INTERVAL
    private var pose = Pose.IDLE
    private var poseStart = SystemClock.uptimeMillis()
    private var walkStart = origin
    private var walkDistance = 0
    private var initialWalkDirection = 1

    private val longPress = Runnable {
        if (touching && gesture == PetState.Gesture.WAITING) {
            longPressed = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            host.showMenu()
        }
    }
    private val pulse = object : Runnable {
        override fun run() {
            if (!screenActive) return
            val animationTime = SystemClock.uptimeMillis()
            if (pose.duration > 0) {
                if (pose == Pose.WALK) {
                    val fraction = ((animationTime - poseStart).toFloat() / pose.duration).coerceIn(0f, 1f)
                    host.move(walkStart.x + (walkDistance * fraction).toInt(), walkStart.y)
                }
                if (animationTime - poseStart >= pose.duration) {
                    settleIdle()
                    return
                }
                invalidate()
                postDelayed(this, FRAME_MS)
                return
            }
            if (touching || pose == Pose.SLEEP) return
            val now = SystemClock.elapsedRealtime()
            when {
                PetState.rest(now - lastInteraction) == PetState.Rest.ASLEEP -> startPose(Pose.SLEEP)
                now >= nextWalk -> {
                    walkStart = host.position()
                    initialWalkDirection = host.walkDirection()
                    walkDistance = (30 * resources.displayMetrics.density).toInt() * initialWalkDirection
                    nextWalk = now + WALK_INTERVAL
                    startPose(Pose.WALK)
                }
                else -> startPose(Pose.BLINK)
            }
        }
    }

    init {
        isClickable = true
        isLongClickable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        contentDescription = "GPT娘，点击互动，长按打开桌宠菜单"
    }

    fun setMaterial(bitmap: Bitmap?) {
        custom = bitmap
        invalidate()
    }

    fun setScreenActive(active: Boolean) {
        if (screenActive == active) return
        screenActive = active
        touching = false
        removeCallbacks(longPress)
        removeCallbacks(pulse)
        if (active) {
            if (PetState.rest(SystemClock.elapsedRealtime() - lastInteraction) == PetState.Rest.ASLEEP) {
                startPose(Pose.SLEEP)
            } else {
                nextWalk = SystemClock.elapsedRealtime() + WALK_INTERVAL
                settleIdle()
            }
        } else if (gesture == PetState.Gesture.DRAGGING) {
            host.finishDrag()
        }
        gesture = PetState.Gesture.WAITING
    }

    override fun onDetachedFromWindow() {
        screenActive = false
        removeCallbacks(pulse)
        removeCallbacks(longPress)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val bitmap = custom ?: texture
        val phase = if (pose.duration == 0L) 0f else
            ((SystemClock.uptimeMillis() - poseStart).toFloat() / pose.duration).coerceIn(0f, 1f)
        val cycle = wave(phase)
        val nod = when (pose) {
            Pose.SLEEP -> 7f
            Pose.WALK -> 4f * cycle
            Pose.NUDGE -> -8f * cycle
            Pose.PETTED -> 5f * cycle
            else -> 0f
        }
        val bounce = when (pose) {
            Pose.WALK -> -height * .038f * abs(wave(phase * 2f))
            Pose.NUDGE -> -height * .075f * abs(cycle)
            Pose.PETTED -> height * .018f * abs(cycle)
            Pose.SLEEP -> height * .035f
            else -> 0f
        }
        val scale = minOf(width * .94f / bitmap.width, height * .90f / bitmap.height)
        val drawWidth = bitmap.width * scale
        val drawHeight = bitmap.height * scale
        destination.set((width - drawWidth) / 2, (height - drawHeight) * .65f,
            (width + drawWidth) / 2, (height - drawHeight) * .65f + drawHeight)
        canvas.save()
        canvas.translate(0f, bounce)
        canvas.rotate(nod, width * .5f, height * .8f)
        if (custom == null && pose != Pose.IDLE) {
            drawAnimatedTexture(canvas, bitmap, cycle, phase)
        } else {
            canvas.drawBitmap(bitmap, null, destination, bitmapPaint)
        }
        canvas.restore()
        drawEffect(canvas, phase)
    }

    private fun drawAnimatedTexture(canvas: Canvas, bitmap: Bitmap, cycle: Float, phase: Float) {
        val eyelids = when (pose) {
            Pose.BLINK -> sin(PI * phase).toFloat()
            Pose.SLEEP -> 1f
            Pose.PETTED -> .8f * abs(cycle)
            else -> 0f
        }
        val tail = when (pose) {
            Pose.WALK -> cycle * initialWalkDirection
            Pose.NUDGE, Pose.PETTED -> wave(phase * 2f)
            else -> 0f
        }
        val stride = wave(phase * 2f)
        var index = 0
        for (row in 0..MESH_ROWS) {
            val y = row.toFloat() / MESH_ROWS
            for (column in 0..MESH_COLUMNS) {
                val x = column.toFloat() / MESH_COLUMNS
                val eyeWeight = maxOf(eyeZone(x, .394f), eyeZone(x, .586f))
                val compressedY = when {
                    y < .354f || y > .475f -> y
                    y < .375f -> blend(y, .354f, .375f, .354f, .387f)
                    y < .441f -> blend(y, .375f, .441f, .387f, .400f)
                    else -> blend(y, .441f, .475f, .400f, .475f)
                }
                val tailWeight = ((x - .68f) * 4.2f).coerceIn(0f, 1f) *
                    ((y - .58f) * 3.7f).coerceIn(0f, 1f)
                val step = if (pose == Pose.WALK && x in .36f.. .61f) {
                    val direction = if (x < .49f) -1f else 1f
                    direction * stride * ((y - .82f) / .18f).coerceAtLeast(0f) * .033f
                } else 0f
                mesh[index++] = destination.left + (x + tail * tailWeight * .033f) * destination.width()
                mesh[index++] = destination.top + (y + eyelids * eyeWeight * (compressedY - y) -
                    tail * tailWeight * .055f + step) * destination.height()
            }
        }
        canvas.drawBitmapMesh(bitmap, MESH_COLUMNS, MESH_ROWS, mesh, 0, null, 0, bitmapPaint)
    }

    private fun eyeZone(x: Float, center: Float) =
        ((.079f - abs(x - center)) / .026f).coerceIn(0f, 1f)

    private fun blend(value: Float, start: Float, end: Float, a: Float, b: Float) =
        a + (value - start) / (end - start) * (b - a)

    private fun drawEffect(canvas: Canvas, phase: Float) {
        when (pose) {
            Pose.SLEEP -> {
                effectPaint.alpha = 220
                effectPaint.textSize = width * .145f
                canvas.drawText("z", width * .78f, height * .18f, effectPaint)
                effectPaint.textSize = width * .10f
                canvas.drawText("z", width * .88f, height * .11f, effectPaint)
            }
            Pose.NUDGE, Pose.PETTED -> {
                effectPaint.alpha = (230 * (1f - phase)).toInt()
                effectPaint.textSize = width * .165f
                canvas.drawText("♥", width * .76f, height * (.30f - phase * .19f), effectPaint)
            }
            else -> Unit
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (width == 0 || height == 0) return false
                touching = true
                longPressed = false
                gesture = PetState.Gesture.WAITING
                startedInHead = event.y < height * .53f && event.x in width * .16f..width * .84f
                origin = host.position()
                downX = event.rawX
                downY = event.rawY
                host.dismissMenu()
                wake()
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!touching || longPressed) return true
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                val movement = PetState.classifyMovement(startedInHead, hypot(dx, dy), slop)
                if (movement != PetState.Gesture.WAITING) removeCallbacks(longPress)
                if (movement == PetState.Gesture.DRAGGING || gesture == PetState.Gesture.DRAGGING) {
                    if (gesture != PetState.Gesture.DRAGGING) settleIdle()
                    gesture = PetState.Gesture.DRAGGING
                    host.move(origin.x + dx.toInt(), origin.y + dy.toInt())
                } else if (movement == PetState.Gesture.PETTING && gesture != PetState.Gesture.PETTING) {
                    gesture = PetState.Gesture.PETTING
                    startPose(Pose.PETTED)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                if (!touching) return true
                touching = false
                removeCallbacks(longPress)
                lastInteraction = SystemClock.elapsedRealtime()
                if (gesture == PetState.Gesture.DRAGGING) host.finishDrag()
                if (event.actionMasked == MotionEvent.ACTION_UP && !longPressed) {
                    when (gesture) {
                        PetState.Gesture.WAITING -> performClick()
                        PetState.Gesture.PETTING -> startPose(Pose.PETTED)
                        PetState.Gesture.DRAGGING -> settleIdle()
                    }
                } else {
                    settleIdle()
                }
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        lastInteraction = SystemClock.elapsedRealtime()
        nextWalk = lastInteraction + WALK_INTERVAL
        startPose(Pose.NUDGE)
        return true
    }

    override fun performLongClick(): Boolean {
        host.showMenu()
        return true
    }

    private fun wake() {
        lastInteraction = SystemClock.elapsedRealtime()
        nextWalk = lastInteraction + WALK_INTERVAL
        settleIdle()
    }

    private fun startPose(newPose: Pose) {
        removeCallbacks(pulse)
        poseStart = SystemClock.uptimeMillis()
        pose = newPose
        invalidate()
        if (screenActive && newPose.duration > 0) postDelayed(pulse, FRAME_MS)
    }

    private fun settleIdle() {
        removeCallbacks(pulse)
        pose = Pose.IDLE
        invalidate()
        if (!screenActive) return
        val now = SystemClock.elapsedRealtime()
        val untilSleep = (lastInteraction + PetState.SLEEP_AFTER - now).coerceAtLeast(0L)
        val untilWalk = (nextWalk - now).coerceAtLeast(0L)
        postDelayed(pulse, minOf(4_900L, untilSleep, untilWalk))
    }

    private fun wave(phase: Float): Float = sin(phase * 2 * PI).toFloat()

    private companion object {
        const val FRAME_MS = 50L
        const val WALK_INTERVAL = 24_000L
        const val MESH_COLUMNS = 32
        const val MESH_ROWS = 40
    }
}
