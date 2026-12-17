# VaultFlow 开发进度（定时任务读此文件决定下一步）

## 当前状态
- 周期：周期一 · 基础设施与 MVP 核心闭环
- 已完成：第 1~3 周（骨架搭建 + JWT 鉴权；桌面端 Markdown 工作台；SyncStorageAdapter + S3/GitHub 同步 + 客户端增量拉取/推送）
- 下一步：第 4 周（同步冲突检测与自动保留冲突副本；同步状态指示器与错误重试）
- 最后更新：2026-12-17

## 已完成清单
- [x] 周期一 第 1 周：pnpm Monorepo、Spring Boot 3 骨架、shared-types、api-client、schema.sql、JWT 登录鉴权
- [x] 周期一 第 2 周：桌面端集成 Vditor Markdown 编辑器（分屏预览/代码高亮/快捷键）、笔记列表与搜索、无限层级目录树、标签筛选、localStorage 防抖自动保存（Ctrl/Cmd+S 立即保存）
- [x] 周期一 第 3 周：SyncStorageAdapter 抽象、S3 兼容存储与 GitHub Contents API 适配器（manifest revision 游标）、后端增量拉取/推送接口；桌面端登录态、自动批量推送与启动拉取
- [ ] 周期一 第 4 周
- [ ] 周期二 第 5~8 周
- [ ] 周期三 第 9~12 周
- [ ] 周期四 第 13~16 周

## 推进规则（供定时任务遵守）
1. 每次运行只推进一个周次单元，不跨周。
2. 先读 `PROGRESS.md` 找“下一步”，完成后勾选对应清单。
3. 代码写入本仓库对应目录，保证可编译/可运行的最低完整性。
4. 更新本文件“当前状态”与“最后更新”。
5. commit message 格式：`feat(week-N): 简要说明`。
6. 全部 16 周完成后，在文件末尾追加 `## 项目完成`，后续任务不再改动代码。
