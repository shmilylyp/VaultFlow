#!/usr/bin/env bash
set -euo pipefail
ARCH=$1
DEB_ARCH=$2
version=$(node -p 'require("./apps/desktop/src-tauri/tauri.conf.json").version')
mkdir -p candidate
mapfile -t debs < <(find apps/desktop/src-tauri/target/release/bundle/deb -maxdepth 1 -type f -name "VaultFlow_${version}_*.deb")
mapfile -t images < <(find apps/desktop/src-tauri/target/release/bundle/appimage -maxdepth 1 -type f -name "VaultFlow_${version}_*.AppImage")
printf 'DEB: %s\n' "${debs[@]}"
printf 'AppImage: %s\n' "${images[@]}"
test "${#debs[@]}" -eq 1
test "${#images[@]}" -eq 1
actual_arch=$(dpkg-deb -f "${debs[0]}" Architecture)
echo "DEB architecture: $actual_arch, expected $DEB_ARCH"
test "$actual_arch" = "$DEB_ARCH"
cp "${debs[0]}" "candidate/VaultFlow_${version}_${DEB_ARCH}.deb"
cp "${debs[0]}.sig" "candidate/VaultFlow_${version}_${DEB_ARCH}.deb.sig"
cp "${images[0]}" "candidate/VaultFlow_${version}_${ARCH}.AppImage"
cp "${images[0]}.sig" "candidate/VaultFlow_${version}_${ARCH}.AppImage.sig"
test -s "candidate/VaultFlow_${version}_${ARCH}.AppImage.sig"
sudo apt-get install -y "$(realpath "candidate/VaultFlow_${version}_${DEB_ARCH}.deb")"
package=$(dpkg-deb -f "${debs[0]}" Package)
binary=$(dpkg -L "$package" | grep -E '^/usr/bin/[^/]+$' | head -1)
test -x "$binary"
dbus-run-session -- xvfb-run -a --server-args='-screen 0 1280x900x24' bash scripts/linux-desktop-smoke.sh "$binary" candidate/deb-startup.png
chmod +x "candidate/VaultFlow_${version}_${ARCH}.AppImage"
# CI 无 FUSE 环境下 AppImage 运行时无法直接启动（静默退出），改为解包结构校验；
# GUI 冷启动冒烟已由同 payload 的 deb 完整覆盖。
appimage_path=$(realpath "candidate/VaultFlow_${version}_${ARCH}.AppImage")
extract_dir=$(mktemp -d)
(
  cd "$extract_dir"
  "$appimage_path" --appimage-extract >/dev/null
)
test -x "$extract_dir/squashfs-root/AppRun"
test -n "$(find "$extract_dir/squashfs-root/usr/bin" -maxdepth 1 -type f -executable)"
echo "AppImage 结构校验通过：$appimage_path"
rm -rf "$extract_dir"
