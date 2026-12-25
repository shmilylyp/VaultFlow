#!/usr/bin/env bash
# VaultFlow 阿里云服务器一键部署：生成 .env、构建 H5、启动后端 + Caddy HTTPS
# 用法：在仓库根目录执行 bash deploy/setup.sh
set -euo pipefail

cd "$(dirname "$0")/.."

if ! command -v docker >/dev/null 2>&1; then
  echo "[1/4] 安装 Docker..."
  curl -fsSL https://get.docker.com | sh
  systemctl enable --now docker
fi

if [ ! -f .env ]; then
  echo "[2/4] 生成 .env（写入随机密钥，请按需要补全 SMTP 授权码）..."
  cp .env.example .env
  crypto_key="$(openssl rand -hex 32)"
  jwt_secret="$(openssl rand -hex 32)"
  sed -i "s|^VF_CRYPTO_KEY=.*|VF_CRYPTO_KEY=${crypto_key}|" .env
  sed -i "s|^VF_JWT_SECRET=.*|VF_JWT_SECRET=${jwt_secret}|" .env
  sed -i "s|^VF_DOMAIN=.*|VF_DOMAIN=vaultflow.shmilylyp.cn|" .env
else
  echo "[2/4] 复用已有 .env"
fi

# shellcheck disable=SC1091
set -a && . ./.env && set +a
DOMAIN="${VF_DOMAIN:-vaultflow.shmilylyp.cn}"

if [ ! -f apps/miniprogram/dist/build/h5/index.html ]; then
  echo "[3/4] 构建 H5 静态产物..."
  if ! command -v pnpm >/dev/null 2>&1; then
    corepack enable || npm i -g pnpm
  fi
  pnpm install --frozen-lockfile
  pnpm --filter @vaultflow/miniprogram build:h5
else
  echo "[3/4] 复用已有 H5 构建产物"
fi

echo "[4/4] 启动后端与 Caddy（域名：${DOMAIN}）..."
docker compose up -d --build

echo "等待后端就绪..."
for _ in $(seq 1 30); do
  if curl -fsS "http://127.0.0.1:${VF_PORT:-8090}/api/version" >/dev/null 2>&1; then
    break
  fi
  sleep 2
done

echo "部署完成：https://${DOMAIN}/"
echo "验证接口：https://${DOMAIN}/api/version"
