// 生成 VaultFlow PWA 图标（海天渐变 + 白色 V），纯 Node 无外部依赖。
// 用法：node scripts/generate-pwa-icons.mjs [输出目录]
import { deflateSync } from 'node:zlib';
import { writeFileSync, mkdirSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const OUT_DIR = resolve(process.argv[2] ?? 'apps/miniprogram/public/icons');

function crc32(buf) {
  let c = 0xffffffff;
  for (const b of buf) {
    c ^= b;
    for (let i = 0; i < 8; i++) c = (c >>> 1) ^ (0xedb88320 & -(c & 1));
  }
  return (c ^ 0xffffffff) >>> 0;
}

function chunk(type, data) {
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length);
  const body = Buffer.concat([Buffer.from(type, 'ascii'), data]);
  return Buffer.concat([len, body, (() => { const b = Buffer.alloc(4); b.writeUInt32BE(crc32(body)); return b; })()]);
}

function inRoundedRect(x, y, size, r) {
  const cx = Math.max(r, Math.min(size - r, x));
  const cy = Math.max(r, Math.min(size - r, y));
  const dx = x - cx, dy = y - cy;
  return dx * dx + dy * dy <= r * r;
}

function inPoly(x, y, pts) {
  let inside = false;
  for (let i = 0, j = pts.length - 1; i < pts.length; j = i++) {
    const [xi, yi] = pts[i], [xj, yj] = pts[j];
    if ((yi > y) !== (yj > y) && x < ((xj - xi) * (y - yi)) / (yj - yi) + xi) inside = !inside;
  }
  return inside;
}

function makePng(size, maskable = false) {
  const k = size / 1024;
  const radius = (maskable ? 260 : 220) * k;
  const vLeft = [[220, 250], [352, 250], [512, 690], [440, 760]].map(([x, y]) => [x * k, y * k]);
  const vRight = [[672, 250], [804, 250], [584, 760], [512, 690]].map(([x, y]) => [x * k, y * k]);
  const accent = [[740, 190], [820, 210], [800, 290], [720, 270]].map(([x, y]) => [x * k, y * k]);

  const pixels = Buffer.alloc(size * (size * 4 + 1));
  for (let y = 0; y < size; y++) {
    const row = y * (size * 4 + 1);
    pixels[row] = 0;
    for (let x = 0; x < size; x++) {
      const off = row + 1 + x * 4;
      if (!maskable && !inRoundedRect(x, y, size, radius)) {
        pixels[off] = 0; pixels[off + 1] = 0; pixels[off + 2] = 0; pixels[off + 3] = 0;
        continue;
      }
      const t = (x + y) / (2 * size);
      // 天空蓝 #5aa8d8 -> 海青 #2b90a3 -> 树叶绿 #4b9d72（与桌面端、官网图标一致）
      let r, g, b;
      if (t <= 0.6) {
        const k = t / 0.6;
        r = Math.round(90 + (43 - 90) * k);
        g = Math.round(168 + (144 - 168) * k);
        b = Math.round(216 + (163 - 216) * k);
      } else {
        const k = (t - 0.6) / 0.4;
        r = Math.round(43 + (75 - 43) * k);
        g = Math.round(144 + (157 - 144) * k);
        b = Math.round(163 + (114 - 163) * k);
      }
      if (inPoly(x, y, vLeft) || inPoly(x, y, vRight)) {
        r = 255; g = 255; b = 255;
      } else if (inPoly(x, y, accent)) {
        r = 236; g = 248; b = 255;
      }
      pixels[off] = r; pixels[off + 1] = g; pixels[off + 2] = b; pixels[off + 3] = 255;
    }
  }
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(size, 0);
  ihdr.writeUInt32BE(size, 4);
  ihdr[8] = 8; ihdr[9] = 6;
  return Buffer.concat([
    Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]),
    chunk('IHDR', ihdr),
    chunk('IDAT', deflateSync(pixels, { level: 9 })),
    chunk('IEND', Buffer.alloc(0)),
  ]);
}

mkdirSync(OUT_DIR, { recursive: true });
for (const [name, size, maskable] of [
  ['icon-192.png', 192, false],
  ['icon-512.png', 512, false],
  ['icon-512-maskable.png', 512, true],
  ['icon-1024.png', 1024, false],
  ['icon-1024-maskable.png', 1024, true],
  ['icon-120.png', 120, false],
  ['apple-touch-icon.png', 180, false],
  ['favicon.png', 64, false],
]) {
  const file = resolve(OUT_DIR, name);
  const png = makePng(size, maskable);
  writeFileSync(file, png);
  console.log(`generated ${file} (${png.length} bytes)`);
}
// 官网 favicon / 品牌图标同步为同一套 Sea & Sky 视觉
const clipperIcon = resolve(ROOT, 'apps/web-clipper/icon.png');
writeFileSync(clipperIcon, makePng(256, false));
console.log(`synced ${clipperIcon}`);
