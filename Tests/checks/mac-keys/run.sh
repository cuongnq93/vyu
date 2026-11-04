#!/bin/bash
# MacKeyMap (Sources/SillClient/Mac): this Mac's keys as the wire's HID usages, against the host's own
# table (KeyStrokes.virtualKeys) turned around, the keypad, the modifier bits and the repeat rule
# (docs/superpowers/plans/2026-11-04-mac-viewer-1-foundation.md, Task 7).
#   Tests/checks/mac-keys/run.sh             compile and run the check
#   Tests/checks/mac-keys/run.sh --mutants   one-line mutants of MacKeyMap.swift; each must fail it
here="$(cd "$(dirname "$0")" && pwd)"
source "$here/../common.sh"
if [ "${1:-}" = "--mutants" ]; then run_mutants python3 "$here/mutants.py" "$root"; exit; fi
python3 "$here/../module.py" "$name" "$root" "$out/check"
