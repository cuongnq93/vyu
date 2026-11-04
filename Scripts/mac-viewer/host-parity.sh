#!/bin/bash
# TEST ONLY (docs/superpowers/plans/2026-11-04-mac-viewer-1-foundation.md, Task 1): what the CLI
# prints, idle and with one test client streaming the synthetic Desktop, numbers masked and the lines
# sorted, so one build can be compared with another (the repo's H2). The once-a-second stats lines are
# left out: which counters a second lists varies between runs of the same build. The host is synthetic,
# on 127.0.0.1 alone, on the software encoder, never asking the router: it touches nothing of this
# Mac's but a loopback port.
#   Scripts/mac-viewer/host-parity.sh BINARY OUT
set -euo pipefail
bin=$1; out=$2
root="$(cd "$(dirname "$0")/../.." && pwd)"
log="$(mktemp)"
SILL_TEST_LOOPBACK=1 SILL_TEST_SOFTWARE_ENCODER=1 SILL_TEST_NO_ROUTER=1 "$bin" --synthetic > "$log" 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true; rm -f "$log"' EXIT
port=""
for _ in $(seq 1 50); do
    port="$(lsof -nP -a -p "$pid" -iTCP -sTCP:LISTEN 2>/dev/null | awk 'NR > 1 { sub(/.*:/, "", $9); print $9; exit }' || true)"
    [ -n "$port" ] && break
    sleep 0.2
done
[ -n "$port" ] || { echo "host-parity: the host never listened" >&2; exit 1; }
sleep 4
python3 "$root/Scripts/sillclient.py" "$port" 6 desktop > /dev/null
sleep 3
kill -TERM "$pid"
wait "$pid" 2>/dev/null || true
grep -vE '^\[[0-9]+s\]' "$log" | sed -E 's/[0-9]+/N/g' | sort > "$out"
echo "host-parity: $(wc -l < "$out" | tr -d ' ') lines in $out"
