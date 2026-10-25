#!/bin/bash
# End to end: the JVM client (AndroidClient/cli) against a real SillHost on loopback. Pairs at the
# home door with the ask and the printed code, streams the test pattern and taps it; then pairs at
# the remote door with the printed sill://pair link and streams again.
#
# The host is a test host only: --synthetic (a test pattern, never this Mac's screen), loopback
# only, the software encoder, no router, its own identity in a temporary folder, its input logged
# and never posted. It never touches Sill.app.
#   AndroidClient/tools/e2e.sh
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
android="$(cd "$here/.." && pwd)"
root="$(cd "$android/.." && pwd)"
source "$android/env.sh"
work="$(mktemp -d "${TMPDIR:-/tmp}/sill-e2e.XXXXXX")"
host_pid=""
cleanup() {
    if [ -n "$host_pid" ]; then kill "$host_pid" 2>/dev/null || true; fi
    rm -rf "$work"
}
trap cleanup EXIT

echo "Building SillHost and the JVM client…"
(cd "$root" && swift build -c release --product SillHost > "$work/build.log" 2>&1) || { cat "$work/build.log"; exit 1; }
(cd "$android" && ./gradlew -q :cli:installDist)
cli="$android/cli/build/install/sill-cli/bin/sill-cli"
printf '0 756 474\n' > "$work/pointer.path"

# start_host NAME [flags…]: a fresh test host; sets host_pid, home_port, remote_port, code and link.
start_host() {
    local name="$1"
    shift
    local flags=" $* "
    # The identity folder is the host's own name's, or an existing one (HOST_DIR) to keep its identity.
    local dir="${HOST_DIR:-$work/$name}"
    [ -d "$dir" ] || mkdir -m 700 "$dir"
    SILL_TEST_LOOPBACK=1 SILL_TEST_SOFTWARE_ENCODER=1 SILL_TEST_NO_ROUTER=1 SILL_TEST_INPUT_LOG=1 \
        SILL_TEST_POINTER_PATH="$work/pointer.path" SILL_TEST_REMOTE_DIR="$dir" \
        "$root/.build/release/SillHost" --synthetic --pairing "$@" > "$work/$name.log" 2>&1 &
    host_pid=$!
    for _ in $(seq 1 60); do
        if grep -q 'Pair with' "$work/$name.log"; then break; fi
        sleep 0.25
    done
    grep -q 'Pair with' "$work/$name.log" || { echo "FAIL: the host printed no code"; cat "$work/$name.log"; exit 1; }
    code="$(grep -o 'Pair with [0-9 ]*[0-9]' "$work/$name.log" | head -1 | sed 's/Pair with //; s/ //g' || true)"
    link="$(grep -o 'sill://pair?[^ ]*' "$work/$name.log" | head -1 || true)"
    remote_port="$(grep -o 'Remote access: listening on port [0-9]*' "$work/$name.log" | grep -o '[0-9]*$' || true)"
    home_port="$(lsof -nP -a -p "$host_pid" -iTCP -sTCP:LISTEN | awk 'NR>1 {sub(/.*:/, "", $9); print $9}' | grep -vx "${remote_port:-none}" | head -1 || true)"
    local problem=""
    [ -n "$code" ] || problem="no pairing code"
    [ -n "$home_port" ] || problem="no home door port"
    if [[ "$flags" == *" --remote "* ]]; then
        [ -n "$remote_port" ] || problem="no remote door port"
        [ -n "$link" ] || problem="no pairing link"
    fi
    if [ -n "$problem" ]; then echo "FAIL: host $name: $problem"; cat "$work/$name.log"; exit 1; fi
    echo "  host $name: home door $home_port${remote_port:+, remote door $remote_port}"
}

stop_host() {
    kill "$host_pid"
    wait "$host_pid" 2>/dev/null || true
    host_pid=""
}

check() {
    if grep -q "$2" "$1"; then
        echo "  ok: $3"
    else
        echo "FAIL: $3"
        echo "--- $1"
        cat "$1"
        exit 1
    fi
}

echo "1. Home door: the ask, the code, a session"
start_host home
"$cli" pair-code "127.0.0.1:$home_port" "$code" --state "$work/device-home" | tee "$work/pair-home.out"
check "$work/pair-home.out" '^PAIRED ' "paired with the code"
# The CLI exits non-zero unless the numeric gates pass (frames, pongs, settings...); pipefail stops here.
"$cli" session "127.0.0.1:$home_port" --state "$work/device-home" --seconds 8 | tee "$work/session-home.out"
check "$work/session-home.out" '^CONNECTED ' "the session connected"
check "$work/session-home.out" '^WINDOWLIST ' "a window list arrived"
check "$work/session-home.out" '^TAPPED ' "the tap was sent"
check "$work/session-home.out" '^SUMMARY ' "the session ran"
check "$work/home.log" 'Test input: left mouse down' "the tap reached the host (logged, never posted)"
stop_host

echo "2. Remote door: the sill://pair link, a session"
start_host remote --remote
"$cli" pair-link "$link" --state "$work/device-remote" | tee "$work/pair-remote.out"
check "$work/pair-remote.out" '^PAIRED ' "paired with the link"
# Same: the CLI exit status carries the numeric gates.
"$cli" session "127.0.0.1:$remote_port" --state "$work/device-remote" --seconds 8 | tee "$work/session-remote.out"
check "$work/session-remote.out" '^CONNECTED ' "the session connected"
check "$work/session-remote.out" '^WINDOWLIST ' "a window list arrived"
check "$work/session-remote.out" '^TAPPED ' "the tap was sent"
check "$work/session-remote.out" '^SUMMARY ' "the remote session ran"
check "$work/session-remote.out" '^MACINFO verified=true' "kind 18 verified against the session's own key"
stop_host

echo "3. A key the Mac never paired is refused"
# A new device key beside round 1's saved Mac (its pin), against the same host identity: the Mac
# has one paired device and this is not it.
mkdir -m 700 "$work/device-stranger"
cp "$work/device-home/macs.json" "$work/device-stranger/macs.json"
HOST_DIR="$work/home" start_host home3
set +e
"$cli" session "127.0.0.1:$home_port" --state "$work/device-stranger" --seconds 5 > "$work/session-stranger.out" 2>&1
stranger_status=$?
set -e
echo "  the CLI saw (exit $stranger_status):"
sed 's/^/    /' "$work/session-stranger.out"
[ "$stranger_status" -ne 0 ] || { echo "FAIL: a stranger's session exited 0"; exit 1; }
if grep -q 'Client connected' "$work/home3.log"; then echo "FAIL: the host registered the stranger"; cat "$work/home3.log"; exit 1; fi
echo "  ok: the stranger's session failed and the host never registered it"
if grep -q '^REFUSED-KEY' "$work/session-stranger.out"; then
    echo "  ok: the CLI named it REFUSED-KEY (the real host's alert reached peerRefusedOurKey)"
else
    echo "  NOTE: no REFUSED-KEY: the real host's refusal did not surface as a TLS alert (see the output above)"
fi
stop_host

echo "All end-to-end checks passed."
