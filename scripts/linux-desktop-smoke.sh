#!/usr/bin/env bash
set -euo pipefail
binary=$1
screenshot=$2
profile=$(mktemp -d)
export XDG_CONFIG_HOME="$profile/config" XDG_DATA_HOME="$profile/data" XDG_CACHE_HOME="$profile/cache"
"$binary" > "$profile/app.log" 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true; wait "$pid" 2>/dev/null || true; cat "$profile/app.log"; rm -rf "$profile"' EXIT
window=''
for _ in $(seq 1 30); do
  kill -0 "$pid"
  window=$(xdotool search --onlyvisible --name 'VaultFlow' 2>/dev/null | head -n 1 || true)
  if [ -n "$window" ]; then
    import -window "$window" "$screenshot"
    ocr=$(tesseract "$screenshot" stdout -l eng 2>/dev/null || true)
    ocr_cn=$(tesseract "$screenshot" stdout -l chi_sim 2>/dev/null || true)
    if printf '%s %s' "$ocr" "$ocr_cn" | grep -iEq 'VaultFlow|FIRST RUN|NEW NOTE|NOTES|VAULT|墨流|笔记|未命名'; then
      echo "已验证 Linux 冷启动工作台页面：$binary"
      exit 0
    fi
  fi
  sleep 2
done
echo '启动窗口或首启页面未通过验证' >&2
exit 1
