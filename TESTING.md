# Q 开发版验证记录

基线：AirBridge v0.15.22；Q 测试身份 com.speax77.q / 0.1.0-dev。本文区分源码级验证、自动化构建及真机验收，不以估测替代测试。

## 已执行的验证（2026-12-28）

| 模块 | 做法 | 结果与边界 |
| --- | --- | --- |
| 实时流体 | Android 35、Kotlin 2.0.21、Compose 1.7.6 独立编译，AAPT2 五个 GLSL raw 资源打包/链接 | 通过；非完整 APK |
| 流体数值 | Mesa GLES 3.2 软件 EGL，五个着色器编译/链接；24/30/60/90/120Hz 共 300 步带连续触摸模拟，检查速度和染料值、边角透明和球心 Alpha | 通过；不是手机 GPU 帧率测试 |
| 本地背景 | Android 35、Kotlin 2.0.21、真实 Compose 和 Activity 依赖，其他 UI 帮助函数使用桩 | 独立编译通过；非 UI 真机测试 |
| 后台 | 专项 Kotlin 编译（Android 35、Core、Work、Room 注解、OkHttp，非相关应用依赖使用桩），JUnit 暂停/采集、关闭/手动测试/接收角色、附件访问令牌同源 | 3 项通过；非全量构建 |
| 持久化队列 | 从真实 DAO 提取 SQL，136 条模拟数据分 50/50/36 行取出，失败早期记录不阻塞后续记录、并发新记录延至下一批、定向测试、通道发送进度及今日计数 | 通过；非设备并发压力测试 |
| Desktop | Node 离线 smoke（VM 模拟 Electron）：Q 身份、兼容旧配对 QR、AES-GCM 正确解码/无效数据拒绝、LAN 深链、IPC 与 renderer 对应关系 | 通过；Windows/macOS 安装和实际网络待测 |
| Android CI #1 | GitHub Actions SDK 步骤 | 执行机缺少 sdkmanager，尚未进入编译 |
| Android CI #2 | 引入 Android SDK setup action | 默认安装已废弃 tools 包失败，尚未进入编译 |
| Android CI #3（commit 3a7b074） | GitHub Actions 全量 Kotlin/KSP、资源、testDebugUnitTest、assembleDebug | 构建成功；28 项测试，0 失败，0 忽略；调试 APK 21,975,868 字节（20.96 MiB） |

### 首次成功的 Android 构建

- [GitHub Actions #3](https://github.com/Speax77/AirBridge1/actions/runs/52268536685)
- [调试 APK 和 HTML 测试报告（ZIP）](https://github.com/Speax77/AirBridge1/actions/runs/52268536685/artifacts/18040025731)
- APK SHA-256: `6d01e2e72036fd94aae40af6db0f6cf1bc2f050b00833f3b6848f894aa2a9069`
- aapt2 核对应用名 Q、包名 com.speax77.q、版本 0.1.0-dev、targetSdk 35；apksigner 验证通过（v1/v2 调试签名）。尚未在真机安装或运行。
- CI #3 后的品牌清理、下载目录与旧反馈后端删除需再构建。CI 的临时调试签名不保证不同构建之间覆盖安装；不要将调试 APK 用于长期生产数据。

## 真机验收（均未执行）

只在本人授权的测试设备、测试账号与测试消息上进行。记录设备型号、ColorOS/Android 版本、电池设置、权限、网络、APK commit，使用无敏感内容的测试短信与通知。

1. 发送端/接收端、各五种转发通道的发送和错误提示、断网积压及恢复、重复与长消息、来电/漏接/呼叫转移、日志、局域网传输。
2. 暂停：采集并入队、不发送；恢复：按队列发送；关闭以及接收角色：不收集发送端事件、不拉起发送任务。接收端在断网期间是否补收历史消息需专项确认。
3. ColorOS：开启通知使用权、后台活动/自启动、必要时锁定多任务及系统电池优化设置；核对真实权限。正常待机 72 小时，穿插锁屏、夜间待机、Wi-Fi/蜂窝切换、重启和断网恢复。记录消息数、漏发、重复及延迟。系统强行停止、用户撤权或极端省电不保证恢复。
4. 前后台连续 100 次、横滑/拖动/松手、主题和自定义背景切换、横竖屏、键盘与各种权限弹窗。观察卡死、黑屏、崩溃、闪烁及服务状态。使用 Android Studio Profiler/Perfetto 确认 GPU/EGL 在后台停止，测主线程/渲染帧时间（60/120Hz 阈值 16.7/8.3ms）与慢帧比例；不能仅用 Compose 帧统计替代独立 TextureView 渲染测试。
5. 记录 APK 大小、前后台 PSS、CPU、24 小时后台耗电和 15 分钟前台操作功耗/温升；与同机同条件原版比较。不得将 PLAN.md 性能预算写成实测结果。

## 复现构建

JDK 17、Android SDK 35、Build Tools 35.0.0，使用仓库 Gradle Wrapper（官方分发地址与 SHA-256 校验）。

```sh
./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug
cd desktop && npm test
```

Android Debug 输出在 app/build/outputs/apk/debug/。GitHub Actions 仅生成调试构建和单测报告，不发布、不使用正式签名；正式签名、发布及更新地址仍待用户确认。
