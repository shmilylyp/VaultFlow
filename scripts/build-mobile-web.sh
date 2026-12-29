#!/usr/bin/env bash
set -euo pipefail
case "${1:?指定 standalone 或 pages}" in
  standalone) base=/app/; require_api=false ;;
  pages) base=/VaultFlow/mobile/; require_api=true ;;
  *) echo "未知移动端构建目标：$1" >&2; exit 2 ;;
esac
CI=1 VAULTFLOW_H5_BASE="$base" VITE_REQUIRE_API_BASE="$require_api" pnpm --filter @vaultflow/miniprogram build:h5
python3 scripts/verify-mobile-web.py apps/miniprogram/dist/build/h5 "$base"
