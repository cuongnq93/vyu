#!/bin/bash
# MainWindowContent (Sources/SillMenuBar), what Sill's main window lists in its Devices group: what
# streams, each connected device, each guest a one-time password let in (merged into its device's row
# where it has one, with its Disconnect), and the words both groups use. Compiled on its own with
# swiftc (Foundation): no window, no host.
#   Tests/checks/main-window/run.sh             compile and run the check
#   Tests/checks/main-window/run.sh --mutants   mutants of MainWindowContent.swift; each must fail it
here="$(cd "$(dirname "$0")" && pwd)"
source "$here/../common.sh"
if [ "${1:-}" = "--mutants" ]; then run_mutants python3 "$here/mutants.py" "$root"; exit; fi
rm -f "$out/check"
"$here/build.sh" "$root" "$out/check"
[ -x "$out/check" ] || { echo "$name: did not compile" >&2; exit 1; }
"$out/check"
