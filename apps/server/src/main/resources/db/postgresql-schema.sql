-- 由 scripts/generate-db-ddl.mjs 从 schema.sql 派生 · PostgreSQL 15+
-- 用法：APP_DB_URL=jdbc:postgresql://host:5432/vaultflow APP_DB_DRIVER=org.postgresql.Driver
--      APP_DB_USERNAME=... APP_DB_PASSWORD=... APP_SQL_INIT_MODE=once
-- 第 1 周：最小建表集合（H2 MySQL 兼容模式；生产替换为 MySQL/PostgreSQL DDL）

CREATE TABLE IF NOT EXISTS t_user (
  id VARCHAR(36) PRIMARY KEY,
  username VARCHAR(64) NOT NULL UNIQUE,
  password_hash VARCHAR(255) NOT NULL,
  email VARCHAR(128),
  plan VARCHAR(16) NOT NULL DEFAULT 'FREE',
  plan_type VARCHAR(16) NOT NULL DEFAULT 'FREE',
  expire_at TIMESTAMP,
  quota INT NOT NULL DEFAULT 3,
  quota_used BIGINT NOT NULL DEFAULT 0,
  quota_total BIGINT NOT NULL DEFAULT 0,
  banned BOOLEAN NOT NULL DEFAULT FALSE,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS t_note (
  id VARCHAR(36) PRIMARY KEY,
  user_id VARCHAR(36) NOT NULL,
  title VARCHAR(255) NOT NULL,
  content_md TEXT,
  folder_id VARCHAR(36),
  tags VARCHAR(1000),
  version INT NOT NULL DEFAULT 1,
  content_hash VARCHAR(64),
  is_deleted BOOLEAN NOT NULL DEFAULT FALSE,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_note_user ON t_note(user_id);
CREATE INDEX IF NOT EXISTS idx_note_updated ON t_note(updated_at);

CREATE TABLE IF NOT EXISTS t_ai_provider_config (
  id VARCHAR(36) PRIMARY KEY,
  user_id VARCHAR(36) NOT NULL,
  capability VARCHAR(16) NOT NULL,
  base_url VARCHAR(512),
  encrypted_api_key TEXT,
  model_name VARCHAR(128),
  is_default BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE IF NOT EXISTS t_share_page (
  share_id VARCHAR(36) PRIMARY KEY,
  user_id VARCHAR(36) NOT NULL,
  note_id VARCHAR(36) NOT NULL,
  access_type VARCHAR(16) NOT NULL DEFAULT 'PUBLIC',
  password_hash VARCHAR(255),
  expire_at TIMESTAMP,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS t_comment (
  id VARCHAR(36) PRIMARY KEY,
  share_id VARCHAR(36) NOT NULL,
  parent_id VARCHAR(36),
  user_id VARCHAR(36),
  content TEXT,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 第 14 周：多平台草稿箱（排版 HTML + 原始 Markdown）
CREATE TABLE IF NOT EXISTS t_publish_draft (
  id VARCHAR(36) PRIMARY KEY,
  user_id VARCHAR(36) NOT NULL,
  note_id VARCHAR(36),
  platform VARCHAR(16) NOT NULL,
  title VARCHAR(255) NOT NULL,
  markdown TEXT,
  html TEXT,
  status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_draft_user ON t_publish_draft(user_id, created_at);

-- 第 13 周：消息通知（分享评论 / 楼中楼回复）
CREATE TABLE IF NOT EXISTS t_notification (
  id VARCHAR(36) PRIMARY KEY,
  user_id VARCHAR(36) NOT NULL,
  type VARCHAR(24) NOT NULL,
  content VARCHAR(512),
  ref_id VARCHAR(36),
  is_read BOOLEAN NOT NULL DEFAULT FALSE,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_notify_user ON t_notification(user_id, is_read);

-- 第 12 周：AI Agent 工作流配置（自定义 System Prompt / 自动打标签 / 定时周报）
CREATE TABLE IF NOT EXISTS t_agent_config (
  id VARCHAR(36) PRIMARY KEY,
  user_id VARCHAR(36) NOT NULL,
  name VARCHAR(128) NOT NULL,
  system_prompt TEXT,
  scene VARCHAR(32),
  auto_tag BOOLEAN NOT NULL DEFAULT FALSE,
  weekly_report BOOLEAN NOT NULL DEFAULT FALSE,
  weekly_cron VARCHAR(64),
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_agent_user ON t_agent_config(user_id);

-- 第 12 周：API 调用日志（BYOK / 官方托管统一审计）
CREATE TABLE IF NOT EXISTS t_api_call_log (
  id VARCHAR(36) PRIMARY KEY,
  user_id VARCHAR(36) NOT NULL,
  capability VARCHAR(16) NOT NULL,
  billing_mode VARCHAR(16),
  model VARCHAR(128),
  tokens_in INT NOT NULL DEFAULT 0,
  tokens_out INT NOT NULL DEFAULT 0,
  latency_ms BIGINT NOT NULL DEFAULT 0,
  success BOOLEAN NOT NULL DEFAULT TRUE,
  error_msg VARCHAR(512),
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_apilog_user ON t_api_call_log(user_id, created_at);

-- 第 12 周：双轨计费账户（BYOK 不扣减；HOSTED 按 tokens 扣减额度）
CREATE TABLE IF NOT EXISTS t_billing_account (
  user_id VARCHAR(36) PRIMARY KEY,
  mode VARCHAR(16) NOT NULL DEFAULT 'AUTO',
  quota_used BIGINT NOT NULL DEFAULT 0,
  quota_total BIGINT NOT NULL DEFAULT 1000000,
  quota_reset_at TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 远程同步配置（按用户持久化；凭据由 CryptoService AES-GCM 加密后落库）
CREATE TABLE IF NOT EXISTS t_sync_config (
  user_id VARCHAR(36) PRIMARY KEY,
  provider VARCHAR(24) NOT NULL DEFAULT 'NONE',
  settings_json TEXT,
  encrypted_secrets TEXT,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 外部 AI 工具个人访问令牌（WorkBuddy/豆包/千问等），仅存 SHA-256 摘要
CREATE TABLE IF NOT EXISTS t_access_token (
  id VARCHAR(36) PRIMARY KEY,
  user_id VARCHAR(36) NOT NULL,
  name VARCHAR(64) NOT NULL,
  client VARCHAR(24) NOT NULL DEFAULT 'custom',
  token_hash VARCHAR(64) NOT NULL UNIQUE,
  prefix VARCHAR(16) NOT NULL,
  scopes VARCHAR(64) NOT NULL DEFAULT 'read',
  expires_at TIMESTAMP,
  folder_scope VARCHAR(64),
  last_used_at TIMESTAMP,
  revoked_at TIMESTAMP,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_token_user ON t_access_token(user_id);

-- 授权与权益：兑换码（面包多 / 爱发电 / Gumroad 发码，仅存 SHA-256 摘要）
CREATE TABLE IF NOT EXISTS t_license_key (
  id VARCHAR(36) PRIMARY KEY,
  code_hash VARCHAR(64) NOT NULL UNIQUE,
  code_hint VARCHAR(16) NOT NULL,
  plan_type VARCHAR(16) NOT NULL DEFAULT 'PRO',
  duration_days INT NOT NULL DEFAULT 365,
  quota INT NOT NULL DEFAULT 3,
  batch VARCHAR(64),
  status VARCHAR(16) NOT NULL DEFAULT 'UNUSED',
  activated_by VARCHAR(36),
  activated_at TIMESTAMP,
  expires_at TIMESTAMP,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_license_batch ON t_license_key(batch, status);

-- 授权与权益：设备指纹绑定（Pro 默认最多 3 台桌面端）
CREATE TABLE IF NOT EXISTS t_license_device (
  id VARCHAR(36) PRIMARY KEY,
  user_id VARCHAR(36) NOT NULL,
  license_id VARCHAR(36),
  device_fingerprint VARCHAR(64) NOT NULL,
  device_name VARCHAR(128),
  last_seen_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_device_user ON t_license_device(user_id);
CREATE UNIQUE INDEX IF NOT EXISTS idx_device_user_fp ON t_license_device(user_id, device_fingerprint);

-- 最低限度数据保障：脱敏诊断日志（不含笔记正文与密钥）
CREATE TABLE IF NOT EXISTS t_diagnostic_log (
  id VARCHAR(36) PRIMARY KEY,
  user_id VARCHAR(36),
  level VARCHAR(12) NOT NULL DEFAULT 'ERROR',
  channel VARCHAR(32) NOT NULL DEFAULT 'desktop',
  app_version VARCHAR(32),
  error_type VARCHAR(128),
  message VARCHAR(512),
  stack_hash VARCHAR(64),
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_diag_created ON t_diagnostic_log(created_at);

-- v1.2.0 AI 计量网关：按用户按日的 Token / OCR 页数 / ASR 秒数统计
CREATE TABLE IF NOT EXISTS t_ai_usage_daily (
  id VARCHAR(64) PRIMARY KEY,
  user_id VARCHAR(36) NOT NULL,
  stat_date VARCHAR(10) NOT NULL,
  tokens_in BIGINT NOT NULL DEFAULT 0,
  tokens_out BIGINT NOT NULL DEFAULT 0,
  ocr_pages INT NOT NULL DEFAULT 0,
  asr_seconds INT NOT NULL DEFAULT 0,
  call_count INT NOT NULL DEFAULT 0,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_usage_user_date ON t_ai_usage_daily(user_id, stat_date);

-- v1.2.0 AI 加油包订单：支付回调幂等，成功后自动补充额度或升级权益/发码
CREATE TABLE IF NOT EXISTS t_ai_topup_order (
  id VARCHAR(36) PRIMARY KEY,
  user_id VARCHAR(36) NOT NULL,
  provider VARCHAR(24) NOT NULL DEFAULT 'MOCK',
  pack_code VARCHAR(32) NOT NULL,
  amount_cents BIGINT NOT NULL DEFAULT 0,
  quota_tokens BIGINT NOT NULL DEFAULT 0,
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  external_id VARCHAR(128),
  paid_at TIMESTAMP,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_order_user ON t_ai_topup_order(user_id, created_at);

-- v1.2.0 同步冲突可视化：多端并发修改不静默覆盖，待用户三选一
CREATE TABLE IF NOT EXISTS t_sync_conflict (
  id VARCHAR(36) PRIMARY KEY,
  user_id VARCHAR(36) NOT NULL,
  note_id VARCHAR(36) NOT NULL,
  provider VARCHAR(24),
  local_title VARCHAR(255),
  local_content TEXT,
  local_updated_at VARCHAR(48),
  remote_title VARCHAR(255),
  remote_content TEXT,
  remote_updated_at VARCHAR(48),
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  resolution VARCHAR(24),
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  resolved_at TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_conflict_user ON t_sync_conflict(user_id, status);

-- v1.3.2 免费放量：领码问卷与幂等发码记录（email 仅存 SHA-256，兑换码仅存 AES-GCM 密文）
CREATE TABLE IF NOT EXISTS t_license_claim (
  id VARCHAR(36) PRIMARY KEY,
  email_hash VARCHAR(64) NOT NULL,
  nickname VARCHAR(32),
  scene VARCHAR(32),
  primary_client VARCHAR(32),
  batch_code VARCHAR(32) NOT NULL,
  plan_code VARCHAR(32) NOT NULL,
  key_id VARCHAR(36) NOT NULL,
  code_cipher VARCHAR(512) NOT NULL,
  expires_at TIMESTAMP NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS idx_claim_email_batch ON t_license_claim(email_hash, batch_code);

-- v1.3.2 脱敏遥测：仅枚举事件、耗时、错误码；不含笔记正文、附件或密钥；保留 90 天
CREATE TABLE IF NOT EXISTS t_telemetry_event (
  id VARCHAR(36) PRIMARY KEY,
  user_id VARCHAR(36),
  anonymous_id VARCHAR(64),
  event VARCHAR(32) NOT NULL,
  duration_ms INT NOT NULL DEFAULT 0,
  error_code VARCHAR(32),
  app_version VARCHAR(32),
  platform VARCHAR(32),
  plan_code VARCHAR(32),
  occurred_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_telemetry_created ON t_telemetry_event(created_at);
CREATE INDEX IF NOT EXISTS idx_telemetry_event ON t_telemetry_event(event, created_at);
