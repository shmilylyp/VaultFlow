# VaultFlow 部署手册（v1.0）

## 1. 一键私有化部署（推荐）

```bash
# 腾讯云 CVM / 任意 Linux 服务器：放行 80、443（Caddy 自动 HTTPS）与可选 8090
bash deploy/setup.sh your.domain.com
# 或手工启动：cp .env.example .env && 填 VF_CRYPTO_KEY / VF_JWT_SECRET / VF_DOMAIN
# VAULTFLOW_H5_BASE=/app/ pnpm --filter @vaultflow/miniprogram build:h5
# docker compose up -d --build && docker compose ps
curl http://localhost:8090/api/sync/status
```

- 同域入口（Caddy）：`/` 官网与文档、`/app/` 手机端 H5、`/api/*` `/mcp` `/s/*` 后端 API；`VF_DOMAIN` 需已解析到本机并放行 80/443。
- 服务端口：`${VF_PORT:-8090}`。
- 数据卷：`vaultflow-data`，内含文件型 H2 库（`/data/vaultflow/vaultflow`）与分片上传目录（`/data/vaultflow/uploads`）。
- 健康检查：`GET /api/sync/status`，30s 间隔。
- 镜像标签：`vaultflow-server:1.4.0`。

## 2. 环境变量

`.env.example` 全部为占位值，**不得提交真实凭据**。

| 变量 | 必填 | 说明 |
| :--- | :--- | :--- |
| `VF_PORT` | 否 | 对外端口，默认 8090 |
| `VF_CRYPTO_KEY` | 是 | BYOK 密钥 AES-GCM 主密钥，32 字节随机串 |
| `VF_JWT_SECRET` | 是 | JWT 签名密钥 |
| `VF_DB_PASSWORD` | 否 | 文件型 H2 密码 |
| `VF_HOSTED_*` | 否 | 官方托管 AI；BYOK 模式可留空 |
| `VF_RATE_LIMIT` | 否 | 接口限流开关，默认 true |
| `VF_SYNC_PROVIDER` | 否 | `NONE`/`S3`/`GITHUB`/`GITEE`/`GITLAB`/`WEBDAV` |
| `VF_S3_*` / `VF_GITHUB_*` / `VF_GITEE_*` / `VF_GITLAB_*` / `VF_WEBDAV_*` | 按同步源 | 远端凭据 |

Compose 将 `VF_*` 映射为 Spring 的 `APP_*` / `SYNC_*` / `S3_*` 等变量。本地直接跑后端时用 `APP_*` / `SYNC_*`，见 `apps/server/README.md`。

## 3. 本地开发

```bash
# 前端
pnpm install
pnpm typecheck
pnpm regression          # 全链路回归：typecheck + 三端构建 + 契约/安全静态检查
pnpm dev                 # 桌面端 Vite（localhost:5173）

# 后端（需 JDK 21）
cd apps/server && mvn spring-boot:run
```

默认文件型 H2（`~/.vaultflow/data/notes.mv.db`，可用 `APP_DB_URL` / `APP_DATA_DIR` 覆盖），启动自动执行 `db/schema.sql`，重启不丢账号与同步配置。JDK 8 无法编译 Java 21 后端；`pnpm regression` 对此做静态检查并明确提示。

## 4. 备份与恢复

```bash
# 备份
docker run --rm -v vaultflow-data:/data -v "$PWD":/backup busybox \
  tar czf /backup/vaultflow-backup.tgz -C /data vaultflow

# 恢复（先停服务）
docker compose down
docker run --rm -v vaultflow-data:/data -v "$PWD":/backup busybox \
  tar xzf /backup/vaultflow-backup.tgz -C /data
docker compose up -d --build
```

升级：备份 → 拉取新代码 → 修改 `.env` 中 `VF_*` 如有新增 → `docker compose up -d --build`。桌面端启动会提示服务端新版本。

## 5. 安全建议

- 对外暴露时启用 HTTPS 反代；`/s/**`、分享评论接口为公开接口，按需要加 WAF/CDN 防护。
- 限流阈值见 `APP_RATE_AUTH` / `APP_RATE_AI` / `APP_RATE_WRITE`（进程内 60s 滑动窗口）。
- 密钥只从环境变量注入；日志不打印 API Key。
- 小程序端不需要 Appid 即可构建 H5；微信小程序需用自有账号导入构建产物。
