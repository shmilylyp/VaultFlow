# VaultFlow 开发进度（定时任务读此文件决定下一步）

## 当前状态
- 周期：周期一 · 基础设施与 MVP 核心闭环
- 已完成：第 1~5 周（骨架搭建 + JWT 鉴权；桌面端 Markdown 工作台；SyncStorageAdapter + S3/GitHub 同步 + 客户端增量拉取/推送；version+updated_at 冲突检测与冲突副本、状态指示器与错误重试；uni-app 小程序骨架、登录态、笔记列表/搜索/轻量阅读/速记 Append）
- 下一步：第 6 周（后端 BYOK AI 能力适配器：配置加密存储、OCR 与语音转写接口）
- 最后更新：2026-12-17

## 已完成清单
- [x] 周期一 第 1 周：pnpm Monorepo、Spring Boot 3 骨架、shared-types、api-sdk、schema.sql、JWT 登录鉴权
- [x] 周期一 第 2 周：桌面端集成 Vditor Markdown 编辑器（分屏预览/代码高亮/快捷键）、笔记列表与搜索、无限层级目录树、标签筛选、localStorage 防抖自动保存（Ctrl/Cmd+S 立即保存）
- [x] 周期一 第 3 周：SyncStorageAdapter 抽象、S3 兼容存储与 GitHub Contents API 适配器（manifest revision 游标）、后端增量拉取/推送接口；桌面端登录态、自动批量推送与启动拉取
- [x] 周期一 第 4 周：基于 version + updated_at 的冲突检测、自动生成「冲突副本」并回流客户端；推送版本落后拒绝重拉；同步状态健康度指示器与失败重试计数
- [x] 周期二 第 5 周：uni-app Vue 3 + TS 初始化（H5/微信小程序），接入 @vaultflow/api-sdk 与登录态，笔记列表/全文搜索/轻量阅读/速记 Append 写入 Inbox；api-sdk 支持注入请求实现并归一化 tags
- [ ] 周期二 第 6~8 周
- [ ] 周期三 第 9~12 周
- [ ] 周期四 第 13~16 周

## 推进规则（供定时任务遵守）
1. 按 AI 效率推进：每次运行连续实现 2~4 个周次（目标 4 个），允许跨周期，不跳周。
2. 先读 `PROGRESS.md` 找“下一步”，每完成一个周次就勾选对应清单。
3. 代码写入本仓库对应目录，保证可编译/可运行的最低完整性，不留 TODO 空壳代替核心功能。
4. 更新本文件“当前状态”与“最后更新”。
5. 每个周次一个独立 commit，格式：`feat(week-N): 简要说明`。
6. 全部 16 周完成后，在文件末尾追加 `## 项目完成`，后续任务不再改动代码。
