### 更新内容
- 新增写作金币：每新增一个有效文字积累一枚金币，删除文字同步扣减。默认每 100 字播放金币掉落音效，可自定义阈值、关闭音效和反馈动画。
- 完善全量备份与 ZIP 恢复，兼容 v1.3.2 历史备份的目录和图片链接。
- 恢复 Windows WebView2 沙箱及 SmartScreen 安全隔离。
- 完善 Windows 与 macOS 双架构的签名更新包及统一更新清单。
- 保留免费放量三档（FREE_BASE、CLAUDE_TRIAL、FREE_PRO）、设置搜索及分类。

### 安装与升级
- Windows：按处理器架构下载 x64 或 ARM64 setup.exe。
- macOS Apple Silicon：下载 aarch64.dmg；Intel：下载 x64.dmg。
- Linux：x64 / ARM64 各提供 DEB 与 AppImage。
- Android、iPhone、iPad：通过[移动网页应用](https://shmilylyp.github.io/VaultFlow/mobile/)安装至主屏幕，需连接自己的墨流 HTTPS 服务端。
- Chrome/Edge 用户可在[官网下载区](https://shmilylyp.github.io/VaultFlow/#downloads)获取剪藏扩展 ZIP。
- 升级前备份笔记（自部署用户备份数据卷）。
- 更新包使用 Tauri 签名；未配置系统级代码签名证书时，操作系统可能拦截安装，正式分发前应完成平台签名和公证，请勿关闭系统安全保护。
