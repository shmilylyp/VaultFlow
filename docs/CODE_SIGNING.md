# 桌面端代码签名与采购清单（v1.3.0）

目标：消除 Windows SmartScreen「未知发布者/高风险」与 macOS Gatekeeper「无法验证开发者」拦截。

> 说明：证书需陛下自行购置，仓库不保存任何私钥、`.pfx` / `.p12` 或密码。以下为已经接入 CI 的配置位与采购清单；**未配置 Secrets 时 CI 仍按原流程产出自签名/未公证安装包**，不会构建失败。

## 1. Windows 代码签名证书（推荐 EV，其次 OV）

采购：
- 微软官方合作 CA（DigiCert / Sectigo / GlobalSign / 华为云 / 阿里云等）购买 **代码签名证书（Code Signing）**，SSL 证书无效。
- 个人/小团队通常选 OV（价格较低，SmartScreen 需积累声誉或提交人工审核）；企业主体选 **EV**（安装时立即获得 SmartScreen 信任，无警告）。
- 2023-06 后多数证书强制硬件 Token 或云签名；若无 `.pfx` 导出，需改用 CA 提供的云签名工具并调整 `scripts/windows-sign.mjs` 的 `signtool` 调用。

配置 GitHub Secrets（Settings → Secrets and variables → Actions）：
| Secret | 内容 |
| --- | --- |
| `WINDOWS_CERTIFICATE` | `.pfx` 文件 Base64 单行文本（`certutil -encode certificate.pfx base64cert.txt`） |
| `WINDOWS_CERTIFICATE_PASSWORD` | `.pfx` 导出密码 |
| `WINDOWS_TIMESTAMP_URL` | 可选，默认 `http://timestamp.digicert.com` |

CI 已通过 `tauri.conf.json` 的 `bundle.windows.signCommand` 调用 `scripts/windows-sign.mjs %1`，对 NSIS 安装包用 SHA-256 + RFC3161 时间戳签名。

验证：
```powershell
signtool verify /pa /v VaultFlow_1.3.0_x64-setup.exe
```

## 2. Apple Developer Program + Developer ID 公证

采购：
- 付费 Apple Developer Program（$99/年），账号持有人创建 **Developer ID Application** 证书（免费账号不能公证）。
- 钥匙串导出 `.p12`（含私钥）并设密码，生成 App 专用密码（appleid.apple.com）。

配置 GitHub Secrets：
| Secret | 内容 |
| --- | --- |
| `APPLE_CERTIFICATE` | `.p12` 的 Base64 单行文本（`openssl base64 -A -in certificate.p12`） |
| `APPLE_CERTIFICATE_PASSWORD` | `.p12` 导出密码 |
| `APPLE_SIGNING_IDENTITY` | `Developer ID Application: Name (TEAMID)`，用 `security find-identity -v -p codesigning` 查看 |
| `APPLE_ID` | Apple ID 邮箱 |
| `APPLE_PASSWORD` | App 专用密码（非主密码） |
| `APPLE_TEAM_ID` | 10 位 Team ID |
| `KEYCHAIN_PASSWORD` | CI 临时钥匙串随机密码 |

CI 在检测到 `APPLE_SIGNING_IDENTITY` 时自动将 `tauri.conf.json` 的 `signingIdentity` 由 `-`（ad-hoc）替换为真实身份，Tauri 自动导入证书并提交公证。

验证（macOS）：
```bash
spctl -a -vv -t install VaultFlow_1.3.0_aarch64.dmg
codesign -dv --verbose=4 /Applications/VaultFlow.app
```

## 3. 与 Updater 密钥的区别
- `TAURI_SIGNING_PRIVATE_KEY`（已配置）：minisign 密钥，用于 `latest.json` 更新包完整性校验。
- 上述 Apple / Windows 证书：用于操作系统信任开发者身份。
- 两套密钥互相独立，不要复用。

## 4. 小程序端提审提示
微信小程序审核除代码签名外，还要求：
- 《用户服务协议》与《隐私政策》入口与勾选同意（已在 `pages/auth/index.vue` 实现）。
- 内容安全接入（已在服务端实现 `LOCAL` 词库 + `WECHAT msg_sec_check v2` 适配器，提审前把 `APP_MODERATION_PROVIDER=WECHAT` 与 AppID/Secret 注入 Cloud 环境）。
- 用户自助注销入口（桌面端「设置 → 账号与隐私」+ `DELETE /api/account`）。
