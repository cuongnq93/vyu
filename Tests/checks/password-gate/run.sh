#!/bin/bash
# PasswordGate (Sources/SillHost): the spacing after a wrong password, the pauses, the one-time password's
# renewal, and a model of random sessions (spec §5.4).
# Compiled with the files in module.txt as one module (../module.py drops their `import StreamProtocol`).
#   Tests/checks/password-gate/run.sh             compile and run the check
#   Tests/checks/password-gate/run.sh --mutants   one-line mutants of PasswordGate.swift; each must fail it
here="$(cd "$(dirname "$0")" && pwd)"
source "$here/../common.sh"
if [ "${1:-}" = "--mutants" ]; then run_mutants python3 "$here/mutants.py" "$root"; exit; fi
python3 "$here/../module.py" "$name" "$root" "$out/check"
