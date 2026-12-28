# Q Desktop

Q 电脑端：接收来自安卓备用机的短信、验证码、通知与来电提醒，在同一 Wi-Fi 下和手机互传文件。

## 功能

- **扫码配对**：打开「配对」页出示二维码，手机 Q 在「通道 → 电脑端」扫码即可配对；消息经 AES-256-GCM 端到端加密，公共 `ntfy.sh` 只能看到密文。
- **与主力机同时转发**：手机端可同时启用主力机通道和电脑端，消息会并行发送到两边。
- **局域网传输**：左侧「传输」页可以在电脑上开启局域网传输出示二维码和地址，手机用 Q 扫码或浏览器打开即可双向传文件；也可以输入手机传输页的地址和 6 位配对码反向连接；收到文件的保存位置可在设置中选择。
- **消息体验**：按天分组的消息列表、类型筛选、搜索、验证码一键复制、系统通知、托盘常驻、开机自启、深浅色界面。
- **关于 Q**：查看版本、运行平台、源码仓库及原项目许可；应用内更新和原作者在线反馈暂不启用。

## 开发

```bash
npm install
npm start
```

需要 Node.js 22.12+；Electron 运行时会安装在 `node_modules` 中。

## 构建安装包

```bash
npm run pack:mac   # 生成 mac-arm64（Apple 芯片）与 mac-x64（Intel）两个 zip（自动 ad-hoc 签名并打入 installer/ 安装教程）
npm run pack:win   # 生成 win-x64 zip
npm run pack:all   # 一次构建三端
```

产物输出到 `release/`。macOS 压缩包内含 `Q.app`、图文版 `安装教程.html` 和 `安装教程.txt`：首次在「系统设置 → 隐私与安全性 → 安全性」里点「仍要打开」即可；Windows 包未签名，SmartScreen 提示时选择「更多信息 → 仍要运行」。

## 目录

```
main.js             主进程：窗口、菜单、托盘、加密消息接收、存储与 IPC
preload.js          渲染进程安全桥接
transfer.js         局域网传输服务（主机 / 客户端）
renderer/           界面（HTML / CSS / JS）、手机浏览器传输页与图标资源
build/              应用图标（PNG / ICNS / ICO）
```

## 许可

基于 [AirBridge（mixsad）](https://github.com/mixsad/AirBridge) 二次开发，保留原作者版权与许可。

[PolyForm Noncommercial License 1.0.0](../LICENSE)，非商业用途免费使用、修改和分发。
