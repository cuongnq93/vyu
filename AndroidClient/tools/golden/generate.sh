#!/bin/bash
# Golden vectors for AndroidClient's :protocol tests, written by Sources/StreamProtocol itself, so
# the Kotlin port is checked against the real encodings. Run again whenever StreamProtocol changes,
# and commit the JSON it writes.
#   AndroidClient/tools/golden/generate.sh
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../../.." && pwd)"
out="$root/AndroidClient/protocol/src/test/resources/golden"
bin="$root/.build/android-golden"
mkdir -p "$out" "$bin"
# The Command Line Tools' SDK lacks SecIdentityCreate, which RemoteIdentity.swift needs: use Xcode's.
export DEVELOPER_DIR="${DEVELOPER_DIR:-/Applications/Xcode.app/Contents/Developer}"
cd "$root"
xcrun swiftc -O Sources/StreamProtocol/*.swift "$here/main.swift" -o "$bin/golden"
"$bin/golden" "$out"
echo "Golden vectors written to $out"
