# App icon

The launcher uses a single flat, full-bleed artwork on Tesla red (`#E82127`).
The old green asset under `docs/assets/` and the earlier blue `T` mark are both
retired. Red is used for the desktop identity; the in-app UI and head-unit
web page use the matching `#E82227` accent.

Its authoring source is the vector `engine/src/main/ic_launcher-master.svg`,
rendered by `scripts/generate-app-icon-master.mjs` to
`engine/src/main/ic_launcher-master.png` (1024px, square); every export is
rasterized from that PNG.

The artwork reads as one flow: a phone on the left plays a CarPlay session
(the white play triangle), a single thick stream carries it to a landscape
browser window on the right, and the short line inside that window stands for
the page rendered in the car browser. The phone stands in for the iPhone
source and the Android relay app; the landscape window is the head-unit
browser. It is deliberately free of trademarked marks: no Apple logo, no
CarPlay badge, no Tesla `T`.

Only four white shapes survive at launcher size: one stream, two rounded
endpoint frames, and the play triangle plus one dash knocked back in white.
Earlier drafts used more literal cars, wireless arcs and dashboard glyphs;
they turned to mush below 157px. Judge the result at 120–157px, not at 1024px.

Sizing rule: the master artwork spans ~66% of the 1024px canvas and the export
script normalizes it to a 60% visible band. A launcher masks the 108dp
adaptive layer down to its centre 72dp — a **1.5x zoom** — so the trimmed
glyph is placed at 40% of the foreground canvas (0.4 x 1.5 = 0.6). The legacy
WebP has no mask, so it is padded to 60% directly. The export script prints
the measured share for both paths.

The adaptive layers are:

- `background`: `@color/ic_launcher_background` — Tesla red (`#E82127`).
- `foreground`: `@drawable/ic_launcher_glyph` — the white artwork on
  transparency, trimmed and placed at 40% of the foreground canvas.
- `monochrome`: the same glyph, so Android's themed icons render a clean
  silhouette.

Density-specific legacy square and round WebP bitmaps are padded to the same
60% band; the 512px Play Store image and the in-app CarPlay home icon
(`host/src/main/res/raw/ic_car_home.png`) are shown without a launcher mask
and may sit closer to the edges. Store artwork is square; rounding is applied
by the store or launcher.

Verify the band instead of trusting the math: crop the icon out of a home
screen screenshot, take the red bounding box as the tile, and divide the
white bounding box by it.

Regenerate the master raster and the bitmap exports:

```sh
npm install --no-save --package-lock=false sharp
node scripts/generate-app-icon-master.mjs   # SVG -> ic_launcher-master.png
node scripts/generate-app-icons.mjs         # PNG -> adaptive layers + WebP/PNG exports
```

Adaptive icon sizing guidance: https://developer.android.com/develop/ui/compose/system/icon_design_adaptive
