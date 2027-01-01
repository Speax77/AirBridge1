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
| Android CI #4（commit 8161d16） | 品牌清理及下载目录修改后的再次全量构建 | 构建成功；28 项测试，0 失败，0 忽略；最终调试 APK 21,975,835 字节（20.96 MiB） |

### 首次成功的 Android 构建

- [GitHub Actions #3](https://github.com/Speax77/AirBridge1/actions/runs/52268536685)
- [调试 APK 和 HTML 测试报告（ZIP）](https://github.com/Speax77/AirBridge1/actions/runs/52268536685/artifacts/18040025731)
- APK SHA-256: `6d01e2e72036fd94aae40af6db0f6cf1bc2f050b00833f3b6848f894aa2a9069`
- aapt2 核对应用名 Q、包名 com.speax77.q、版本 0.1.0-dev、targetSdk 35；apksigner 验证通过（v1/v2 调试签名）。尚未在真机安装或运行。
- CI 的临时调试签名不保证不同构建之间覆盖安装；不要将调试 APK 用于长期生产数据。

### 最新验证构建

- [GitHub Actions #4](https://github.com/Speax77/AirBridge1/actions/runs/52269417626)
- [最终调试 APK 和 HTML 测试报告（ZIP）](https://github.com/Speax77/AirBridge1/actions/runs/52269417626/artifacts/18040660209)
- APK SHA-256: `91f73911ab2465304010b8ec9baac87ef1e1539d39302942362ecb84990416d3`
- 源码 commit: `8161d1620c941fc0443b4beb54b288edcbfa1559`。最终报告提交仅更新 Markdown，不修改已验证的构建源码。ZIP SHA-256 已核对；28 项测试全部通过；包名、版本、Q 应用标签和 v1/v2 调试签名再次核验成功。

## 0.3.0-dev 性能预算与已知边界

以下除已核验的 APK 大小外，均为当前代码结构或性能预算，并非手机实测。0.1/0.2 的流体资源、渲染器和专用线程已删除，历史流体数据仅供回溯。

| 项目 | 0.3 实现/预算 |
| --- | --- |
| APK 大小 | 固定开发签名 APK 20.93 MiB（实际核验） |
| 粒子状态球 | 1152 点，6 组 Canvas 批量绘制，无流体 GLSL、EGL 工作线程；基础位置、绘制及计数数组约 67.5 KiB（不含 UI、位图、运行时和驱动） |
| 静置/暂停/错误 | 监听目标约 24Hz；暂停/错误约 12Hz；消息触发短于一秒的较快涟漪。延时与设备 vsync 共同决定实际帧率 |
| 本地背景 | 最长边限制 1440 像素，ARGB_8888 源位图理论最多 7.91 MiB；单一共享缓存最长边 1080 像素，理论最多 4.45 MiB；临时像素数组、GPU 上传及旧缓存回收另计 |
| 导航 | 四项发送端/三项接收端；点击、拖动、回弹及背景镜片跟随同一个 Pager 位置，不进行逐帧流体求解 |
| 退后台/离开首页 | 粒子只在首页有效且 Activity RESUMED 时驱动帧；关闭监听、减动画或离开首页时静态显示或不绘制 |
| 后台网络 | 空队列无额外分钟级轮询，网络恢复触发补发；前台服务、必要的接收连接、任务调度仍会消耗电量 |

实际 PSS、CPU、慢帧率、耗电及延迟仍需要 ColorOS 真机数据；这些局部预算不能推算整机应用占用或声称零卡顿。详见 PLAN.md 验收阈值。

## 真机验收（均未执行）

只在本人授权的测试设备、测试账号与测试消息上进行。记录设备型号、ColorOS/Android 版本、电池设置、权限、网络、APK commit，使用无敏感内容的测试短信与通知。

1. 发送端/接收端、各五种转发通道的发送和错误提示、断网积压及恢复、重复与长消息、来电/漏接/呼叫转移、日志、局域网传输。
2. 暂停：采集并入队、不发送；恢复：按队列发送；关闭以及接收角色：不收集发送端事件、不拉起发送任务。接收端在断网期间是否补收历史消息需专项确认。
3. ColorOS：开启通知使用权、后台活动/自启动、必要时锁定多任务及系统电池优化设置；核对真实权限。正常待机 72 小时，穿插锁屏、夜间待机、Wi-Fi/蜂窝切换、重启和断网恢复。记录消息数、漏发、重复及延迟。系统强行停止、用户撤权或极端省电不保证恢复。
4. 前后台连续 100 次、横滑/拖动/松手、主题和自定义背景切换、横竖屏、键盘与各种权限弹窗。观察卡死、黑屏、崩溃、闪烁及服务状态。使用 Android Studio Profiler/Perfetto 确认粒子帧驱动在后台停止，测主线程/渲染帧时间（60/120Hz 阈值 16.7/8.3ms）与慢帧比例；不能以模拟器帧率替代 ColorOS 真机性能。
5. 记录 APK 大小、前后台 PSS、CPU、24 小时后台耗电和 15 分钟前台操作功耗/温升；与同机同条件原版比较。不得将 PLAN.md 性能预算写成实测结果。

## 复现构建

JDK 17、Android SDK 35、Build Tools 35.0.0，使用仓库 Gradle Wrapper（官方分发地址与 SHA-256 校验）。

```sh
./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug
cd desktop && npm test
```

Android Debug 输出在 app/build/outputs/apk/debug/。GitHub Actions 仅生成调试构建和单测报告，不发布、不使用正式签名；正式签名、发布及更新地址仍待用户确认。

## 0.2.0-dev 新增验收

中间检查点 f3a4315（[CI #5](https://github.com/Speax77/AirBridge1/actions/runs/52325399531)）完整构建成功；报告 ZIP 的 SHA-256 已核对，34 项单元测试全通过，无失败或忽略。此检查点不是最终交付版本。背景模块后续独立 Kotlin/Compose 编译成功，5 项专项 JUnit 全通过。液体表面模块 5 项 JUnit 全通过（6000 次随机扰动、边界/均值、传播/阻尼、30/120Hz 轨迹），完整流体 Kotlin 模块以 Android 35 / Compose 1.7.6 / Lifecycle 2.8.7 编译通过；Mesa 软件 EGL ES3.2 四个 GLSL 程序编译链接、60 帧 RGBA16F 流场运行、透明边角及液面上下 Alpha 检查通过。均不等同于手机帧率或 GPU 驱动验证。

- 导航栏：直接从状态拖至日志，镜片和正文均随手移动，中途反向拖动、慢速松手、快速甩动、点击非相邻项均检查吸附与边界。接收模式三项同样检查。
- 自定义背景：用容易辨别位置的图片，在五页及设置之间切换，背景位置、缩放与玻璃底色保持一致。快速改动亮度、透色和模糊度，旋转屏幕或返回应用时检查缓存重建。
- 液态球：检查可见自由液面、触摸涟漪、左右拖拽液体晃动、暂停/监听/错误颜色；前后台快速切换、离开首页后不留渲染资源。EGL 软件渲染并不等同于手机上的表现。
- 外观：默认浅色、已有主题选择不被覆盖；桌面自适应/传统图标、首页无 Q 字样、设置精简，保留 APK 中的上游许可。
- ColorOS：保留前台服务和事件驱动队列；重复启动合并仅用于自动恢复，被系统拒绝仍可在前台重试，用户显式启动不受限制。省电时关闭 Android 35+ 的触摸提帧。上述均为实现和验收要求，尚非真机结果。

### 0.2.0-dev 最终整合验证（2026-12-28）

- [GitHub Actions #6](https://github.com/Speax77/AirBridge1/actions/runs/52326496063) 成功；[完整 APK 和测试报告 ZIP](https://github.com/Speax77/AirBridge1/actions/runs/52326496063/artifacts/18063311527)。
- 源码：`e09800274d6e104cf68a7d970e6e24d515ff8689`；41 项单元测试，0 失败、0 忽略。
- ZIP SHA-256：`9a429dcc752071466fb7dce2d1e0000b809b8fb786c747b4ce53526c103732fd`，已核验。
- APK：21,973,089 字节（20.96 MiB），SHA-256：`1fa3c16f27dd799e792697b1be4fb2dbdc33477e66b6bc7b6c29d2362244f92a`。aapt2 核对包名 com.speax77.q、版本 0.2.0-dev / code 2、应用名 Q、targetSdk 35；apksigner v1/v2 签名验证通过；包内 q-license.txt 与 LICENSE 逐字节一致。
- 新旧调试证书 SHA-256 不同：0.1.0-dev 为 `15721a99f4b0651390c2da99318c08362bf1b596d70532ad6f99ac236aebd553`，0.2.0-dev 为 `4870fa1ddbd52c025b82862ced75c10cc1a3fb4a5595487a6dc7d2f3ef16d16c`。无法直接覆盖安装；不要在未确认旧数据处理方案时卸载旧版。固定签名与数据迁移方式留待确认。
- 尚未连接 ColorOS 真机：实际透明效果、手势响应、前后台切换、功耗、帧率及 72 小时监听仍待验收。

## 0.3.0-dev 验收（开发中）

- 真实 Compose 1.7.6 / Kotlin 2.0.21 / Android35 依赖独立编译导航、壁纸及主题；14 项 JUnit 全通过（点击坐标、RTL、四项边界、镜片弹性及缓存尺寸/裁切/配色）；非全量构建。
- 真实 Compose/SDK 独立编译粒子组件，2 项粒子几何测试全通过；球使用 1152 点、6 组批量绘制，监听约 24 fps 目标，消息短时加速、暂停/错误降低帧率，后台无持续绘制。帧率目标并非手机实测。
- 规则迁移与转发范围 7 项 JUnit 全部通过；旧的单独规则页面、规则引擎、免打扰及可调去重移除，兼容迁移引用只读旧配置。用户确认之前不自动恢复扩大范围的转发。
- 固定开发签名证书 SHA-256：`cca9360178e47834a91293c9920d1a3644454b373497d40d2e3d4d73155d01f1`。已对既有 APK 的测试副本进行重新签名，v1/v2/v3 核验通过。原 APK 未改动。CI 产物仍用临时 Debug 证书，交付请执行 `scripts/sign-dev.sh` 并核对上述证书；私有开发密钥和密码不进入 Git 或公开产物。若丢失签名备份，不能重新生成相同证书。0.1 和 0.2 仍不可直接覆盖升级。
- 真机新增：连续点击同一标签、跨项和快速反向点选、点击正在吸附的镜片、慢滑/甩动、三项接收端、系统减动画、深浅色与背景更换；检查通知来源选择、旧限制停机及人工确认；逐项输入正确/错误密钥、关闭/启用内容加密、断网重试、第三方互操作。均尚未实机执行。

- 通道加密：5 项实际 JVM 密码测试通过（AES-256-GCM 随机 nonce、Unicode 还原、错误密钥/主题/篡改拒绝、附件认证和 ntfy 长度边界）。启用加密时不回退明文。Bark 保留其既有 GCM 协议；邮件为 TLS 传输而非端到端加密；Webhook 需要目标服务器支持自定义 Q v1 加密信封；ntfy 加密内容需 Q 接收端。内容密钥 AndroidKeyStore 存储需 Android 6.0+，实际第三方服务互操作和设备密钥存储测试仍待完成。


### 0.3.0-dev 最终构建验证（2026-12-29）

- [GitHub Actions #7](https://github.com/Speax77/AirBridge1/actions/runs/52420870631) 成功；源码 `812e1191acf07858f4112deef7a11003f780c5e8`，40 项单元测试，0 失败、0 忽略。
- CI 验证 ZIP SHA-256：`30ef07e86a16d82e3ff5877ff959cfdc49b6d9ce3b5ccae63c939053037816b9`，已核验。CI 内 APK 使用临时调试证书，不是交付安装包。
- 最终交付 `Q_0.3.0-dev.apk`：21,945,959 字节（20.93 MiB），SHA-256：`662b16a34da032fd7349552991424570982022289fcb5d86b15f9dc8da3f1109`。包名 com.speax77.q，版本 0.3.0-dev / code 3，应用名 Q，targetSdk 35。
- 固定开发签名证书 SHA-256：`cca9360178e47834a91293c9920d1a3644454b373497d40d2e3d4d73155d01f1`；v1/v2/v3、zipalign 验证通过。包内 q-license.txt 与 LICENSE 一致，无 GLSL 资源。开发私钥与密码单独备份并保存，不入 Git。
- 0.1/0.2 临时签名不同，禁止直接覆盖；未设计旧版数据导入导出，先安排旧配置和历史数据保护再更换安装。后续开发包必须复用已备份的固定证书。
- 各通道的加密类型、接收端兼容性和 Webhook/ntfy v1 信封详见 [通道加密说明](docs/q-channel-encryption.md)。未执行第三方在线互操作或 AndroidKeyStore 真机测试。
- 40 项测试通过不等于视觉或性能验收通过。尚未连接 ColorOS 真机；待检验点击、滑动及果冻回弹、背景透色、深浅色、前后台切换、72 小时后台稳定性以及 CPU/PSS/帧时间/耗电。


## Android 15 模拟器回归验收（新增，待执行）

- CI 另设 `q-device-smoke.yml`，在干净的 Android API 35 模拟器运行实际触摸检测；不替代 ColorOS 真机。
- 四项发送端连续触摸 16 次、途中中断并重新点选、重复点击当前项、两端往返拖动、切换深色后保留选中状态；三项接收端无规则页。
- 模拟三次 Activity 停止与恢复，验证前台监听服务未随 Activity 停止、显式关闭后停止；不授予短信或通知读取权限，不配置或联系真实推送通道。
- AndroidKeyStore 实际生成包装密钥，检查不同密文、解密还原、跨通道及篡改拒绝。仅使用生成的测试密钥。
- 运行命令：`bash gradlew :app:connectedDebugAndroidTest`（仅干净测试设备）。报告与设备日志由 CI 保存。普通 Android 模拟器不能证明 ColorOS 系统回收策略、72 小时监听、真实功耗或 GPU 表现。

首次设备 CI [#1](https://github.com/Speax77/AirBridge1/actions/runs/52439076205)：Android SDK 安装成功，但模拟器未在 PATH 中（`nohup: failed to run command emulator: No such file or directory`），未启动设备，5 项设备用例均未执行。普通回归 [CI #8](https://github.com/Speax77/AirBridge1/actions/runs/52439076118) 完整成功，40 项单测全部通过（0 失败、0 忽略），报告 ZIP SHA-256 已核验。设备 CI 后续采用 SDK 绝对路径、进程存活检查和独立测试 APK 编译。

第二次设备 CI [#2](https://github.com/Speax77/AirBridge1/actions/runs/52440509287)：真实 `compileDebugAndroidTestKotlin`、`assembleDebugAndroidTest` 全部通过（2m53s）；KVM 硬件加速可用，启动器报告 AVD 名称不存在。5 项设备用例仍未运行。统一显式 `ANDROID_USER_HOME`、`ANDROID_AVD_HOME`，创建 AVD 后检查 ini 和设备列表再启动。普通构建 CI #9 通过。


### 第三次设备测试与 0.3.1-dev 修复

[设备 CI #3](https://github.com/Speax77/AirBridge1/actions/runs/52441292153) 成功启动 Android 15/API 35 模拟器，实际执行 5 项设备测试：4 通过，1 失败，0 跳过。已校验报告 ZIP SHA-256 `0a8c4874bf47fe570e5b1dedbcedfd57e0f87e7b1e342063886335656c7ef642`。快速点击（13.350s）、往返拖动及深色切换（4.754s）、前后台 3 次服务状态（6.252s）、AndroidKeyStore（0.455s）通过。用例用时不是界面延迟或性能指标。

发送端四项切换至接收端三项时，Pager 的旧 LazyLayout key provider 可能继续用索引 3 访问三项列表，抛出 IndexOutOfBoundsException。修复：用 Pager 实例标识 TabPages 子树，角色改变时重建分页容器及其焦点和滚动状态；同一角色内部仍复用原 Pager，不改变点击、滑动或动画。增强测试：从发送端最后一页切到接收端，再从接收端最后一页切回发送端。0.3.1-dev / code 4 待完整回归及固定签名打包。


[设备 CI #4](https://github.com/Speax77/AirBridge1/actions/runs/52442672613)（候选版本 d01dd5a）：原越界异常已不再发生；角色切换到三项页面后首次触摸日志项未选中，断言失败（QDeviceSmokeTest.kt:110）。其余 4 项设备测试通过，普通构建 CI #11 及 40 项单测全部通过。该候选 APK 未交付。将角色边界的 Compose key 从单独分页容器提升到整个 SignalStage，使导航栏、手势、焦点和分页同生命周期重建；壁纸主机在外层保持。这次继续使用 0.3.1-dev / code 4 版本号，等待完整回归。


### 0.3.1-dev 最终验收（2026-12-29）

- 最终源码 `307c21e30bd105cda1fd0e58cfb7146843e3e990`；[普通 CI #12](https://github.com/Speax77/AirBridge1/actions/runs/52443827741) 完整成功，40 项 JVM 单测（0 失败、0 忽略），ZIP SHA-256 `f870dedceb09e0afe5ad50569c5b1d8028c9515e6eac7ac3eedefe24145a266c` 已核验。
- [设备 CI #5](https://github.com/Speax77/AirBridge1/actions/runs/52443827724) Android 15 模拟器实测 5 项全通过、0 失败、0 跳过，报告 ZIP SHA-256 `453a193b9d3d7370e561c76810a0f2471b1130975d64de1433210e4c7557acee` 已核验。快速触摸 10.440s、角色双向切换及接收端触摸 5.386s、滑动及暗色 4.709s、前台服务 Activity 停止/恢复三次 8.239s、AndroidKeyStore 0.768s；均为整个测试用例的运行时间，不代表导航延迟或功耗。前两个候选发现的越界和首次点击问题均在此回归用例中通过。
- 最终固定签名交付 APK：`Q_0.3.1-dev.apk`，21,945,959 字节（20.93 MiB），SHA-256 `56ef3dca8ea5647b901111c8e70ea310ee3e4b2bc1e8de540f1c1d9522459679`。包名 com.speax77.q，versionCode 4，versionName 0.3.1-dev，targetSdk 35，应用名 Q；与 0.3.0-dev 相同的固定证书 `cca9360178e47834a91293c9920d1a3644454b373497d40d2e3d4d73155d01f1`，v1/v2/v3、zipalign、包内许可均核验。0.3.0-dev 可正常覆盖升级（仍需设备安装确认）；0.1/0.2 临时签名不同。
- 尚未运行实体 ColorOS 72 小时、100 次切换及实际帧时间、PSS、CPU、耗电或第三方服务互操作。普通 Android 模拟器中服务短时保持运行并不证明 ColorOS 后台杀进程策略。

### 0.3.2-dev 最终验收（2026-12-29）

- 源码 `ecc1b659cbe2090ebf5f063c364eff973d78a49a`，树 `ac3358c3bf0feaaa01811b3aa8fef0b48106f811`；[普通 CI](https://github.com/Speax77/AirBridge1/actions/runs/52447016051) 完整成功，38 项 JVM 单测，0 失败、0 忽略（删除两项不再适用的粒子几何测试）；报告 ZIP SHA-256 `2bf5ab486387f536ef900c9729a0ad6d2ef749ea73b335401bcad08eff5bdb4a` 已核验。
- [设备 CI](https://github.com/Speax77/AirBridge1/actions/runs/52447016063) 成功，Android 15 模拟器实测 6 项全部通过（0 失败、0 跳过）：引导从接收端角色重选发送端，逐步单次触摸跳过/下一步进入应用；导航快速点击、两端拖动及暗色切换、角色双向切换、Activity 3 次停止/恢复服务状态、AndroidKeyStore。报告 ZIP SHA-256 `8eaa6b57f434c6af9cd5739911fbc6f09b32a9b77e0f872980ff0205a30d6ba6` 已核验。
- 固定签名 APK：`Q_0.3.2-dev.apk`，21,933,671 字节（20.92 MiB），SHA-256 `07ebccdf91fdb2766f7d5d4f2cb03573557c48d2c41c8cda90f13ac65f4dbc3c`。包名 com.speax77.q，versionCode 5，versionName 0.3.2-dev，targetSdk 35，应用名 Q，固定证书 SHA-256 `cca9360178e47834a91293c9920d1a3644454b373497d40d2e3d4d73155d01f1`；v1/v2/v3、zipalign、包内许可及保存大小已核验，签名与 0.3.0/0.3.1 一致。
- 当前版本删除粒子展示及其每帧渲染、几何缓存和专用消息订阅，前述 0.3.0 粒子预算不再适用。导航仅调整共享壁纸采样混合、底色、阴影与镜片透明度，未新增 GPU 模拟；引导移除 900 ms 点击冷却及整页动画。250 ms 权限弹窗防误触仍保留。后台转发与恢复策略不变。上述为实现与模拟器功能回归，不是实体 ColorOS 的帧率、功耗、内存、视觉或长期保活实测。

### Echo 1.0.1-dev

[构建与单测](https://github.com/Speax77/AirBridge1/actions/runs/53102275234) 对应提交 `94bae28afdfd21b7b9268662257d3c5ccf499df6`。29 项单元测试全部通过，0 跳过。新增状态环优先级、快速与慢速发送、失败后恢复的测试，更新椭圆浮起、拖动宽度及边界测试。构建 ZIP 的 SHA-256 已核验为 `fa824c58aef16037d3b6061fa1a129c1fc7ec978afbdfed5d2957defa9dc621d`。

同签名开发包 `Echo_1.0.1-dev.apk`，18,620,357 字节，SHA-256 为 `664640b538deab0f9c92591afe0749d853b426afb1707d1a0e93c2bd7728100b`。版本号 7，包名 com.speax77.q。证书 SHA-256 与上版一致，签名 v1/v2/v3、zipalign、许可证文件、权限清单均已比对。安装包增加 20 KiB，不能据此推断运行内存和耗电。

[Android 15 模拟器](https://github.com/Speax77/AirBridge1/actions/runs/53102275230) 8 项用例全部通过，0 失败，0 跳过。覆盖快速点击、拖动中预览与松手切页、滑回原处、深色切换、关闭及暂停状态、前后台三次切换、设备密钥、记录上限和计数迁移。设备报告 ZIP 的 SHA-256 已核验为 `41ac6bbe61a1da4b4e288805fe4f3782a91772d5f409872131830206c96c8527`。

仍需实体设备核对高透效果、实际刷新率、功耗与 ColorOS 长期保活，以及真实来电和 Bark 收取效果。

## Echo 1.0.2-dev · code 8

[3e89018 构建](https://github.com/Speax77/AirBridge1/actions/runs/53117833953) 的 30 项单元测试全部通过，0 跳过。参考图外框为 1064 × 167，按该尺寸检查静止和按下时的滑块宽高，同时保留窄屏、反向布局和拖动边界的检查。构建报告 SHA-256 为 `42f5a77575485dd9e45fadc7ec666459aee3c8206ec83ca083aa3de912a177b2`。

`Echo_1.0.2-dev.apk` 共 18,624,453 字节，SHA-256 为 `690645638b23eb5436a57427437be80294215258d892aa820a90dac41fd12485`。包名、签名证书与 1.0.1-dev 一致，权限清单无变化，v1/v2/v3、zipalign、文件完整性及许可证检查通过。

[Android 15 模拟器](https://github.com/Speax77/AirBridge1/actions/runs/53117833928) 的 9 项用例全部通过，0 跳过。已检查 1080 像素宽屏幕的静止、按住、拖动、松手、深色与设置列表透色截图。按下「记录」时高亮先移动，取消后「状态」仍被选中。拖动松手后「记录」被选中。设备报告 SHA-256 为 `d21bd83006485630c8511f65250520f0909692395dfe18cc3b1da550bb8cd33e`。

尚未在 ColorOS 真机验证触感、帧率和覆盖安装。

## Echo 1.0.3-dev · code 9

[66604fd 构建](https://github.com/Speax77/AirBridge1/actions/runs/53120122997) 30 项单元测试通过。[Android 15 模拟器](https://github.com/Speax77/AirBridge1/actions/runs/53120122952) 11 项测试通过，0 跳过。已核对两份报告的 SHA-256。

测试仅使用干净的模拟器和本机测试配置。切换短信开关后确认接收器注销并重新注册。暂停外发，用模拟器控制台送达一条普通短信和一条测试验证码。验证两条短信恰好生成两条待发记录，发送次数均为 0，检查页的数据源显示已入队。另测中文短信、验证码、空白内容与重复投递。未验证真实运营商、ColorOS 系统投递及 iPhone 最终收取。

`Echo_1.0.3-dev.apk` 共 18,628,549 字节，SHA-256 为 `41c57bb572c8b6be43d74e7d1cb52ca8c2c19e501d7ead08bf6351597e417340`。沿用开发证书。权限清单与上版一致，签名 v1/v2/v3、包名、版本、zipalign、许可证与文件完整性检查均已通过。

## Echo 1.0.4-dev · code 10

[9fbe427 构建](https://github.com/Speax77/AirBridge1/actions/runs/53123418677) 的 32 项单元测试通过，0 跳过。新增检查覆盖从三种浮起高度回落、固定目标位置时宽高逐步收回、最终尺寸与中途宽度。

`Echo_1.0.4-dev.apk` 共 18,632,645 字节，SHA-256 为 `f29489615bd5be218339f41e84efa4ecbb71811b7e17fcf8afb404a95feb4fc7`。沿用开发证书。包名、权限清单与上版一致，签名 v1/v2/v3、版本、zipalign、许可证和文件完整性检查通过。

[Android 15 模拟器](https://github.com/Speax77/AirBridge1/actions/runs/53123418665) 的 12 项测试全部通过，0 跳过。按住「记录」后松手，每 64 毫秒从画面测一次中间标签蓝色图标和文字的总高度，含松手前的值依次为 120、118、113、110、108、108、108、108 像素。高亮保留在中间，切页后「记录」选中。逐像素对比 1.0.3-dev 和 1.0.4-dev 同一模拟器配置的 7 组导航栏截图，静止、按住、预览、拖动、松手后、深色和列表透色各组均无差异。两份测试报告的 SHA-256 均已核对。未测 ColorOS 真机触感和实际帧率。

## Echo 1.0.5-dev · code 11

[c031e8e 构建](https://github.com/Speax77/AirBridge1/actions/runs/53161909260) 的 33 项单元测试全部通过，0 跳过。新测试逐一核对短信、通知、来电、未接来电、测试五个分组名。加密和普通推送共用同一份分组设置。比对两版 APK 的应用代码，1.0.4-dev 中存在的旧分组前缀已移除，五个 Echo 标签均在 1.0.5-dev 包内。

`Echo_1.0.5-dev.apk` 共 18,632,645 字节，SHA-256 为 `ba3381bb9199fe7b3ec4538f7d2015ebeb355b4aec37ed45940634dde391cee7`。签名证书、包名、权限清单和许可文件与上一版相同，签名 v1/v2/v3、版本、zipalign 和完整性检查通过。

[Android 15 模拟器](https://github.com/Speax77/AirBridge1/actions/runs/53161909273) 的 12 项测试通过，0 跳过。两份构建报告均已校验 SHA-256。未向真实设备发送消息，尚未实测 iPhone 上的 Bark 展示。
