#!/bin/bash
# The pictures the README shows, rendered by Vyu itself (design/README.md).
#
#   Scripts/make-readme-shots.sh [OUT]     OUT is design/screenshots unless given
#
# It builds VyuMenuBar and runs its -VyuReadmeShots hook, which lays out the main window, the
# viewer, the pairing window and Settings offscreen, in light and dark, and draws each one with its
# title bar. The Macs, the devices and the desktop in the viewer are all made up: no window of this
# Mac's, no name of anyone's, no tailnet, no screen recorded and nothing ordered in. Rerun it
# whenever those windows change, and commit what it writes.
set -euo pipefail
cd "$(dirname "$(cd "$(dirname "$0")" && pwd)/$(basename "$0")")/.."
out="${1:-design/screenshots}"
case "$out" in /*) ;; *) out="$PWD/$out" ;; esac
# SwiftPM needs Xcode's toolchain here, as the rest of the scripts do.
export DEVELOPER_DIR="${DEVELOPER_DIR:-/Applications/Xcode.app/Contents/Developer}"

swift build -c release --product VyuMenuBar

tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
# The bare binary writes its own defaults domain (the windows' saved frames); it is deleted after,
# as docs/DEVELOPMENT.md says of every run of it.
.build/release/VyuMenuBar -VyuReadmeShots "$tmp" -VyuLogFile "$tmp/vyu.log"
defaults delete VyuMenuBar 2>/dev/null || true

mkdir -p "$out"
count=0
for picture in "$tmp"/vyu-*.jpg; do
    [ -e "$picture" ] || { echo "make-readme-shots.sh: Vyu wrote no picture" >&2; exit 1; }
    cp "$picture" "$out/$(basename "$picture")"
    count=$((count + 1))
done
echo "Wrote $count pictures to $out"
