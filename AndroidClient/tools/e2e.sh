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
source "$here/lib/testhost.sh"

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
check "$work/session-remote.out" '^MACINFO .*accepted=true' "kind 18 taken: a session pinned to the saved Mac's key"
check "$work/session-remote.out" '^SAVED addresses=[1-9]' "kind 18's addresses saved"
grep -Eq '"addresses": *\[ *\{' "$work/device-remote/macs.json" || { echo "FAIL: macs.json has no addresses"; exit 1; }
echo "  ok: macs.json holds kind 18's addresses"
"$cli" dial --state "$work/device-remote" --seconds 6 | tee "$work/dial-remote.out"
check "$work/dial-remote.out" "^DIALED 127.0.0.1:$remote_port " "the saved Mac dialed from afar at kind 18's address"
check "$work/dial-remote.out" '^SUMMARY ' "the dialed session ran"
check "$work/pair-remote.out" "^PAIRED .*via=127.0.0.1:$remote_port" "the link paired at its first address in the dial order"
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

echo "4. A password: the unattended password pairs for good, and the session takes kind 18"
printf 'Harbor-Lamp-7-Quiet\n' > "$work/pw.txt"; chmod 600 "$work/pw.txt"
printf 'Harbor-Lamp-7-Quite\n' > "$work/wrong.txt"; chmod 600 "$work/wrong.txt"
start_host pw --remote --password-file "$work/pw.txt" --one-time-password
check "$work/pw.log" 'the unattended password was set' "the host took the password file"
if grep -qi 'Harbor' "$work/pw.log"; then echo "FAIL: a password reached the host log"; exit 1; fi
"$cli" pair-password "127.0.0.1:$home_port" --password-file "$work/pw.txt" --state "$work/device-pw" | tee "$work/pair-pw.out"
check "$work/pair-pw.out" '^PROBED ' "the Mac's key probed before K was made"
check "$work/pair-pw.out" '^PAIRED ' "paired with the unattended password"
check "$work/pw.log" 'paired with the unattended password' "the host paired it by the password"
"$cli" session "127.0.0.1:$home_port" --state "$work/device-pw" --seconds 6 | tee "$work/session-pw.out"
check "$work/session-pw.out" '^MACINFO .*accepted=true' "kind 18 taken at the home door"

echo "5. The one-time password: a guest, saved nowhere, its settings refused"
otp_before="$(one_time_password pw)"
[ -n "$otp_before" ] || { echo "FAIL: no one-time password printed"; cat "$work/pw.log"; exit 1; }
set +e
"$cli" pair-password "127.0.0.1:$home_port" --one-time "$otp_before" --state "$work/device-guest" --session 6 --set-bitrate 25000000 \
    > "$work/guest.out" 2>&1
rc=$?
set -e
cat "$work/guest.out"
[ "$rc" -le 1 ] || { echo "FAIL: the guest CLI exited $rc"; exit 1; }
echo "  ok: the guest CLI exited $rc (0 or 1)"
check "$work/guest.out" '^SUMMARY ' "the guest's session ran to its summary"
check "$work/guest.out" '^GUEST ' "let in as a guest"
check "$work/guest.out" '^CONNECTED .*guest=true' "the guest's session"
check "$work/pw.log" 'joined with the one-time password' "the host let a guest in"
check "$work/pw.log" 'refused: a guest' "the guest's settings change refused"
if grep -q 'accepted=true' "$work/guest.out"; then echo "FAIL: a guest took kind 18"; exit 1; fi
if [ -e "$work/device-guest/macs.json" ]; then echo "FAIL: a guest was saved"; exit 1; fi
echo "  ok: nothing of the guest was saved, and its kind 18 was not taken"
[ "$(one_time_password pw)" != "$otp_before" ] || { echo "FAIL: the one-time password did not change after a guest"; exit 1; }
echo "  ok: the one-time password changed after the guest"
check "$work/pw.log" 'joined with the one-time password from .*; it changed' "the host said the one-time password changed"

echo "6. A wrong password: refused, with the tries left"
set +e
"$cli" pair-password "127.0.0.1:$home_port" --password-file "$work/wrong.txt" --state "$work/device-wrong" > "$work/wrong.out" 2>&1
set -e
cat "$work/wrong.out"
check "$work/wrong.out" '^REFUSED reason=password triesLeft=[0-9]' "a wrong password refused with its tries left"
check "$work/pw.log" 'a wrong password from' "the host counted the wrong password"
if grep -qi 'Harbor' "$work/pw.log" "$work/pair-pw.out" "$work/wrong.out"; then echo "FAIL: a password reached a log"; exit 1; fi
echo "  ok: no password in any log"
stop_host

echo "7. The remote door: a password over it, kind 18 there, and the dial from afar"
start_host pwremote --remote --password-file "$work/pw.txt"
"$cli" pair-password "127.0.0.1:$remote_port" --password-file "$work/pw.txt" --state "$work/device-pwremote" | tee "$work/pair-pwremote.out"
check "$work/pair-pwremote.out" '^PAIRED ' "paired with the password at the remote door"
"$cli" session "127.0.0.1:$remote_port" --state "$work/device-pwremote" --seconds 6 | tee "$work/session-pwremote.out"
check "$work/session-pwremote.out" '^SAVED addresses=[1-9]' "kind 18's addresses saved at the remote door"
grep -Eq '"addresses": *\[ *\{' "$work/device-pwremote/macs.json" || { echo "FAIL: macs.json has no addresses"; exit 1; }
echo "  ok: macs.json holds kind 18's addresses"
# Make the paired address dead: the dial must win at a kind 18 address.
python3 - "$work/device-pwremote/macs.json" <<'PY'
import json, sys
p = sys.argv[1]
d = json.load(open(p))
for r in d:
    r["port"] = 1
json.dump(d, open(p, "w"))
PY
"$cli" dial --state "$work/device-pwremote" --seconds 6 | tee "$work/dial-pwremote.out"
check "$work/dial-pwremote.out" "^DIALED 127.0.0.1:$remote_port " "dialed from afar at a kind 18 address (the paired one was dead)"
if grep -qi 'Harbor' "$work/pwremote.log"; then echo "FAIL: a password reached the remote host log"; exit 1; fi
echo "  ok: no password in the remote host's log"
stop_host

echo "All end-to-end checks passed."
