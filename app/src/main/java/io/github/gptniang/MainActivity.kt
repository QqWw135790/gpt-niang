package io.github.gptniang

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.IOException
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var store: PetStore
    private lateinit var status: TextView
    private lateinit var toggle: Button
    private lateinit var preview: ImageView
    private lateinit var importButton: Button
    private lateinit var restoreButton: Button
    private lateinit var sizeText: TextView
    private var waitingForOverlay = false
    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refreshStatus()
    }
    private val imageChanged = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == PetStore.IMAGE) refreshImage()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        store = PetStore(applicationContext)
        waitingForOverlay = state?.getBoolean("waiting_for_overlay") ?: false

        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
        }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(22))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(color("#F6F2FB"))
            addView(page)
        }
        if (Build.VERSION.SDK_INT >= 30) {
            scroll.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
        setContentView(scroll)
        if (Build.VERSION.SDK_INT >= 30) {
            scroll.post {
                val lightBars = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                scroll.windowInsetsController?.setSystemBarsAppearance(lightBars, lightBars)
            }
        }

        val hero = panel("#E9DDF6").apply {
            gravity = Gravity.CENTER_HORIZONTAL
        }
        hero.addView(label("GPT娘", 30, "#362245", bold = true))
        hero.addView(label("白发龙娘桌宠", 14, "#614D73"))
        preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "角色预览"
        }
        hero.addView(preview, LinearLayout.LayoutParams(-1, dp(192)).apply { topMargin = dp(8) })
        status = label("", 14, "#52376B", bold = true)
        hero.addView(status)
        toggle = action("显示桌宠", true) { togglePet() }
        hero.addView(toggle, fullWidth(8))
        page.addView(hero, fullWidth())

        val sizing = panel("#FFFFFF")
        sizeText = label("", 16, "#372745", bold = true)
        sizing.addView(sizeText)
        val slider = SeekBar(this).apply {
            max = PetState.MAX_SIZE - PetState.MIN_SIZE
            progress = store.size - PetState.MIN_SIZE
            contentDescription = "角色大小"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    val value = PetState.MIN_SIZE + progress
                    sizeText.text = getString(R.string.size_label, percentage(value))
                    if (fromUser) store.setSize(value)
                }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        }
        sizeText.text = getString(R.string.size_label, percentage(store.size))
        sizing.addView(slider, fullWidth(8))
        page.addView(sizing, fullWidth(12))

        val power = panel("#FFFFFF")
        power.addView(Switch(this).apply {
            text = "低功耗模式"
            minHeight = dp(48)
            isChecked = store.powerMode == PetState.PowerMode.LOW_POWER
            setOnCheckedChangeListener { _, checked -> store.setLowPower(checked) }
        }, fullWidth())
        power.addView(label("开启后，动作约 15 帧/秒，并暂停自动散步。", 14, "#5B4B66"))
        power.addView(action("后台运行设置", false) { showBackgroundGuide() }, fullWidth(8))
        page.addView(power, fullWidth(12))

        val assets = panel("#FFFFFF")
        assets.addView(label("角色素材", 16, "#372745", bold = true))
        importButton = action("从手机导入 PNG 或 WebP", false) { selectImage() }
        restoreButton = action("恢复默认角色", false) { store.restoreImage() }
        assets.addView(importButton, fullWidth(8))
        assets.addView(restoreButton, fullWidth(4))
        page.addView(assets, fullWidth(12))

        val tips = label("轻点与龙娘互动，在头部轻轻滑动可以摸头。拖动角色可以挪位置，长按打开菜单。", 14, "#5B4B66")
        tips.setLineSpacing(dp(3).toFloat(), 1f)
        page.addView(tips, fullWidth(16))

        val filter = IntentFilter(OverlayService.STATUS)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(statusReceiver, filter, RECEIVER_NOT_EXPORTED)
        else @Suppress("UnspecifiedRegisterReceiverFlag") registerReceiver(statusReceiver, filter)
        store.preferences.registerOnSharedPreferenceChangeListener(imageChanged)
        refreshImage()
        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        if (waitingForOverlay) {
            waitingForOverlay = false
            if (Settings.canDrawOverlays(this)) startPet()
        }
        refreshStatus()
    }

    override fun onSaveInstanceState(state: Bundle) {
        state.putBoolean("waiting_for_overlay", waitingForOverlay)
        super.onSaveInstanceState(state)
    }

    override fun onDestroy() {
        unregisterReceiver(statusReceiver)
        store.preferences.unregisterOnSharedPreferenceChangeListener(imageChanged)
        preview.setImageDrawable(null)
        super.onDestroy()
    }

    private fun togglePet() {
        if (OverlayService.visible) {
            stopService(Intent(this, OverlayService::class.java))
        } else if (Settings.canDrawOverlays(this)) {
            startPet()
        } else {
            waitingForOverlay = true
            if (!openSettings(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))) {
                waitingForOverlay = false
                showBackgroundGuide()
            }
        }
    }

    private fun showBackgroundGuide() {
        val overlay = "在系统设置中允许 GPT娘 显示在其他应用上层。"
        val background = "如果切换应用后桌宠消失，可检查 GPT娘 的电池优化和后台限制。隐藏桌宠会停止前台服务。"
        val vivo = "vivo 设备可在设置或 i管家中查找「悬浮窗」，并在电池设置中查找「后台高耗电」或「后台耗电管理」。在相应页面找到 GPT娘 并允许。若多任务卡片提供锁定选项，可以锁定 GPT娘。菜单名称可能因系统版本而异。"
        val instructions = if (Build.MANUFACTURER.equals("vivo", ignoreCase = true) ||
            PetState.defaultsToLowPower(Build.MODEL)
        ) "$overlay\n\n$background\n\n$vivo" else "$overlay\n\n$background"

        AlertDialog.Builder(this)
            .setTitle("悬浮与后台运行")
            .setMessage(instructions)
            .setNeutralButton("关闭", null)
            .setNegativeButton("应用信息") { _, _ -> openAppDetails() }
            .setPositiveButton("电池优化设置") { _, _ ->
                if (!openSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) openAppDetails()
            }
            .show()
    }

    private fun openAppDetails() {
        if (!openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))) {
            Toast.makeText(this, "可在系统设置中搜索 GPT娘。", Toast.LENGTH_LONG).show()
        }
    }

    private fun openSettings(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    private fun startPet() {
        try {
            startForegroundService(Intent(this, OverlayService::class.java))
        } catch (_: IllegalStateException) {
            Toast.makeText(this, "系统暂时阻止启动，请重新打开 GPT娘 后重试。", Toast.LENGTH_LONG).show()
            return
        } catch (_: SecurityException) {
            Toast.makeText(this, "启动受系统权限限制。", Toast.LENGTH_LONG).show()
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
            !store.preferences.getBoolean("notification_prompted", false)
        ) {
            store.preferences.edit().putBoolean("notification_prompted", true).apply()
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), NOTIFICATIONS)
        }
    }

    private fun refreshStatus() {
        val enabled = Settings.canDrawOverlays(this)
        status.text = when {
            OverlayService.visible -> "桌宠已显示"
            enabled -> "桌宠已隐藏"
            else -> "需要允许悬浮显示"
        }
        toggle.text = when {
            OverlayService.visible -> "隐藏桌宠"
            enabled -> "显示桌宠"
            else -> "开启悬浮权限"
        }
    }

    private fun selectImage() {
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                type = "image/*"
                addCategory(Intent.CATEGORY_OPENABLE)
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/png", "image/webp"))
            }, PICK_IMAGE)
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(this, "手机上没有可用的文件选择器。", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Uses the platform document picker without an AndroidX dependency")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (request != PICK_IMAGE || result != RESULT_OK) return
        val uri = data?.data ?: return
        importButton.isEnabled = false
        restoreButton.isEnabled = false
        imageWorker.execute {
            val message = try {
                store.importImage(uri)
                "角色已更新。"
            } catch (failure: IOException) {
                failure.message ?: "无法导入这张图片。"
            } catch (_: SecurityException) {
                "无法访问所选文件，请重新选择。"
            }
            runOnUiThread {
                if (!isDestroyed) {
                    importButton.isEnabled = true
                    refreshImage()
                    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun refreshImage() {
        val previewBitmap = store.loadCustomImage()
        if (previewBitmap != null) preview.setImageBitmap(previewBitmap)
        else preview.setImageResource(R.drawable.dragon_idle)
        restoreButton.isEnabled = importButton.isEnabled && store.hasCustomImage
    }

    private fun panel(fill: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(fill)
        setPadding(dp(16), dp(14), dp(16), dp(14))
    }

    private fun label(text: String, size: Int, ink: String, bold: Boolean = false) = TextView(this).apply {
        this.text = text
        textSize = size.toFloat()
        setTextColor(color(ink))
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun action(title: String, primary: Boolean, click: (View) -> Unit) = Button(this).apply {
        text = title
        isAllCaps = false
        minHeight = dp(48)
        backgroundTintList = ColorStateList.valueOf(color(if (primary) "#634585" else "#EDE3F7"))
        setTextColor(color(if (primary) "#FFFFFF" else "#453157"))
        setOnClickListener(click)
    }

    private fun rounded(fill: String) = GradientDrawable().apply {
        cornerRadius = dp(22).toFloat()
        setColor(color(fill))
    }

    private fun fullWidth(top: Int = 0) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }
    private fun dp(value: Int) = (value * resources.displayMetrics.density + .5f).toInt()
    private fun percentage(size: Int) = size * 100 / PetState.DEFAULT_SIZE
    private fun color(value: String) = android.graphics.Color.parseColor(value)

    private companion object {
        const val PICK_IMAGE = 1
        const val NOTIFICATIONS = 2
        val imageWorker = Executors.newSingleThreadExecutor()
    }
}
