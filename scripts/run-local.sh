#!/usr/bin/env bash
# 本地启动后端：自动加载项目根目录 .env.local（已 gitignore），不影响生产环境变量注入
set -e
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
if [ -f "$ROOT/.env.local" ]; then
  set -a
  # shellcheck disable=SC1091
  . "$ROOT/.env.local"
  set +a
fi
JAR="$ROOT/apps/server/target/vaultflow-server-1.0.0.jar"
if [ ! -f "$JAR" ]; then
  echo "未找到 $JAR，请先执行：cd apps/server && mvn -B package -DskipTests" >&2
  exit 1
fi
exec "${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$JAR" "$@"
