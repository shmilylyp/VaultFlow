#!/usr/bin/env bash
set -euo pipefail
root=$(pwd)
version=$(node -p 'require("./package.json").version')
bash scripts/build-mobile-web.sh pages
test -s apps/miniprogram/dist/build/h5/index.html
test -s apps/miniprogram/dist/build/h5/manifest.webmanifest
test -s apps/miniprogram/dist/build/h5/sw.js
rm -rf site/mobile
mkdir -p site/mobile site/downloads
rm -f "site/downloads/VaultFlow_${version}_web-clipper.zip"
cp -a apps/miniprogram/dist/build/h5/. site/mobile/
(cd apps/web-clipper && zip -qr "$root/site/downloads/VaultFlow_${version}_web-clipper.zip" . -x README.md)
