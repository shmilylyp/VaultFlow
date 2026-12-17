-- 第 1 周：最小建表集合（H2 MySQL 兼容模式；生产替换为 MySQL/PostgreSQL DDL）

CREATE TABLE IF NOT EXISTS t_user (
  id VARCHAR(36) PRIMARY KEY,
  username VARCHAR(64) NOT NULL UNIQUE,
  password_hash VARCHAR(255) NOT NULL,
  email VARCHAR(128),
  plan VARCHAR(16) NOT NULL DEFAULT 'FREE',
  quota_used BIGINT NOT NULL DEFAULT 0,
  quota_total BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS t_note (
  id VARCHAR(36) PRIMARY KEY,
  user_id VARCHAR(36) NOT NULL,
  title VARCHAR(255) NOT NULL,
  content_md CLOB,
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

CREATE TABLE IF NOT EXISTS t_sync_config (
  id VARCHAR(36) PRIMARY KEY,
  user_id VARCHAR(36) NOT NULL,
  provider_type VARCHAR(16) NOT NULL,
  encrypted_config_json CLOB,
  last_sync_cursor VARCHAR(255),
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS t_ai_provider_config (
  id VARCHAR(36) PRIMARY KEY,
  user_id VARCHAR(36) NOT NULL,
  capability VARCHAR(16) NOT NULL,
  base_url VARCHAR(512),
  encrypted_api_key CLOB,
  model_name VARCHAR(128),
  is_default BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE IF NOT EXISTS t_share_page (
  share_id VARCHAR(36) PRIMARY KEY,
  note_id VARCHAR(36) NOT NULL,
  access_type VARCHAR(16) NOT NULL DEFAULT 'PUBLIC',
  password_hash VARCHAR(255),
  expire_at TIMESTAMP
);

CREATE TABLE IF NOT EXISTS t_comment (
  id VARCHAR(36) PRIMARY KEY,
  share_id VARCHAR(36) NOT NULL,
  parent_id VARCHAR(36),
  user_id VARCHAR(36),
  content CLOB,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
