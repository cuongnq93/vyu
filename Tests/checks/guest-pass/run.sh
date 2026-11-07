#!/bin/bash
# GuestPass (Sources/SillHost): a guest's sessions, its 60 s after the last, Disconnect (spec §5.5).
# Compiled with the files in module.txt as one module (../module.py drops their `import StreamProtocol`).
#   Tests/checks/guest-pass/run.sh             compile and run the check
#   Tests/checks/guest-pass/run.sh --mutants   one-line mutants of GuestPass.swift; each must fail it
here="$(cd "$(dirname "$0")" && pwd)"
source "$here/../common.sh"
if [ "${1:-}" = "--mutants" ]; then run_mutants python3 "$here/mutants.py" "$root"; exit; fi
python3 "$here/../module.py" "$name" "$root" "$out/check"
