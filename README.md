# Q

非商业用途的 Android 双机互联工具，基于 [AirBridge（mixsad）](https://github.com/mixsad/AirBridge) v0.15.22 二次开发。

Q 将本人有权使用的备用机短信、验证码、App 通知及来电提醒推送到另一台手机或电脑，也支持同一局域网内双向传文件。应用提供独立的二次元图标、轻薄悬浮玻璃导航、实时 GPU 液态球和本地自定义背景。

## 开发状态

当前为开发测试版 **0.1.0-dev**。详见 [开发计划](PLAN.md)、[进度](PROGRESS.md) 与 [验证记录](TESTING.md)。不提供正式签名、应用内自动更新或上游反馈服务，不将软件模拟结果作为 ColorOS 真机性能结论。

### 核心功能

- 安卓发送端、安卓接收端。
- Bark、ntfy、SMTP 邮件、Webhook、电脑端五种通道。
- 消息筛选、规则、暂停/恢复、日志、持久化重试与来电转移。
- 局域网文件传输，电脑端支持 Windows 与 macOS；配对与加密协议保持兼容。
- 支持浅色、深色、跟随系统。背景照片仅保存在本机。
- ColorOS 后台引导，采用前台服务与事件驱动重试；不绕过系统权限。

### 构建

JDK 17、Android SDK 35、Build Tools 35.0.0。

```bash
./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug
```

调试 APK 输出在 `app/build/outputs/apk/debug/`。开发包名为 `com.speax77.q`。原始协议使用的 airbridge 深链、配对字段和 HTTP 标头保持不变。若同时安装旧版与 Q，系统可能询问由哪个应用打开兼容深链。

电脑端说明见 [desktop/README.md](desktop/README.md)。

## 原项目与许可

原项目：[mixsad/AirBridge](https://github.com/mixsad/AirBridge)。

Required Notice: Copyright 2026 bankuaijixiongrou

Q 保留 [PolyForm Noncommercial License 1.0.0](LICENSE) 与原作者要求的版权声明，仅用于许可允许的非商业用途。原版和 Q 二次开发版不是同一官方产品。
