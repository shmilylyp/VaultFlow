#!/usr/bin/env bash
# VaultFlow Linux 服务器（腾讯云 CVM / 阿里云 ECS 等）一键部署：
# 生成 .env、构建 H5（/app/ 子路径）、启动后端 + Caddy 自动 HTTPS（官网 / 手机端 / API 同域）
# 用法：在仓库根目录执行 bash deploy/setup.sh [你的域名]
set -euo pipefail

cd "$(dirname "$0")/.."
DOMAIN_ARG="${1:-}"

if ! command -v docker >/dev/null 2>&1; then
  echo "[1/4] 安装 Docker..."
  curl -fsSL https://get.docker.com | sh
  systemctl enable --now docker
fi

if [ ! -f .env ]; then
  echo "[2/4] 生成 .env（写入随机密钥，请按需要补全 SMTP 授权码）..."
  cp .env.example .env
  openssl rand -hex 32 > /tmp/vf-crypto-key.$$
  openssl rand -hex 32 > /tmp/vf-jwt-secret.$$
  sed -i "s|^VF_CRYPTO_KEY=.*|VF_CRYPTO_KEY=$(cat /tmp/vf-crypto-key.$$)|" .env
  sed -i "s|^VF_JWT_SECRET=.*|VF_JWT_SECRET=$(cat /tmp/vf-jwt-secret.$$)|" .env
  rm -f /tmp/vf-crypto-key.$$ /tmp/vf-jwt-secret.$$
else
  echo "[2/4] 复用已有 .env"
fi

if [ -n "$DOMAIN_ARG" ]; then
  sed -i "s|^VF_DOMAIN=.*|VF_DOMAIN=${DOMAIN_ARG}|" .env
fi

# shellcheck disable=SC1091
set -a && . ./.env && set +a
DOMAIN="${VF_DOMAIN:-vaultflow.shmilylyp.cn}"

echo "[3/4] 准备手机端 H5 与官网静态产物..."
if [ ! -f apps/miniprogram/dist/build/h5/index.html ] || ! grep -q '/app/assets/' apps/miniprogram/dist/build/h5/index.html; then
  echo "未找到 /app/ 前缀的 H5 产物，安装 Node 20 + pnpm 并在服务器上构建..."
  if ! command -v node >/dev/null 2>&1; then
    curl -fsSL https://deb.nodesource.com/setup_20.x | bash -
    apt-get install -y nodejs
  fi
  if ! command -v pnpm >/dev/null 2>&1; then
    corepack enable || npm i -g pnpm
  fi
  pnpm install --frozen-lockfile
  bash scripts/build-mobile-web.sh standalone
else
  echo "复用已上传的 /app/ H5 构建产物"
fi
python3 scripts/verify-mobile-web.py apps/miniprogram/dist/build/h5 /app/
if [ ! -f site/index.html ]; then
  echo "缺少 site/index.html：请先在本地执行 node scripts/build-site.mjs 并确保 site/ 一并上传"
  exit 1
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

echo "部署完成："
echo "  官网：https://${DOMAIN}/"
echo "  手机端：https://${DOMAIN}/app/"
echo "  接口：https://${DOMAIN}/api/version"
