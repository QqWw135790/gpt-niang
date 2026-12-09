package io.github.gptniang

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import java.io.FileDescriptor
import java.io.PrintWriter
import kotlin.math.roundToInt

internal class OverlayService : Service(), PetView.Host {
    private lateinit var windows: WindowManager
    private lateinit var ops: AppOpsManager
    private lateinit var store: PetStore
    private var pet: PetView? = null
    private var petParams: WindowManager.LayoutParams? = null
    private var menu: LinearLayout? = null
    private val frame = Rect()
    private val preferencesChanged =
        android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                PetStore.SIZE -> resizePet()
                PetStore.IMAGE -> pet?.setMaterial(store.loadCustomImage())
                PetStore.LOW_POWER -> pet?.updatePowerMode(store.powerMode)
            }
        }
    private val permissionChanged = AppOpsManager.OnOpChangedListener { _, changedPackage ->
        if (changedPackage == packageName) {
            android.os.Handler(mainLooper).post {
                if (!Settings.canDrawOverlays(this)) stopSelf()
            }
        }
    }
    private val screenEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    dismissMenu()
                    pet?.setScreenActive(false)
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    if (!Settings.canDrawOverlays(this@OverlayService)) stopSelf()
                    else updateScreenState()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        windows = getSystemService(WindowManager::class.java)
        ops = getSystemService(AppOpsManager::class.java)
        store = PetStore(applicationContext)
        store.preferences.registerOnSharedPreferenceChangeListener(preferencesChanged)
        ops.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, permissionChanged)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenEvents, filter, RECEIVER_NOT_EXPORTED)
        else @Suppress("UnspecifiedRegisterReceiverFlag") registerReceiver(screenEvents, filter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == HIDE || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            val notification = makeNotification()
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            if (pet == null) attachPet()
        } catch (_: SecurityException) {
            stopSelf()
        } catch (_: IllegalStateException) {
            stopSelf()
        } catch (_: WindowManager.BadTokenException) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun dump(fd: FileDescriptor, writer: PrintWriter, args: Array<out String>) {
        super.dump(fd, writer, args)
        pet?.let { writer.println("Pet animationActive=${it.animationActive} targetFps=${it.targetFps}") }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        resizePet()
    }

    override fun onDestroy() {
        dismissMenu()
        pet?.let { view ->
            view.setScreenActive(false)
            if (view.isAttachedToWindow) windows.removeViewImmediate(view)
        }
        pet = null
        petParams = null
        store.preferences.unregisterOnSharedPreferenceChangeListener(preferencesChanged)
        ops.stopWatchingMode(permissionChanged)
        unregisterReceiver(screenEvents)
        stopForeground(STOP_FOREGROUND_REMOVE)
        setVisible(false)
        super.onDestroy()
    }

    private fun attachPet() {
        val view = PetView(this, this, store.powerMode)
        val params = overlayParams("GPT娘 桌宠")
        updateFrame()
        configureSizeAndPosition(params)
        view.setMaterial(store.loadCustomImage())
        windows.addView(view, params)
        petParams = params
        pet = view
        updateScreenState()
        setVisible(true)
    }

    private fun updateScreenState() {
        val interactive = getSystemService(PowerManager::class.java).isInteractive
        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        pet?.setScreenActive(interactive && !locked)
    }

    private fun setVisible(value: Boolean) {
        if (visible == value) return
        visible = value
        sendBroadcast(Intent(STATUS).setPackage(packageName))
    }

    private fun makeNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "桌宠悬浮控制", NotificationManager.IMPORTANCE_LOW))
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(this, 1, settingsIntent(), flags)
        val hide = PendingIntent.getService(this, 2, Intent(this, OverlayService::class.java).setAction(HIDE), flags)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("GPT娘")
            .setContentText("桌宠正在悬浮显示")
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setShowWhen(false)
            .addAction(Notification.Action.Builder(null, "隐藏", hide).build())
            .build()
    }

    private fun settingsIntent() = Intent(this, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    private fun overlayParams(title: String) = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        this.title = title
        if (Build.VERSION.SDK_INT >= 30) {
            flags = flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
    }

    private fun updateFrame() {
        if (Build.VERSION.SDK_INT >= 30) {
            val metrics = windows.maximumWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            frame.set(metrics.bounds)
            frame.left += insets.left
            frame.top += insets.top
            frame.right -= insets.right
            frame.bottom -= insets.bottom
        } else {
            @Suppress("DEPRECATION")
            windows.defaultDisplay.getRectSize(frame)
        }
    }

    private fun configureSizeAndPosition(params: WindowManager.LayoutParams) {
        params.height = minOf(dp(store.size), frame.height()).coerceAtLeast(1)
        params.width = minOf((params.height * .86f).roundToInt(), frame.width()).coerceAtLeast(1)
        params.x = frame.left + PetState.position(store.preferences.getFloat(PetStore.X, .94f),
            frame.width() - params.width)
        params.y = frame.top + PetState.position(store.preferences.getFloat(PetStore.Y, .79f),
            frame.height() - params.height)
    }

    private fun resizePet() {
        val params = petParams ?: return
        dismissMenu()
        updateFrame()
        configureSizeAndPosition(params)
        updateLayout()
    }

    override fun position(): PetState.Position {
        val params = petParams ?: return PetState.Position(0, 0)
        return PetState.Position(params.x, params.y)
    }

    override fun move(x: Int, y: Int) {
        val params = petParams ?: return
        val next = PetState.clamp(x - frame.left, y - frame.top, frame.width(), frame.height(),
            params.width, params.height)
        val newX = next.x + frame.left
        val newY = next.y + frame.top
        if (params.x == newX && params.y == newY) return
        params.x = newX
        params.y = newY
        updateLayout()
    }

    private fun updateLayout() {
        val view = pet ?: return
        val params = petParams ?: return
        try {
            windows.updateViewLayout(view, params)
        } catch (_: SecurityException) {
            stopSelf()
        } catch (_: IllegalArgumentException) {
            stopSelf()
        }
    }

    override fun finishDrag() {
        val params = petParams ?: return
        store.preferences.edit()
            .putFloat(PetStore.X, PetState.fraction(params.x - frame.left, frame.width() - params.width))
            .putFloat(PetStore.Y, PetState.fraction(params.y - frame.top, frame.height() - params.height))
            .apply()
    }

    override fun walkDirection(): Int {
        val params = petParams ?: return 1
        return if (params.x + params.width / 2 < frame.centerX()) 1 else -1
    }

    override fun showMenu() {
        if (menu != null || !Settings.canDrawOverlays(this)) return
        val anchor = petParams ?: return
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.rgb(248, 241, 253))
                cornerRadius = dp(16).toFloat()
            }
            elevation = dp(6).toFloat()
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) dismissMenu()
                false
            }
        }
        fun addAction(text: String, action: () -> Unit) {
            panel.addView(Button(this).apply {
                this.text = text
                isAllCaps = false
                contentDescription = text
                setOnClickListener { action() }
            }, LinearLayout.LayoutParams(-1, dp(48)))
        }
        addAction("桌宠设置") {
            dismissMenu()
            startActivity(settingsIntent())
        }
        addAction("隐藏桌宠") {
            dismissMenu()
            stopSelf()
        }

        val params = overlayParams("GPT娘 菜单").apply {
            flags = flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
            width = minOf(dp(148), frame.width()).coerceAtLeast(1)
            height = minOf(dp(104), frame.height()).coerceAtLeast(1)
            x = (anchor.x + (anchor.width - width) / 2)
                .coerceIn(frame.left, (frame.right - width).coerceAtLeast(frame.left))
            val above = anchor.y - height - dp(4)
            val below = anchor.y + anchor.height + dp(4)
            y = (if (above >= frame.top) above else below)
                .coerceIn(frame.top, (frame.bottom - height).coerceAtLeast(frame.top))
        }
        try {
            windows.addView(panel, params)
            menu = panel
        } catch (_: SecurityException) {
            stopSelf()
        } catch (_: WindowManager.BadTokenException) {
            stopSelf()
        }
    }

    override fun dismissMenu() {
        val panel = menu ?: return
        menu = null
        if (panel.isAttachedToWindow) windows.removeViewImmediate(panel)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        const val STATUS = "io.github.gptniang.OVERLAY_STATUS"
        private const val HIDE = "io.github.gptniang.HIDE"
        private const val CHANNEL = "pet_overlay"
        private const val NOTIFICATION_ID = 1
        var visible = false
            private set
    }
}
