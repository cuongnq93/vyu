#!/bin/bash
# PasswordPolicy and OneTimePassword (Sources/SillHost): the unattended password's rules at their edges, the
# meter, Suggest Strong Password, and the one-time password's drawing (spec §5.2, §5.3).
# Compiled with the files in module.txt as one module (../module.py drops their `import StreamProtocol`).
#   Tests/checks/password-policy/run.sh             compile and run the check
#   Tests/checks/password-policy/run.sh --mutants   one-line mutants of PasswordPolicy.swift and OneTimePassword.swift; each must fail it
here="$(cd "$(dirname "$0")" && pwd)"
source "$here/../common.sh"
if [ "${1:-}" = "--mutants" ]; then run_mutants python3 "$here/mutants.py" "$root"; exit; fi
python3 "$here/../module.py" "$name" "$root" "$out/check"
