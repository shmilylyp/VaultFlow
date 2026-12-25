# v1.3.0 合规风控、生态插件与独立官网

## 1. 内容安全审核

服务端 `com.vaultflow.moderation` 提供可插拔审核网关：

| 模式 | 配置 | 适用 |
| :--- | :--- | :--- |
| `LOCAL`（默认） | `APP_MODERATION_PROVIDER=LOCAL` | 零配置离线敏感词库（`moderation/sensitive-words.txt`），支持 `APP_MODERATION_EXTRA_WORDS` / `APP_MODERATION_WORDS_FILE` 扩展 |
| `WECHAT` | `APP_MODERATION_PROVIDER=WECHAT` + `APP_MODERATION_WECHAT_APP_ID/SECRET` | 微信小程序 `msg_sec_check v2`，access_token 自动缓存；接口异常时由 `APP_MODERATION_WECHAT_FAIL_CLOSED=true` 默认拦截 |
| `NONE` | `APP_MODERATION_PROVIDER=NONE` | 仅可信内网自部署 |

- 审核覆盖：AI 输入/输出（流式输出按 24 字尾巴增量审核，WECHAT 模式整段审核后再下发）、公开分享、评论、多平台发布草稿；违规返回 HTTP 451。
- 客户端预检：`GET /api/moderation/status`、`POST /api/moderation/check`。
- 本地私有笔记不做内容审查，避免侵犯数据主权。

## 2. 账号注销与隐私协议

- `DELETE /api/account`（密码 + `DELETE` 二次确认）调用 `AccountDeletionService`，一次性删除 15 张业务表的用户数据、本人评论与本人分享页下全部访客评论、分享与草稿、PAT/License 设备绑定、AI 用量与订单、同步源绑定与加密凭据、附件对象存储（本地目录 / S3 前缀），最后删除 `t_user` 并释放兑换码个人绑定。
- 公开协议页 `GET /legal/privacy`、`GET /legal/terms`；桌面端登录页与小程序登录页新增协议勾选与弹窗；桌面端「设置 → 账号与隐私」提供审核状态、协议入口、全量备份与注销操作。
- 文档：`docs/PRIVACY.md`、`docs/TERMS.md`。

## 3. 桌面端代码签名

购置 Apple Developer Program 与 Windows 代码签名证书后，按 `docs/CODE_SIGNING.md` 注入 GitHub Secrets；CI 已预留 `APPLE_*` 与 `WINDOWS_CERTIFICATE*`，`scripts/windows-sign.mjs` 在注入证书时调用 `signtool` 做 SHA-256 + RFC3161 时间戳签名。未配置 Secrets 时构建不受影响。

## 4. 浏览器剪藏插件（Web Clipper）

`apps/web-clipper/` 为 Chrome / Edge Manifest V3 扩展，加载目录即可使用（快捷键 `Alt+Shift+V` / 右键菜单）：

- `content.js` 识别微信公众号、X/即刻与通用网页，转换为 Markdown。
- 全部写入走 MCP JSON-RPC（PAT `vf_pat_`，需 `read` + `write` 与 Pro 权益），不接触账号 JWT API。
- 新增 MCP 工具 `summarize_content`（AI 总结）与原有 `create_note` 组成「剪藏 → 总结 → 落库」闭环。

## 5. 多平台一键发布工作流

- `GET /api/publish/workflow` 返回公众号 / 知乎 / 掘金 / CSDN 的草稿箱入口、操作步骤与限制；`POST /api/publish/check` 返回标题长度、正文长度、图片、代码块、外链与内容安全六项检查。
- 桌面端 `PublishPanel.vue` 增加三步流程条、发布前检查、四平台一键推送、打开后台、草稿箱标记已发布。

## 6. 独立官网与文档站

`node scripts/build-site.mjs` 从 `docs/*.md` 生成零外部依赖静态站点：

- `site/index.html`：30 秒核心工作流演示动图（`assets/workflow-demo.svg`，30s CSS 循环动画）、三档免费体验表（`FREE_BASE` / `CLAUDE_TRIAL` / `FREE_PRO`，CTA 统一「免费体验 / 限时领码」）、FAQ、限时领码与交流群入口（`site/assets/community-qr.png` 可选放置群二维码）。
- `site/docs/index.html` 与 15 篇 HTML：侧栏分类与搜索、代码一键复制、表格与链接友好渲染（含 BYOK / MCP / EXTERNAL_AI）。
- 站点使用相对路径，可直接静态托管或本地打开预览。

## 7. 三档免费放量与脱敏遥测

- 商业策略：暂不收费，三档均以免费体验放量换取用户数据（`FREE_BASE` 本地基础、`CLAUDE_TRIAL` 全量 MCP + 外部 AI 接入指引 + 自带 Key、`FREE_PRO` 五源同步适配器限时试用）；零额外采购，不代付 LLM/OCR/ASR。
- 领码：`POST /api/license/claim` 按邮箱/昵称 + 问卷标签（`scene`、`primaryClient`、`batchCode`）幂等下发 `FREE-BASE` / `CLAUDE-TRIAL` / `FREE-PRO`；`POST /api/license/activate` 校验 Key 并绑定设备指纹（上限 3 台）。
- 遥测：`POST /api/telemetry/batch` 仅接收枚举事件（`app_start`、`license_activated`、`sync_result`、`clip_result`、`publish_result`、`mcp_call`）、耗时与错误码，保留 90 天，客户端可关闭；严禁笔记正文、附件内容、BYOK 明文密钥与敏感凭据落库。详见 `docs/PRIVACY.md` 与 `docs/TERMS.md`。

## 8. 验证与限制

- `pnpm regression` 全通过；JDK 21 `mvn clean package` 产出当前版本 jar。
- E2E 实测：协议页 200、内容安全拦截发布/分享/评论（451）、合规内容放行、发布工作流与检查、MCP 工具含 `summarize_content`、账号注销级联删除并撤销分享链接。
- 限制：Apple/Windows 证书需实际采购后才能消除系统警告；微信 `msg_sec_check` 需注入真实 AppID/Secret 联调；官网交流群二维码由运营者放置；真实支付渠道与公网 HTTPS 域名未联调。
