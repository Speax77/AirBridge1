# Echo 1.0.0-dev

Echo 把你授权的安卓手机上的短信、所选应用通知和来电提醒推送到 iPhone 的 Bark。安卓端由 Q 0.3.2-dev 精简而来。当前进度见 [Echo 开发记录](ECHO_PROGRESS.md)，历史版本见 [验证记录](TESTING.md)。

## 升级前

- 使用同一开发签名，包名沿用 `com.speax77.q`。请保留原应用并覆盖安装。旧版接收端升级后默认关闭监听。
- **先另存重要的转发记录。** 首次启动只保留最近 100 条已完成记录。可在「设置」调整为 0–200 条，0 表示不保留已完成记录。已发送和最终失败的记录共用上限，待发送消息独立保留。
- 只保留 Bark。原有文件传输、接收、定时呼叫转移等功能已移除，桌面端代码保留为历史版本。曾经向运营商开通过的呼叫转移需要单独检查。

## 使用

1. 在「设置」粘贴 Bark 的 Device Key。自建服务请填写对应的 HTTPS 服务器。开启内容加密时，在 iPhone 的 Bark 里配置相同的 AES-GCM 密钥。使用「保存并测试」，在 iPhone 确认收到可读消息。
2. 在「状态」选择转发类型并开启监听。通知只转发已选应用，需允许读取通知。暂停转发会继续收集并暂存，关闭监听会停止采集。
3. 来电响铃时提醒一次，接听后不发结束提醒。只有系统通话记录确认未接时才补发一次。通讯录权限用于本机查姓名。陌生号码标签依赖拨号软件提供带号码的通知，无法识别时显示陌生号码。
4. ColorOS 用户可在「设置」检查自启动、电池优化及应用权限。建议锁屏后分别测试短信、通知和来电，再检查离线恢复。模拟器无法验证实体机长期后台表现。

## 构建

使用 JDK 17、Android SDK 35、Build Tools 35.0.0。

```bash
bash gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug
```

调试 APK 输出到 `app/build/outputs/apk/debug/`。自行生成的调试签名与已交付的开发签名可能不同。设备测试仅在干净的测试设备执行。

## 原项目与许可

原项目为 [mixsad/AirBridge](https://github.com/mixsad/AirBridge) v0.15.22。

Required Notice: Copyright 2026 bankuaijixiongrou

Echo 是独立二次开发版本，保留 [PolyForm Noncommercial License 1.0.0](LICENSE) 和原作者的版权声明，仅用于许可允许的非商业用途。
