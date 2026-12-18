# VaultFlow v1.0 发布说明

## 核心能力

- 桌面端 Markdown 工作台：Vditor 离线资源、目录树/标签/搜索、本地自动保存与同步状态。
- 多端同步：GitHub / Gitee / GitLab / S3 / WebDAV 可插拔适配器，manifest revision 增量同步，`version + updated_at` 冲突副本。
- 小程序 / H5：登录、速记、拍照 OCR、录音 ASR、AI 对话、知识库问答、分享阅读与评论。
- AI 与 Agent：BYOK 加密密钥、OpenAI 兼容 LLM/OCR/ASR、SSE 流式对话、知识库引用问答、自定义 Agent、定时周报、双轨计费。
- 开放生态：内置 MCP Server 五工具，Bearer JWT 鉴权。
- 内容分发：公开/密码分享、楼中楼评论与通知、公众号/知乎/掘金/CSDN 多平台排版与草稿箱。
- 稳定性：接口限流、大文件分片上传、Docker Compose 一键私有化部署。
- v1.0 新增：`pnpm regression` 全链路回归、用户/API/部署/BYOK/MCP 文档、服务端版本端点与桌面端更新提示。

## 版本一致性

- npm workspace / Tauri / pom / Docker 镜像统一 `1.0.0`。
- 服务端通过 `APP_VERSION` 暴露版本；桌面端构建注入 `__VAULTFLOW_VERSION__`，启动时对比并提示。

## 验证

`pnpm regression` 通过：typecheck、桌面/H5/微信小程序构建、关键产物、markdown-core 与 api-sdk 行为冒烟、前后端 API 路径契约、Mapper/建表一致性、版本一致性、密钥扫描、YAML 检查。

后端为 Java 21，本机 JDK 8 环境未本地编译；Docker 未在本机运行验证。

## 升级

见 [DEPLOYMENT.md](DEPLOYMENT.md)。升级前先备份 `vaultflow-data` 卷。
