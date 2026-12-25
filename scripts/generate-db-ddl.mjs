/** 由 H2 基准 schema.sql 派生 PostgreSQL / MySQL DDL，避免三套表结构漂移。 */
import { readFileSync, writeFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const dir = join(root, 'apps/server/src/main/resources/db');
const base = readFileSync(join(dir, 'schema.sql'), 'utf8');

const postgres = `-- 由 scripts/generate-db-ddl.mjs 从 schema.sql 派生 · PostgreSQL 15+
-- 用法：APP_DB_URL=jdbc:postgresql://host:5432/vaultflow APP_DB_DRIVER=org.postgresql.Driver
--      APP_DB_USERNAME=... APP_DB_PASSWORD=... APP_SQL_INIT_MODE=once
${base.replaceAll('CLOB', 'TEXT')}`;

const mysql = `-- 由 scripts/generate-db-ddl.mjs 从 schema.sql 派生 · MySQL 8.0+
-- 用法：APP_DB_URL=jdbc:mysql://host:3306/vaultflow?useUnicode=true&characterEncoding=utf8
--      APP_DB_DRIVER=com.mysql.cj.jdbc.Driver APP_DB_USERNAME=... APP_DB_PASSWORD=...
--      首次启动 APP_SQL_INIT_MODE=always，建表完成后改为 never（MySQL 不支持 CREATE INDEX IF NOT EXISTS）
${base
  .replaceAll('CLOB', 'LONGTEXT')
  .replaceAll('BOOLEAN NOT NULL DEFAULT FALSE', 'TINYINT(1) NOT NULL DEFAULT 0')
  .replaceAll('CREATE INDEX IF NOT EXISTS ', 'CREATE INDEX ')}`;

writeFileSync(join(dir, 'postgresql-schema.sql'), postgres, 'utf8');
writeFileSync(join(dir, 'mysql-schema.sql'), mysql, 'utf8');
console.log('generated postgresql-schema.sql & mysql-schema.sql');
