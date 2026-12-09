# GPT娘

使用原生 Kotlin 和 Android Canvas 位图精灵的桌宠。角色素材透明，应用离线运行，支持 Android 8.0（API 26）及以上系统。

## 在安卓手机上安装和使用

1. 打开 [GitHub Releases](https://github.com/QqWw135790/gpt-niang/releases)，下载 APK 并用安卓系统打开。如果系统询问，在当前下载来源允许安装应用。
2. 打开 GPT娘，选择「开启悬浮权限」，在系统页面找到 GPT娘 并允许显示在其他应用上层。返回主页即可显示，也可以手动点击「显示桌宠」。
3. 短点角色可以叫醒她并触发反馈。小幅滑动头部可以摸头，较大幅度拖动或拖动身体可以搬移。长按可以进入设置或隐藏。允许通知时也可通过通知隐藏。
4. 在设置页可导入单张 PNG 或 WebP（推荐透明背景，最多 16 MB），设置大小，或恢复默认角色。自定义图支持整体位移、弹跳和休息。局部眨眼和摇尾用于内置角色。
5. 部分系统页面会限制悬浮显示，部分机型也可能主动结束后台进程。重新打开 GPT娘 可以再次显示角色。

## vivo Y93s（V1818CA）

- 在 GPT娘 选择「开启悬浮权限」。如果系统页未列出开关，可在设置或 i管家里找到「悬浮窗」，再允许 GPT娘 显示在其他应用上层。
- 如果切换应用后桌宠消失，打开 GPT娘 的「后台运行设置」。在 vivo 的电池设置中也可以查找「后台高耗电」或「后台耗电管理」，按需允许 GPT娘。若多任务卡片提供锁定选项，可以锁定应用。具体菜单随 Funtouch OS 版本而异。
- Y93s 默认开启低功耗模式，动作目标约 15 帧/秒，待机眨眼间隔加长，并暂停自动散步。关闭低功耗模式可恢复约 20 帧/秒和自动散步。两种模式都可以点击、摸头、拖拽和长按。
- 按下电源键熄屏后，悬浮窗口暂停绘制，解锁后恢复。应用在任何模式下都不注册传感器监听，也不依赖 Google Play 服务。

## 云端构建与发布

使用 JDK 21、Android SDK Platform 36 和 Build Tools 36.0.0。运行 `./gradlew :app:lintDebug :app:testDebugUnitTest :app:assembleDebug`；调试 APK 位于 `app/build/outputs/apk/debug/`。可在已启动的模拟器上执行 `python3 scripts/emulator-smoke.py app/build/outputs/apk/debug/app-debug.apk`。

推送与 PR 会触发构建和 API 26、27、36 的 AOSP 模拟器测试。API 27 的测试还会检查前台服务、后台设置引导、帧率切换、熄屏暂停和解锁恢复。

仓库配置 `GPT_NIANG_KEYSTORE_BASE64`、`GPT_NIANG_STORE_PASSWORD` 和 `GPT_NIANG_KEY_PASSWORD` 后，推送与应用版本匹配的标签（如 `v1.1.0`），工作流会发布已验证签名的 APK 和 SHA-256。后续版本须沿用相同签名密钥并递增 Android 的 `versionCode`。
