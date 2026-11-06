# Design sources

- `AppIcon.svg` — the app icon on the 1024 grid, full square (iOS applies the
  squircle). Four groups map to Icon Composer layers: background, iMac, iPad,
  window. Render the asset with:

  ```
  qlmanage -t -s 1024 -o . design/AppIcon.svg   # then flatten alpha before adding to the catalog
  ```

  The three-direction exploration and the final board live on the design
  canvas linked from `docs/BRIEF.md`.

- Sill.app's icon is direction A ("the sill") in `design/icons/mac/` (the master
  `mac_icon.svg` with its groups `background`, `sill`, `pane`; `mac_icon_legacy.svg`
  for macOS 14–15; `mac_icon_small.svg` for 16 and 32 px; their PNGs).
  `Packaging/AppIcon.icon` is the Icon Composer document made from the master's
  groups; `Scripts/make-icon.sh` compiles it with `actool` into `Assets.car`
  (macOS 26+) and builds `AppIcon.icns` for macOS 14–15 from the PNGs with
  `iconutil`; `make-app.sh` calls it. `AppIcon.svg` stays the iOS app's and the
  site's icon.
- `DMGBackground.svg` — the window of Sill.dmg, the Mac download: 660 x 400
  points of white, an arrow from where Sill.app sits (170, 180) to
  Applications (490, 180) in the app icon's greys, and "To install Sill, drag
  it to Applications." under them. `Scripts/make-dmg.sh` renders it with Quick
  Look at 1x and 2x into one TIFF and puts the icons on it with a `.DS_Store`;
  moving either icon means changing the SVG's arrow and the script's `--item`
  lines together (`Tests/checks/dmg-layout` holds the same numbers). Keep
  every edge white: the window is sized for macOS 27's title bar, so under
  macOS 14's and 15's shorter one it shows 4 points below the picture.
- The menu bar glyph is the pane and the sill (`design/icons/mac/menubar/`), drawn
  in code (`Sources/SillMenuBar/StatusGlyph.swift`) in the coordinates of
  `design/android/icons.md`, as a template image. `SillMenuBar -SillRenderPreviews
  <dir>` writes `glyphs.png` with every state on light and dark bars.
- `screenshots/`: the App Store's iPad screenshots that the README shows, at
  half size (1032 × 1376, JPEG). Open-source app lists link these files, so
  keep their names.
