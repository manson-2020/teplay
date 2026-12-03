// Vector source of the launcher artwork: rasterized to
// engine/src/main/ic_launcher-master.png, which generate-app-icons.mjs exports.
//
// Tesla-red field, white glyph: a phone playing CarPlay on the left, a car
// head-unit browser window on the right, and one thick stream connecting them.
// The phone is the iPhone/Android relay and the landscape window is the
// browser on the head unit; the play triangle and the single line inside the
// window make the direction readable without any text or trademarked marks.
//
// The artwork spans ~66% of this canvas. The export script normalizes it to
// the 60% visible band: adaptive foreground gets 40% of its 108dp layer
// (the launcher crops to the centre 72dp, a 1.5x zoom), flat bitmaps are
// padded to 60% directly. Judge the result at 120-157px, not at 1024px.
import { writeFile } from 'node:fs/promises';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const sharp = require('sharp');
const resource = new URL('../engine/src/main/', import.meta.url);

const RED = '#E82127';
const W = '#FFFFFF';

// One stream behind both endpoints, then two filled endpoints with red
// cut-outs. Keeping to four shapes is what makes this survive a 48px tile.
const stream = 'M316 638 C 430 740, 580 740, 688 596';
const phone = { x: 190, y: 286, w: 252, h: 352, r: 48 };
const phoneScreen = { x: 222, y: 326, w: 188, h: 272, r: 18 };
const play = { tip: 362, mid: 462, left: 272, top: 410, bottom: 514 };
const browser = { x: 510, y: 340, w: 356, h: 256, r: 44 };
const browserScreen = { x: 544, y: 374, w: 288, h: 188, r: 16 };
const dash = { x: 614, y: 450, w: 170, h: 28, r: 14 };

const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="1024" height="1024" viewBox="0 0 1024 1024">
  <rect width="1024" height="1024" fill="${RED}"/>

  <path d="${stream}" fill="none" stroke="${W}" stroke-width="42" stroke-linecap="round"/>

  <g fill="${W}">
    <rect x="${phone.x}" y="${phone.y}" width="${phone.w}" height="${phone.h}" rx="${phone.r}"/>
    <rect x="${browser.x}" y="${browser.y}" width="${browser.w}" height="${browser.h}" rx="${browser.r}"/>
  </g>

  <g fill="${RED}">
    <rect x="${phoneScreen.x}" y="${phoneScreen.y}" width="${phoneScreen.w}" height="${phoneScreen.h}" rx="${phoneScreen.r}"/>
    <rect x="${browserScreen.x}" y="${browserScreen.y}" width="${browserScreen.w}" height="${browserScreen.h}" rx="${browserScreen.r}"/>
  </g>

  <g fill="${W}">
    <path d="M${play.left} ${play.top} L${play.left} ${play.bottom} L${play.tip} ${play.mid} Z"/>
    <rect x="${dash.x}" y="${dash.y}" width="${dash.w}" height="${dash.h}" rx="${dash.r}"/>
  </g>
</svg>`;

const png = await sharp(Buffer.from(svg)).resize(1024, 1024).flatten({ background: RED }).png().toBuffer();
await writeFile(new URL('ic_launcher-master.svg', resource), svg);
await writeFile(new URL('ic_launcher-master.png', resource), png);
console.log('Rasterized the vector launcher artwork to ic_launcher-master.png.');
