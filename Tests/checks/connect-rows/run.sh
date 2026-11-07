#!/bin/bash
# ConnectRows (Sources/SillClient/Mac): the connect window's two groups, each row's kind, line, trailing word,
# symbol and Forget, this Mac's own row left out, and the order (spec §6.2).
# Compiled with the files in module.txt as one module (../module.py drops their `import StreamProtocol`).
#   Tests/checks/connect-rows/run.sh             compile and run the check
#   Tests/checks/connect-rows/run.sh --mutants   one-line mutants of ConnectRows.swift; each must fail it
here="$(cd "$(dirname "$0")" && pwd)"
source "$here/../common.sh"
if [ "${1:-}" = "--mutants" ]; then run_mutants python3 "$here/mutants.py" "$root"; exit; fi
python3 "$here/../module.py" "$name" "$root" "$out/check"
