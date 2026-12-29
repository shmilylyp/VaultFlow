#!/usr/bin/env bash
set -euo pipefail
VAULTFLOW_SITE_TARGET=standalone node scripts/build-site.mjs
bash scripts/build-mobile-web.sh standalone
python3 scripts/mobile-entry-e2e.py site apps/miniprogram/dist/build/h5 / /app/ "${CHROMIUM_EXECUTABLE:-}"
root=$(pwd)
version=$(node -p 'require("./package.json").version')
mkdir -p site/downloads dist
(cd apps/web-clipper && zip -qr "$root/site/downloads/VaultFlow_${version}_web-clipper.zip" . -x README.md)
# 仅打包静态文件，不包含服务端数据库、配置和凭据。
tar --exclude=site/mobile -czf dist/vaultflow-standalone-web.tar.gz site apps/miniprogram/dist/build/h5
