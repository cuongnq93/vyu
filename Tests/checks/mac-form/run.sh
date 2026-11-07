#!/bin/bash
# MacForm (Sources/SillHost): the kind of Mac kind 18 names (spec §4.7).
# Compiled with the files in module.txt as one module (../module.py drops their `import StreamProtocol`).
#   Tests/checks/mac-form/run.sh             compile and run the check
#   Tests/checks/mac-form/run.sh --mutants   one-line mutants of MacForm.swift; each must fail it
here="$(cd "$(dirname "$0")" && pwd)"
source "$here/../common.sh"
if [ "${1:-}" = "--mutants" ]; then run_mutants python3 "$here/mutants.py" "$root"; exit; fi
python3 "$here/../module.py" "$name" "$root" "$out/check"
