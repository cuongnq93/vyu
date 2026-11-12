#!/bin/bash
# ViewerChrome (Sources/SillClient/Mac): the viewer window's two styles (the toolbar and title bar above the
# picture, or the picture filling the window, Sill.viewerFullWindow), and when the full-window style's toolbar
# shows over the picture: at the window's top edge, under a popover, with no session, and a second more.
#   Tests/checks/viewer-chrome/run.sh             compile and run the check
#   Tests/checks/viewer-chrome/run.sh --mutants   one-line mutants of ViewerChrome.swift; each must fail it
here="$(cd "$(dirname "$0")" && pwd)"
source "$here/../common.sh"
if [ "${1:-}" = "--mutants" ]; then run_mutants python3 "$here/mutants.py" "$root"; exit; fi
python3 "$here/../module.py" "$name" "$root" "$out/check"
