#!/bin/bash
# TailnetDiscovery (Sources/SillClient/Mac): the Discovered tab's second source, the Macs on this Mac's own
# Tailscale network. What `tailscale status --json` says, which peers are worth probing, where each is
# dialled, which answered peers get a card beside the Bonjour rows, the tab's one line, and the two switches.
# Compiled with the files in module.txt as one module (../module.py drops their `import StreamProtocol`).
#   Tests/checks/tailnet-discovery/run.sh             compile and run the check
#   Tests/checks/tailnet-discovery/run.sh --mutants   one-line mutants of TailnetDiscovery.swift; each must fail it
here="$(cd "$(dirname "$0")" && pwd)"
source "$here/../common.sh"
if [ "${1:-}" = "--mutants" ]; then run_mutants python3 "$here/mutants.py" "$root"; exit; fi
python3 "$here/../module.py" "$name" "$root" "$out/check"
