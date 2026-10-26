#!/bin/bash
# Sill.app's icon (design/README.md). Packaging/AppIcon.icon, the Icon Composer document made from
# the three groups of design/icons/mac/mac_icon.svg, compiled by actool, the compiler Xcode uses,
# into Assets.car: macOS 26 and later mask and light it. AppIcon.icns, for macOS 14 and 15, built by
# iconutil from the design's own pre-masked art: the simplified mark at 16 and 32 px
# (mac_icon_16*.png, mac_icon_32*.png), the legacy squircle with its shadow from 128 px up
# (mac_icon_legacy_1024.png). actool writes an AppIcon.icns too; the design's replaces it.
#
#   Scripts/make-icon.sh OUT     writes OUT/compiled/{Assets.car,AppIcon.icns} and OUT/partial.plist
#
# Cached: nothing is rebuilt until the document, the art or this script is newer than OUT's Assets.car.
set -euo pipefail
self="$(cd "$(dirname "$0")" && pwd)/$(basename "$0")"
cd "$(dirname "$self")/.."
out="${1:?usage: Scripts/make-icon.sh OUT}"
case "$out" in /*) ;; *) out="$PWD/$out" ;; esac   # absolute: actool resolves relative paths in its helper's directory
doc="$PWD/Packaging/AppIcon.icon"
art="$PWD/design/icons/mac"
car="$out/compiled/Assets.car"
icns="$out/compiled/AppIcon.icns"

if [ -f "$car" ] && [ -f "$icns" ] && [ -z "$(find "$doc" "$art" "$self" -newer "$car" 2>/dev/null)" ]; then
    exit 0
fi
rm -rf "$out"
mkdir -p "$out/compiled"
xcrun actool --compile "$out/compiled" --platform macosx --minimum-deployment-target 14.0 \
    --app-icon AppIcon --output-partial-info-plist "$out/partial.plist" "$doc" >/dev/null

set="$out/AppIcon.iconset"
mkdir -p "$set"
cp "$art/mac_icon_16.png" "$set/icon_16x16.png"
cp "$art/mac_icon_16@2x.png" "$set/icon_16x16@2x.png"
cp "$art/mac_icon_32.png" "$set/icon_32x32.png"
cp "$art/mac_icon_32@2x.png" "$set/icon_32x32@2x.png"
for s in 128 256 512; do
    sips -z "$s" "$s" "$art/mac_icon_legacy_1024.png" --out "$set/icon_${s}x${s}.png" >/dev/null
    sips -z $((s * 2)) $((s * 2)) "$art/mac_icon_legacy_1024.png" --out "$set/icon_${s}x${s}@2x.png" >/dev/null
done
iconutil -c icns "$set" -o "$icns"
