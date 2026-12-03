// Raster exports are derived from the single master launcher artwork.
// Requires sharp (export-time only; not an Android build dependency).
import { readFile, mkdir } from 'node:fs/promises';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const sharp = require('sharp');
const root = new URL('../', import.meta.url);
const resource = new URL('engine/src/main/', root);

const RED = '#E82127';

// Pad the artwork so its content occupies `scale` of the exported tile.
const flatten = async (source, size, scale) => {
  const inner = Math.min(Math.round(size * scale), size);
  const pad = Math.round((size - inner) / 2);
  const artwork = await sharp(source)
    .resize(inner, inner, { fit: 'contain', background: RED })
    .png().toBuffer();
  return sharp(artwork)
    .extend({ top: pad, bottom: size - inner - pad, left: pad, right: size - inner - pad, background: RED })
    .png().toBuffer();
};

// Share of a tile's width taken up by the white artwork, for eyeballing the
// 60% band both export paths are supposed to land in.
const contentShare = async (source) => {
  const { data, info } = await sharp(source).removeAlpha().raw().toBuffer({ resolveWithObject: true });
  let minX = info.width, maxX = -1;
  for (let i = 0; i < info.width * info.height; i++) {
    if (data[i * info.channels] > 200 && data[i * info.channels + 1] > 200 && data[i * info.channels + 2] > 200) {
      const x = i % info.width;
      if (x < minX) minX = x;
      if (x > maxX) maxX = x;
    }
  }
  return (maxX - minX + 1) / info.width;
};

// A launcher masks the 108dp adaptive layer down to its centre 72dp (a 1.5x
// zoom). The trimmed artwork therefore gets 40% of the foreground canvas, so
// it ends up at ~60% of the visible tile — the band the other icons use.
const GLYPH_SCALE = 0.4;

// The vector master may carry an alpha channel; the glyph extraction below
// reads raw RGB triples, so flatten it onto the brand red first.
const master = await sharp(await readFile(new URL('ic_launcher-master.png', resource)))
  .flatten({ background: RED }).png().toBuffer();
const { width, height } = await sharp(master).metadata();
if (width !== height) throw new Error(`Master icon must be square, got ${width}x${height}`);

// White glyphs on transparency: the adaptive foreground and monochrome layer.
// Shape and weight live in the vector master (scripts/generate-app-icon-master.mjs).
const pixels = await sharp(master).raw().toBuffer({ resolveWithObject: true });
const { data, info } = pixels;
const flat = Buffer.alloc(info.width * info.height * 4);
for (let i = 0; i < info.width * info.height; i++) {
  const r = data[i * 3], g = data[i * 3 + 1], b = data[i * 3 + 2];
  const distance = Math.abs(r - 232) + Math.abs(g - 33) + Math.abs(b - 39);
  const on = distance > 45 ? 255 : 0;
  flat[i * 4] = 255; flat[i * 4 + 1] = 255; flat[i * 4 + 2] = 255; flat[i * 4 + 3] = on;
}
const glyph = await sharp(flat, { raw: { width: info.width, height: info.height, channels: 4 } })
  .png().toBuffer();
// keepUnpremultiplied: transparent pixels must stay white, or trim() reads the
// premultiplied black corners as the background and crops the artwork away.
const glyphRaw = await sharp(glyph).raw({ keepUnpremultiplied: true }).toBuffer({ resolveWithObject: true });
let minX = info.width, maxX = -1;
for (let i = 0; i < info.width * info.height; i++) {
  if (glyphRaw.data[i * 4 + 3] > 16) {
    const x = i % info.width;
    if (x < minX) minX = x;
    if (x > maxX) maxX = x;
  }
}
// Content width inside the full-bleed master tile.
const CONTENT_RATIO = (maxX - minX + 1) / info.width;
// Flat exports have no mask zoom, so their content share is the visible tile
// share: 60%, the same band the adaptive layer lands in after its 1.5x crop.
const TILE_SCALE = 0.6 / CONTENT_RATIO;

await mkdir(new URL('res/drawable-nodpi/', resource), { recursive: true });
const trimmed = await sharp(glyph).trim({ threshold: 8 }).png().toBuffer();
const trimmedInfo = await sharp(trimmed).metadata();
const glyphCanvas = Math.round(info.width * GLYPH_SCALE);
const glyphHeight = Math.round(glyphCanvas * trimmedInfo.height / trimmedInfo.width);
const padX = Math.round((info.width - glyphCanvas) / 2);
const padY = Math.round((info.height - glyphHeight) / 2);
const TRANSPARENT = { r: 0, g: 0, b: 0, alpha: 0 };
const glyphOut = new URL('res/drawable-nodpi/ic_launcher_glyph.png', resource).pathname;
await sharp(trimmed)
  .resize(glyphCanvas, glyphHeight)
  .extend({
    top: padY,
    bottom: info.height - glyphHeight - padY,
    left: padX,
    right: info.width - glyphCanvas - padX,
    background: TRANSPARENT,
  })
  .png().toFile(glyphOut);

// Legacy density bitmaps: square launcher icon and round variant.
for (const [density, size] of Object.entries({ mdpi: 48, hdpi: 72, xhdpi: 96, xxhdpi: 144, xxxhdpi: 192 })) {
  const directory = new URL(`res/mipmap-${density}/`, resource);
  await mkdir(directory, { recursive: true });
  const tile = await flatten(master, size, TILE_SCALE);
  await sharp(tile).webp({ lossless: true }).toFile(new URL('ic_launcher.webp', directory).pathname);
  const circle = Buffer.from(
    `<svg xmlns="http://www.w3.org/2000/svg" width="${size}" height="${size}"><circle cx="${size / 2}" cy="${size / 2}" r="${size / 2}" fill="#fff"/></svg>`,
  );
  await sharp(tile).composite([{ input: circle, blend: 'dest-in' }])
    .webp({ lossless: true }).toFile(new URL('ic_launcher_round.webp', directory).pathname);
}

// Play Store artwork is shown without a launcher mask, so it may sit larger;
// the in-app CarPlay tile is read at a much bigger size than a launcher icon.
await sharp(await flatten(master, 512, 0.75)).png().toFile(new URL('ic_launcher-playstore.png', resource).pathname);
await sharp(await flatten(master, 192, 0.78)).png().toFile(new URL('host/src/main/res/raw/ic_car_home.png', root).pathname);
console.log('Generated the glyph foreground, legacy WebP bitmaps, CarPlay icon, and Play Store icon from the master artwork.');

// Both export paths must land on the same visible band; a foreground that
// fills its own canvas renders at ~90% of the tile and blobs the artwork.
const tile = 157, crop = Math.round(tile / 1.5), off = Math.round((tile - crop) / 2);
const masked = await sharp(glyphOut).resize(tile, tile).flatten({ background: RED }).png().toBuffer();
const adaptiveShare = await contentShare(
  await sharp(masked).extract({ left: off, top: off, width: crop, height: crop }).resize(tile, tile).png().toBuffer(),
);
const legacyShare = await contentShare(await readFile(new URL('res/mipmap-xxxhdpi/ic_launcher.webp', resource)));
console.log(`tile content share: adaptive ${adaptiveShare.toFixed(3)}, legacy ${legacyShare.toFixed(3)}`);
