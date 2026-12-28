// 生成 VaultFlow 桌面端 1024x1024 图标源图（Sea & Sky 海天渐变 + 白色 V），供 `pnpm tauri icon` 派生 ico / icns / png。
import { deflateSync } from 'node:zlib';
import { writeFileSync, mkdirSync } from 'node:fs';
import { dirname, resolve } from 'node:path';

const SIZE = 1024;
const OUT = resolve(process.argv[2] ?? 'apps/desktop/src-tauri/icon-source.png');
const pixels = Buffer.alloc(SIZE * (SIZE * 4 + 1));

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
  const crc = Buffer.alloc(4);
  crc.writeUInt32BE(crc32(body));
  return Buffer.concat([len, body, crc]);
}

function inRoundedRect(x, y, r) {
  const cx = Math.max(r, Math.min(SIZE - r, x));
  const cy = Math.max(r, Math.min(SIZE - r, y));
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

// 白色 V 形（两段斜笔）
const vLeft = [[220, 250], [352, 250], [512, 690], [440, 760]];
const vRight = [[672, 250], [804, 250], [584, 760], [512, 690]];
// 墨流点缀（右上青色小方块旋转近似）
const accent = [[740, 190], [820, 210], [800, 290], [720, 270]];

for (let y = 0; y < SIZE; y++) {
  const row = y * (SIZE * 4 + 1);
  pixels[row] = 0; // PNG filter type 0
  for (let x = 0; x < SIZE; x++) {
    const off = row + 1 + x * 4;
    if (!inRoundedRect(x, y, 220)) {
      pixels[off] = 0; pixels[off + 1] = 0; pixels[off + 2] = 0; pixels[off + 3] = 0;
      continue;
    }
    const t = (x + y) / (2 * SIZE);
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
ihdr.writeUInt32BE(SIZE, 0);
ihdr.writeUInt32BE(SIZE, 4);
ihdr[8] = 8; ihdr[9] = 6; // 8-bit RGBA
const png = Buffer.concat([
  Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]),
  chunk('IHDR', ihdr),
  chunk('IDAT', deflateSync(pixels, { level: 9 })),
  chunk('IEND', Buffer.alloc(0)),
]);
mkdirSync(dirname(OUT), { recursive: true });
writeFileSync(OUT, png);
console.log(`generated ${OUT} (${png.length} bytes)`);
