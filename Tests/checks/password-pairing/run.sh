#!/bin/bash
# PasswordPairing and the second generation of kind 19 (StreamProtocol): what a typed password is, its keys and
# proofs against Python's vectors, the first generation unchanged, and the wire (docs/superpowers/specs/
# 2026-11-06-password-access-and-connect-window-design.md §4).
# Compiled with the files in module.txt as one module (../module.py drops their `import StreamProtocol`).
#   Tests/checks/password-pairing/run.sh             compile and run the check
#   Tests/checks/password-pairing/run.sh --mutants   one-line mutants of Pairing.swift and Remote.swift; each must fail it
here="$(cd "$(dirname "$0")" && pwd)"
source "$here/../common.sh"
if [ "${1:-}" = "--mutants" ]; then run_mutants python3 "$here/mutants.py" "$root"; exit; fi
python3 "$here/../module.py" "$name" "$root" "$out/check"
