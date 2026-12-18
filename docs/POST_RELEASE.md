# VaultFlow v1.0.0 发布后说明

记录 v1.0.0 正式发布后的仓库状态、交付范围、验证结论与后续维护指引。发布内容本身见 [RELEASE_NOTES.md](RELEASE_NOTES.md)。

## 发布信息

| 项 | 值 |
| :--- | :--- |
| 版本 | `1.0.0` |
| Tag | `v1.0.0`（已推送 origin） |
| 发布 Commit | `761830f feat(week-16): 全链路回归文档与 v1.0 发版` |
| 分支状态 | `master` 跟踪 `origin/main`，已同步 |
| 工作区 | 干净，无未提交改动 |
| Release | https://github.com/shmilylyp/VaultFlow/releases/tag/v1.0.0 |
| 发布日期 | 2026-12-18 |
| Author | `shmilylyp` |

## 交付范围（16 周）

| 周期 | 周次 | 交付 |
| :--- | :--- | :--- |
| 周期一 · 基础闭环 | 1~4 | Monorepo 骨架 + JWT 鉴权；Vditor 桌面 Markdown 工作台；S3/GitHub 增量同步（revision 游标）；`version + updated_at` 冲突检测与冲突副本、同步状态与重试 |
| 周期二 · 多端采集 | 5~8 | uni-app 小程序/H5（登录、列表、搜索、速记）；BYOK 加密密钥 + LLM/OCR/ASR；拍照 OCR 与录音 ASR 采集页；Gitee/GitLab/WebDAV 适配器、运行时切换与连通性测试、分包 preload |
| 周期三 · AI 与开放 | 9~12 | SSE 流式对话与场景助手；知识库检索与来源引用问答；内置 MCP Server 五工具 + Bearer JWT；Agent 配置/自动打标签/定时周报、调用日志、BYOK/托管双轨计费 |
| 周期四 · 分发与稳定 | 13~16 | 公开/密码分享、阅读页、楼中楼评论与通知；公众号/知乎/掘金/CSDN 排版与草稿箱；限流、分片上传、Docker Compose 部署；全链路回归、文档、版本更新提示、v1.0 发版 |

## 验证结论

`pnpm regression` 全绿：

- TypeScript：5/5 workspace 通过 `typecheck`。
- 构建：桌面端、小程序 H5、微信小程序三端构建成功，关键产物齐全（含 Vditor 离线资源）。
- 行为冒烟：markdown-core 四平台排版/转义/摘要；api-sdk 注入请求、tags 归一化、SSE、401 处理。
- 契约：39 个 SDK 路径 / 45 个后端端点一致；Mapper 10/10、建表 10/10。
- 一致性：版本 `1.0.0` 在 7 处统一；密钥扫描 143 文件无命中；2 份 YAML 无重复顶层键。

回归过程中修复两处脚本缺陷：草稿列表查询占位误判、新增 Controller 未纳入契约扫描。

## 版本一致性

npm workspace、Tauri、Maven、Docker 镜像统一 `1.0.0`。服务端通过 `APP_VERSION` 暴露版本；桌面端构建注入版本常量，启动时对比远端版本并提示更新。

## 已知限制

- 本机 JDK 8 无法编译 Java 21 后端；后端仅做静态回归（契约/Mapper/建表/YAML），未在真实 JVM 上启动。
- Docker Compose 未在本机运行验证（无 Docker 环境）；`docker-compose.yml` 已人工核对。

后续如需消除这两项，请在 JDK 21 + Docker 环境补一次真实启动与冒烟验证。

## 后续维护指引

- 升级与备份：见 [DEPLOYMENT.md](DEPLOYMENT.md)。升级前先备份 `vaultflow-data` 卷。
- 用户使用：见 [用户指南](USER_GUIDE.md)。
- BYOK 密钥与模型接入：见 [BYOK.md](BYOK.md)。
- MCP 外部 Agent 接入：见 [MCP.md](MCP.md)。
- 端点与响应约定：见 [API.md](API.md)。
- 进度真相源：`PROGRESS.md`（已标记 `## 项目完成`，按规则不再改动代码）。

## 状态结论

16 周路线图全部完成，v1.0.0 已发布并推送。`PROGRESS.md` 与 `DEVELOPMENT_PLAN.md` 已收尾；无自动下一步。新需求走独立版本规划（如 v1.1），不改动已发布代码。
