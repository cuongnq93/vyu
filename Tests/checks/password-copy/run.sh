#!/bin/bash
# PasswordCopy (iOSClient, shared with Sill.app): every word of password pairing on a device, and which a
# refused password gets (spec §7.1).
# Compiled with the files in module.txt as one module (../module.py drops their `import StreamProtocol`).
#   Tests/checks/password-copy/run.sh             compile and run the check
#   Tests/checks/password-copy/run.sh --mutants   one-line mutants of PasswordCopy.swift; each must fail it
here="$(cd "$(dirname "$0")" && pwd)"
source "$here/../common.sh"
if [ "${1:-}" = "--mutants" ]; then run_mutants python3 "$here/mutants.py" "$root"; exit; fi
python3 "$here/../module.py" "$name" "$root" "$out/check"
