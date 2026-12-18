# VaultFlow 用户指南（v1.0）

> 墨流 · 本地优先的 AI 知识与发布工作台。

## 1. 三种使用方式

| 方式 | 入口 | 适用 |
| :--- | :--- | :--- |
| 桌面端 | `apps/desktop`（Tauri 2 + Vue 3） | 主战场：Markdown 编辑、目录/标签、AI、同步、分享、发布 |
| 小程序 / H5 | `apps/miniprogram`（uni-app） | 随手速记、拍照 OCR、录音 ASR、阅读与评论 |
| 服务端 | `apps/server`（Spring Boot 3） | 同步网关、AI 代理、MCP、公开分享、草稿箱 |

本地开发：`pnpm install && pnpm dev`；一键部署见 [DEPLOYMENT.md](DEPLOYMENT.md)。

## 2. 桌面端

- **本地优先**：笔记先写 `localStorage`，顶部显示「保存中 / 已保存到本地」，`Ctrl/Cmd + S` 立即落盘。
- **编辑**：左侧目录树 + 笔记列表 + 标签栏；Vditor 支持分屏预览、代码高亮、快捷键，离线资源随构建同步。
- **同步**：顶部登录后端账号后自动推送/拉取；「同步源」可切换 GitHub/Gitee/GitLab/S3/WebDAV（凭据由服务端环境变量注入，切换仅内存态）。
- **冲突**：双端同改一篇笔记时按 `version + updated_at` 检测，自动生成「冲突副本」，不覆盖原笔记。
- **AI 助手**：总结 / 扩写 / 润色 / 翻译流式输出；知识库问答带 `[n]` 来源引用，可点击跳回笔记。
- **Agent / 计费**：自定义 System Prompt、自动打标签、定时周报；BYOK 与官方托管双轨计费。
- **分享**：选中笔记 →「分享」→ 生成公开或密码链接；`http://<host>/s/<shareId>` 可直接阅读并评论。
- **多平台发布**：「多平台发布」面板预览公众号/知乎/掘金/CSDN 内联样式，支持复制 HTML、推送草稿、管理草稿箱。
- **版本更新**：启动后检查服务端 `/api/version`；发现更高版本显示横幅，可跳转 Release 页。检查失败不阻塞使用。

## 3. 小程序 / H5

- 登录后在笔记列表搜索、阅读全文；速记追加写入 `Inbox`。
- 采集页在 `pages/capture` 分包：`photo` 拍照走 OCR，`voice` 长录音走 ASR；结果可预览编辑后存笔记。
- AI 页支持流式对话与知识库问答；发布页做多平台排版预览。
- 分享页在 `pages/share` 分包，支持 rich-text 阅读、密码解锁、评论/回复。
- H5 构建会提示未配置 Appid，不影响运行；微信小程序需用自己的 Appid 导入 `dist/build/mp-weixin`。

## 4. 配置速查

- BYOK 密钥配置：[BYOK.md](BYOK.md)
- MCP 客户端接入：[MCP.md](MCP.md)
- API 清单：[API.md](API.md)
- 部署与备份：[DEPLOYMENT.md](DEPLOYMENT.md)

## 5. 已知限制

- 后端要求 JDK 21；本机 JDK 8 环境无法本地编译后端，静态回归仍可通过。
- 官方托管 AI 默认关闭；未配置 BYOK 时 AI 调用会返回明确错误提示。
- Docker Compose 未在本机运行验证，部署前请检查 `.env` 中的必填随机密钥。
