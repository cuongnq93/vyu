# Design sources

## The icon

Vyu's mark is **two windows**: a window behind, the window you are viewing in
front of it, and that Mac's pointer in it, on a coral gradient (#FF8A5C down to
#D92E62). It is the same mark on the Mac, on iPhone and iPad, on Android and in
the menu bar, so one shape has to hold from 1024 px down to 16.

Nothing in it is drawn by hand. `Scripts/make-icon-art.py` holds the geometry
once and writes every file from it:

```
Scripts/make-icon-art.py            write every file
Scripts/make-icon-art.py --check    write nothing; exit 1 if any file would change
```

Move a window in that script and it moves in the Mac icon, the small sizes, the
menu bar states, the Android drawables and the iOS icon together. It renders
PNGs with Quick Look, which is on every Mac, and recovers their alpha by
rendering each one on white and on black (Quick Look flattens a thumbnail onto
white). `--check` also holds `Sources/VyuMenuBar/StatusGlyph.swift` to the same
numbers, since that file draws the menu bar mark rather than loading a PNG.

What it writes:

- `AppIcon.svg` — the mark on the 1024 grid, full square (iOS and the README
  apply the squircle). Four groups map to Icon Composer layers: background,
  back, front, pointer. `iOSClient/Assets.xcassets/AppIcon.appiconset/AppIcon.png`
  is its 1024 render, RGB: an app icon may carry no alpha channel.
- `icons/mac/mac_icon.svg` — the master for `Packaging/AppIcon.icon`, the Icon
  Composer document: full square, three layers in two groups, which macOS 26 and
  later mask and light themselves. `icons/mac/mac_icon_legacy.svg` is the
  pre-masked squircle with its own shadow for macOS 14–15, and
  `icons/mac/mac_icon_small.svg` the simplified mark for 16 and 32 px: the
  windows larger and less offset, the pointer fatter, so it still reads.
  `Scripts/make-icon.sh` compiles the document with `actool` into `Assets.car`
  (macOS 26+) and builds `AppIcon.icns` for macOS 14–15 from those PNGs with
  `iconutil`; `make-app.sh` calls it.
- `icons/mac/menubar/` — the four states as template images, 21 × 18 pt: the
  window behind outlined, the one in front solid, and the state cut out of it —
  nothing (idle), a dot (a device is connected), a picture (a window is going
  out), or a badge at the lower right with the window notched to clear it
  (Vyu needs attention). `StatusGlyph.swift` draws the same shapes, and
  `VyuMenuBar -VyuRenderPreviews <dir>` writes `glyphs.png` with every state on
  a light and a dark bar. The icon's pointer is no mark at this size: at 18 pt
  it is six pixels across and reads as noise.
- `icons/android/` and `AndroidClient/app/src/main/res/drawable/` — the adaptive
  icon (background, foreground, monochrome), the notification icon and the Play
  listing's 512 px render. Every corner of the foreground is inside the 66 dp
  safe circle of the 108 dp grid; `android_icon_masks.png` shows it under the
  three masks a launcher may use.

## The rest

- `DMGBackground.svg` — the window of Vyu.dmg, the Mac download: 660 x 400
  points of white, an arrow from where Vyu.app sits (170, 180) to
  Applications (490, 180) in the icon's coral, and "To install Vyu, drag
  it to Applications." under them. `Scripts/make-dmg.sh` renders it with Quick
  Look at 1x and 2x into one TIFF and puts the icons on it with a `.DS_Store`;
  moving either icon means changing the SVG's arrow and the script's `--item`
  lines together (`Tests/checks/dmg-layout` holds the same numbers). Keep
  every edge white: the window is sized for macOS 27's title bar, so under
  macOS 14's and 15's shorter one it shows 4 points below the picture.
- `screenshots/` — the pictures the README shows, Vyu for Mac in light and dark.
  `Scripts/make-readme-shots.sh` renders them from the app itself, offscreen,
  with made-up Macs and devices; rerun it whenever the windows change. Open
  source app lists link these files, so keep their names.
