#!/usr/bin/env bash
# 腾讯云轻量服务器共存部署（参考 formbuilder 模式）
# 前提：/opt/vaultflow 已上传完整项目（含 site/ 与 /app/ 前缀 H5 产物），现有 Caddy 容器名为 caddy
# 用法：bash /opt/vaultflow/deploy/setup-lighthouse.sh [域名]
set -euo pipefail

cd /opt/vaultflow
DOMAIN="${1:-vaultflow.shmilylyp.cn}"

echo "[1/4] 准备 .env..."
if [ ! -f .env ]; then
  cp .env.example .env
  sed -i "s|^VF_CRYPTO_KEY=.*|VF_CRYPTO_KEY=$(openssl rand -hex 32)|" .env
  sed -i "s|^VF_JWT_SECRET=.*|VF_JWT_SECRET=$(openssl rand -hex 32)|" .env
  sed -i "s|^VF_PORT=.*|VF_PORT=18092|" .env
fi
sed -i "s|^VF_DOMAIN=.*|VF_DOMAIN=${DOMAIN}|" .env
if [ -f .env.smtp ]; then
  grep -E '^(APP_MAIL_|APP_ADMIN_EMAILS)' .env.smtp >> .env || true
fi

for f in site/index.html apps/miniprogram/dist/build/h5/index.html; do
  if [ ! -f "$f" ]; then
    echo "缺少 $f：请先在本地构建后上传"
    exit 1
  fi
done
grep -q '/app/assets/' apps/miniprogram/dist/build/h5/index.html || {
  echo "H5 产物不是 /app/ 前缀，请本地执行 VAULTFLOW_H5_BASE=/app/ pnpm --filter @vaultflow/miniprogram build:h5"
  exit 1
}

python3 scripts/verify-mobile-web.py apps/miniprogram/dist/build/h5 /app/
echo "[2/4] 启动 VaultFlow 后端与静态站点（仅绑 127.0.0.1）..."
docker compose -f docker-compose.shared.yml up -d

for _ in $(seq 1 40); do
  if curl -fsS http://127.0.0.1:18092/api/version >/dev/null 2>&1; then
    break
  fi
  sleep 2
done

echo "[3/4] 追加现有 Caddy 站点块（不重建 caddy 容器）..."
BLOCK_START="# >>> vaultflow >>>"
BLOCK_END="# <<< vaultflow <<<"
CADDYFILE="/opt/caddy/Caddyfile"
cp -f "$CADDYFILE" "${CADDYFILE}.bak-vaultflow" || true
if grep -q "$BLOCK_START" "$CADDYFILE"; then
  python3 - "$CADDYFILE" "$BLOCK_START" "$BLOCK_END" "$DOMAIN" <<'PY'
import sys
p, s, e, domain = sys.argv[1:5]
text = open(p, encoding='utf-8').read()
a, b = text.index(s), text.index(e) + len(e)
new = f"{s}\n{domain} {{\n\tencode zstd gzip\n\n\t@backend path /api/* /mcp /s/* /legal/*\n\thandle @backend {{\n\t\treverse_proxy 127.0.0.1:8090\n\t}}\n\n\thandle {{\n\t\treverse_proxy 127.0.0.1:8091\n\t}}\n\n\theader {{\n\t\t-Server\n\t}}\n}}\n{e}"
open(p, 'w', encoding='utf-8').write(text[:a] + new + text[b:])
PY
else
  cat >> "$CADDYFILE" <<EOF

$BLOCK_START
$DOMAIN {
	encode zstd gzip

	@backend path /api/* /mcp /s/* /legal/*
	handle @backend {
		reverse_proxy 127.0.0.1:18092
	}

	handle {
		reverse_proxy 127.0.0.1:18093
	}

	header {
		-Server
	}
}
$BLOCK_END
EOF
fi

docker exec caddy caddy validate --config /etc/caddy/Caddyfile
docker exec caddy caddy reload --config /etc/caddy/Caddyfile

echo "[4/4] 验收..."
echo "后端：$(curl -fsS http://127.0.0.1:18092/api/version)"
echo "官网：$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:18093/)"
echo "手机端：$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:18093/app/)"
echo "完成：https://${DOMAIN}/ （Caddy 自动申请 HTTPS 证书，首次可能需几十秒）"
