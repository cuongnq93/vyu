#!/bin/bash
# PasswordVerifierValue (Sources/SillHost): the unattended password's stored record, signed for one Mac;
# anything else reads as no password (spec §5.1).
# Compiled with the files in module.txt as one module (../module.py drops their `import StreamProtocol`).
#   Tests/checks/password-verifier/run.sh             compile and run the check
#   Tests/checks/password-verifier/run.sh --mutants   one-line mutants of PasswordVerifierValue.swift; each must fail it
here="$(cd "$(dirname "$0")" && pwd)"
source "$here/../common.sh"
if [ "${1:-}" = "--mutants" ]; then run_mutants python3 "$here/mutants.py" "$root"; exit; fi
python3 "$here/../module.py" "$name" "$root" "$out/check"
