#!/bin/bash
# MacInputMapping (Sources/SillClient/Mac): where a point on Sill.app's picture lands on the frame, a
# scroll's phases as the wire's gesture, what is let go when the viewer loses the keyboard, and the
# host's own events (docs/superpowers/plans/2026-11-04-mac-viewer-1-foundation.md, Task 8).
#   Tests/checks/mac-input/run.sh             compile and run the check
#   Tests/checks/mac-input/run.sh --mutants   one-line mutants of MacInputMapping.swift; each must fail it
here="$(cd "$(dirname "$0")" && pwd)"
source "$here/../common.sh"
if [ "${1:-}" = "--mutants" ]; then run_mutants python3 "$here/mutants.py" "$root"; exit; fi
python3 "$here/../module.py" "$name" "$root" "$out/check"
