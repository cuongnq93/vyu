#!/bin/bash
# usage: build.sh WT OUT [MainWindowContent.swift override]
# Compiles the main window's rule (Sources/SillMenuBar/MainWindowContent.swift: Foundation only) with
# this check's main.swift. No window, no host.
WT=$1; OUT=$2; T=$(mktemp -d)
cp "${3:-$WT/Sources/SillMenuBar/MainWindowContent.swift}" "$T/MainWindowContent.swift"
cp "$(dirname "$0")/main.swift" "$T/main.swift"
swiftc -O "$T"/*.swift -o "$OUT" 2>&1 | grep -E "error" ; rm -rf "$T"
