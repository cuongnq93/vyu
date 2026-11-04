#!/bin/bash
# TEST ONLY (docs/superpowers/plans/2026-11-04-mac-viewer-1-foundation.md, Task 1): the iOS app's
# sources typechecked for the iOS Simulator, Debug and Release, by the Xcode installed here. It stands
# in for CI's iOS build on a Mac without Xcode 27.1 (this one has 26.3), whose toolchain finds errors
# the app's own does not: iOS 27.1's hinge API (DuoPostureReader.swift), iOS 27's
# UITextGrammarCheckingType (InputOverlay.swift), and in Release StreamScreen's initializer. Those, on
# the code before the Mac viewer's changes, are the baseline; any other error fails.
# - Each file is its own job (-disable-batch-mode, -continue-building-after-errors): in one job the
#   compiler stops checking function bodies after the first file with errors, so a planted error in
#   StreamClient.swift went unreported (measured 2026-11-04).
# - Errors are compared as "file: message", without line numbers, which edits move. "Unable to
#   type-check this expression in reasonable time" is left out: it follows the machine's load.
#   Scripts/mac-viewer/ios-typecheck.sh --baseline [REV]   record REV's errors (default: the merge-base with origin/main)
#   Scripts/mac-viewer/ios-typecheck.sh                    fail on any error the baseline does not have
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
export DEVELOPER_DIR="${DEVELOPER_DIR:-/Applications/Xcode.app/Contents/Developer}"
out="$root/.build/mac-viewer/ios-typecheck"
mkdir -p "$out"
src="$root"; mode=check
if [ "${1:-}" = "--baseline" ]; then
    rev="${2:-$(git -C "$root" merge-base HEAD origin/main)}"
    src="$(mktemp -d)/src"
    git -C "$root" worktree add --detach --quiet "$src" "$rev"
    trap 'git -C "$root" worktree remove --force "$src"' EXIT
    mode=baseline
fi
sdk="$(xcrun --sdk iphonesimulator --show-sdk-path)"
target=arm64-apple-ios17.0-simulator
xcrun --sdk iphonesimulator swiftc -emit-module -module-name StreamProtocol -target "$target" -sdk "$sdk" \
    -swift-version 5 -parse-as-library -emit-module-path "$out/StreamProtocol.swiftmodule" \
    "$src"/Sources/StreamProtocol/*.swift
status=0
for config in Debug Release; do
    log="$out/$config.log"; errors="$out/$config.errors"; base="$out/$config.baseline"
    if [ "$config" = Debug ]; then define=(-D DEBUG); else define=(); fi
    xcrun --sdk iphonesimulator swiftc -typecheck -disable-batch-mode -continue-building-after-errors -j 8 \
        -target "$target" -sdk "$sdk" -swift-version 5 -I "$out" ${define[@]+"${define[@]}"} \
        "$src"/iOSClient/*.swift > "$log" 2>&1 || true
    { grep -E '^/.+:[0-9]+:[0-9]+: error:' "$log" || true; } | grep -v 'in reasonable time' \
        | sed -E 's#^.*/([^/:]+):[0-9]+:[0-9]+: error: #\1: #' | sort -u > "$errors" || true
    if [ "$mode" = baseline ]; then
        cp "$errors" "$base"
        echo "$config: the baseline (${rev:0:7}) has $(wc -l < "$base" | tr -d ' ') errors:"
        sed 's/^/    /' "$base"
    elif [ ! -f "$base" ]; then
        echo "$config: no baseline; run Scripts/mac-viewer/ios-typecheck.sh --baseline first" >&2
        status=1
    else
        new="$(comm -13 "$base" "$errors")"
        if [ -n "$new" ]; then
            echo "$config: errors the baseline does not have (the whole log: $log):"
            echo "$new"
            status=1
        else
            echo "$config: only the baseline's errors ($(wc -l < "$errors" | tr -d ' '))"
        fi
    fi
done
exit $status
