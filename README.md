# GPT娘

使用原生 Kotlin 和 Android Canvas 的桌宠。角色素材透明，应用离线运行，支持 Android 8.0 及以上系统。

## 在安卓手机上安装和使用

1. 打开 [GitHub Releases](https://github.com/QqWw135790/gpt-niang/releases)，下载 APK 并用安卓系统打开。如果系统询问，在当前下载来源允许安装应用。
2. 打开 GPT娘，选择「开启悬浮权限」，在系统页面找到 GPT娘 并允许显示在其他应用上层。返回主页即可显示，也可以手动点击「显示桌宠」。
3. 短点角色可以叫醒她并触发反馈。小幅滑动头部可以摸头，较大幅度拖动或拖动身体可以搬移。长按可以进入设置或隐藏。允许通知时也可通过通知隐藏。
4. 在设置页可导入单张 PNG 或 WebP（推荐透明背景，最多 16 MB），设置大小，或恢复默认角色。自定义图支持整体位移、弹跳和休息。局部眨眼和摇尾用于内置角色。
5. 部分系统页面会限制悬浮显示，部分机型也可能主动结束后台进程。重新打开 GPT娘 可以再次显示角色。

## 云端构建与发布

使用 JDK 21、Android SDK Platform 36 和 Build Tools 36.0.0。运行 `./gradlew :app:lintDebug :app:testDebugUnitTest :app:assembleDebug`；调试 APK 位于 `app/build/outputs/apk/debug/`。可在已启动的模拟器上执行 `python3 scripts/emulator-smoke.py app/build/outputs/apk/debug/app-debug.apk`。

推送与 PR 会触发构建和 API 26 / API 36 模拟器测试。仓库配置 `GPT_NIANG_KEYSTORE_BASE64`、`GPT_NIANG_STORE_PASSWORD` 和 `GPT_NIANG_KEY_PASSWORD` 后，推送与应用版本匹配的标签（如 `v1.0.0`），工作流会发布已验证签名的 APK 和 SHA-256。后续版本须沿用相同签名密钥并递增 Android 的 `versionCode`。
