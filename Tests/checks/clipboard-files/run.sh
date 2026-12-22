#!/bin/bash
# Files on the clipboard between two Macs (kind 46, issue #5; docs/clipboard-plan.md, "Files between
# two Macs"): Sources/StreamProtocol compiled as one module with the check. The kind and the four
# message types with everything malformed refused, the limits at both ends, what a copy with file
# URLs becomes, the names written on the other Mac (a hostile path cannot climb out of the folder),
# the sender's window and the receiver's order, 300 random copies crossing between two Macs, and the
# words.
#   Tests/checks/clipboard-files/run.sh             compile and run the check
#   Tests/checks/clipboard-files/run.sh --mutants   one-line mutants of StreamProtocol; each must fail it
here="$(cd "$(dirname "$0")" && pwd)"
source "$here/../common.sh"
if [ "${1:-}" = "--mutants" ]; then run_mutants python3 "$here/mutants.py" "$root"; exit; fi
swiftc -O Sources/StreamProtocol/*.swift "$here/main.swift" -o "$out/check"
"$out/check"
