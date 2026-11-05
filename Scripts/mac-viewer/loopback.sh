#!/bin/bash
# TEST ONLY (docs/superpowers/plans/2026-11-05-mac-viewer-2-session.md, 2026-11-05-mac-viewer-3-toolbar-menus-
# clipboard.md): Sill.app's client against a synthetic host on this Mac's loopback. Nothing reaches this Mac's
# keyboard, clipboard or hardware encoder, and Sill.app is never touched:
# - both processes are test hosts (`--synthetic`, loopback only, the software encoder, no router);
# - the host posts nothing (it prints what it would post);
# - the client is the bare debug SillMenuBar binary: its own defaults domain SillMenuBar (deleted at the
#   end), its device key in a test folder (never a keychain), and it never browses;
# - the menus are the test app's (Scripts/menufixture.swift, SILL_TEST_MENU_PID), which never takes the front;
#   the host reads them over Accessibility, which the shell running this needs (as Scripts/menu-check does);
# - the clipboard on both sides is a named test pasteboard (Scripts/mac-viewer/pasteboard.swift reads and
#   writes them), never this Mac's clipboard;
# - the features run's client is muted (-Sill.soundMuted 1): the host's test tone never plays here;
# - the sheet run's code sheet shows on a screen, behind every window, for a few seconds (AppKit brings a
#   window with a sheet onto a screen), never key.
# Runs:
#   1. pair: the client asks, the host's code (from its stdout) pairs it, a session streams, Quit ends it;
#   2. again: a relaunch connects to the saved Mac with the key from the test folder, with no ask, and the
#      status menu's Disconnect ends the session;
#   3. self: the client dials its own host and is refused with "This is this Mac.";
#   4. sheet: Quit while the code sheet shows ends the run;
#   5. features: the saved Mac again, driven through the viewer's own code by the input script.
# Every run has a watchdog: a client still running long after its Quit is stopped, and fails.
#   Scripts/mac-viewer/loopback.sh    exit 0 when every expectation holds; logs in .build/mac-viewer/loopback/
set -uo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
export DEVELOPER_DIR="${DEVELOPER_DIR:-/Applications/Xcode.app/Contents/Developer}"
out="$root/.build/mac-viewer/loopback"
T="$out/t"
rm -rf "$out"; mkdir -p "$T"; chmod 700 "$T"
cd "$root"
{ swift build --product SillHost && swift build --product SillMenuBar \
    && swiftc -O Scripts/menufixture.swift -o "$T/menufixture" -framework AppKit \
    && swiftc -O Scripts/mac-viewer/pasteboard.swift -o "$T/pasteboard" -framework AppKit; } > "$out/build.log" 2>&1 \
    || { echo "loopback: the build failed (see $out/build.log)" >&2; exit 1; }
bin="$(swift build --show-bin-path)"
printf '0 756 474\n' > "$T/path"
test_env=(SILL_TEST_LOOPBACK=1 SILL_TEST_SOFTWARE_ENCODER=1 SILL_TEST_NO_ROUTER=1)
hostboard=me.saffer.sill.test.loopback.host
viewerboard=me.saffer.sill.test.loopback.viewer
fail=0
expect() {   # file, extended regex, what
    if grep -qE -- "$2" "$1"; then echo "ok: $3"; else echo "FAIL: $3 (no /$2/ in ${1##*/})"; fail=1; fi
}
absent() {   # file, extended regex, what
    if grep -qE -- "$2" "$1"; then echo "FAIL: $3 (/$2/ in ${1##*/})"; fail=1; else echo "ok: $3"; fi
}
count() {    # file, extended regex, expected count, what
    local n; n="$(grep -cE -- "$2" "$1" || true)"
    if [ "$n" = "$3" ]; then echo "ok: $4 ($n)"; else echo "FAIL: $4: $n, not $3"; fail=1; fi
}
same() {     # actual, expected, what
    if [ "$1" = "$2" ]; then echo "ok: $3"; else echo "FAIL: $3: “$1”, not “$2”"; fail=1; fi
}
atleast() {  # file, extended regex, least count, what
    local n; n="$(grep -cE -- "$2" "$1" || true)"
    if [ "$n" -ge "$3" ]; then echo "ok: $4 ($n)"; else echo "FAIL: $4: $n, fewer than $3"; fail=1; fi
}
# A client run in the background, its output in $out/NAME.out, stopped (and failed) if it still runs LIMIT
# seconds after it started: a run that never quits (plan 2's Results: a sheet held Quit, and the script hung
# for 25 minutes) ends here. run_client NAME LIMIT command…; status 1 when it had to be stopped.
run_client() {
    local name="$1" limit="$2"; shift 2
    "$@" > "$out/$name.out" 2>&1 &
    local pid=$! tenths=0
    while kill -0 "$pid" 2>/dev/null; do
        if [ "$tenths" -ge $((limit * 10)) ]; then
            echo "FAIL: the $name run still ran $limit s after it started; stopped"; fail=1
            kill -TERM "$pid" 2>/dev/null; sleep 1; kill -KILL "$pid" 2>/dev/null
            wait "$pid" 2>/dev/null
            return 1
        fi
        sleep 0.1; tenths=$((tenths + 1))
    done
    wait "$pid" 2>/dev/null
    return 0
}
host=""; fixture=""
cleanup() {
    if [ -n "$host" ]; then kill -TERM "$host" 2>/dev/null; wait "$host" 2>/dev/null; fi
    if [ -n "$fixture" ]; then kill -TERM "$fixture" 2>/dev/null; wait "$fixture" 2>/dev/null; fi
    "$T/pasteboard" release "$hostboard" 2>/dev/null; "$T/pasteboard" release "$viewerboard" 2>/dev/null
    # The board of the runs without -SillViewerPasteboard, whose viewer takes its change count as it opens.
    "$T/pasteboard" release me.saffer.sill.test.viewer 2>/dev/null
    defaults delete SillMenuBar > /dev/null 2>&1 || true
}
trap cleanup EXIT
defaults delete SillMenuBar > /dev/null 2>&1 || true
"$T/pasteboard" clear "$hostboard"; "$T/pasteboard" clear "$viewerboard"

# The host: pairing required at its TLS home door; an ask from this Mac itself is judged as any other.
env "${test_env[@]}" SILL_TEST_REMOTE_DIR="$T/host" SILL_TEST_INPUT_LOG=1 SILL_TEST_POINTER_PATH="$T/path" \
    SILL_TEST_ASK_FROM_THIS_MAC=1 \
    "$bin/SillHost" --synthetic --pairing > "$out/host.log" 2>&1 &
host=$!
port=""; code=""
for _ in $(seq 1 150); do
    [ -z "$port" ] && port="$(lsof -nP -a -p "$host" -iTCP -sTCP:LISTEN 2>/dev/null | awk 'NR > 1 { sub(/.*:/, "", $9); print $9; exit }' || true)"
    code="$(sed -nE 's/.*Pair with ([0-9]{4} [0-9]{4} [0-9]{4}).*/\1/p' "$out/host.log" | head -1 | tr -d ' ')"
    [ -n "$port" ] && [ -n "$code" ] && break
    sleep 0.1
done
[ -n "$port" ] && [ -n "$code" ] || { echo "loopback: the host gave no port or code (see $out/host.log)" >&2; exit 1; }
echo "host on 127.0.0.1:$port"

# 1. pair
run_client pair 40 env "${test_env[@]}" SILL_TEST_DEVICE_DIR="$T/device" "$bin/SillMenuBar" --synthetic -SillLogFile "$out/pair.log" \
    -SillViewerNoBrowse 1 -SillConnect "127.0.0.1:$port" -SillHomeDoor paired -SillHomeCode "$code" \
    -SillViewerInputScript '1 move 0.5,0.5; 1.5 click 0.25,0.25; 2 rclick 0.75,0.75; 2.5 key 0; 3 cmd 13; 3.5 scroll 40; 4.5 wheel 3; 5 tagged 11; 5.5 resign; 6 bardrag' \
    -SillQuitAfter 20
expect "$out/host.log" 'Pairing: .* asked' "the client asked to pair"
expect "$out/pair.out" 'harness: typing the code into the home card' "the client typed the host's code"
expect "$out/pair.out" 'Viewer: Type the code .* shows\.' "the ask's line in a Mac's words"
absent "$out/pair.out" 'Point this Mac at it' "and never the iPad's"
expect "$out/host.log" 'Client hello: .*\([A-Za-z]+[0-9]+,[0-9]+\)' "a session's hello with this Mac's model"
expect "$out/pair.out" 'Viewer: device key in the test folder' "the device key in the test folder"
expect "$out/pair.out" 'Viewer: viewing ' "the session"
expect "$out/pair.out" 'Viewer: picture [0-9]+×[0-9]+ px' "the picture came"
expect "$out/pair.out" 'Viewer: viewport [0-9]+×[0-9]+ pt, scale off, [0-9]+ fps' "a viewport for the window"
expect "$out/host.log" 'Client left' "Quit ends the session"
absent "$out/pair.out" 'Viewer input script: refused' "the script ran against the test host"
count "$out/host.log" 'Test input: left mouse down' 2 "a click and the resign's press"
count "$out/host.log" 'Test input: left mouse up' 2 "both let go"
count "$out/host.log" 'Test input: right mouse down' 1 "a right click"
count "$out/host.log" 'Test input: key 0 down' 2 "A, twice"
count "$out/host.log" 'Test input: key 0 up' 2 "A up twice, the second by the keyboard going"
expect "$out/host.log" 'Test input: key 13 down \(command\)' "⌘W reaches the other Mac"
expect "$out/host.log" 'Test input: scroll' "the scrolls"
absent "$out/host.log" 'Test input: key 11 ' "a tagged key never goes"
# The move step's one move; the bar drag's press is never sent, and so neither is its drag (before, a move
# held to the picture's edge) nor its release.
count "$out/host.log" 'Test input: pointer move' 1 "a drag begun on the bar sends nothing"
# The switch is off in the test's own domain and its window is never key: no event tap, ever.
absent "$out/pair.out" 'capturing system shortcuts' "no system shortcuts captured"
if [ "$(stat -f %Lp "$T/device/device-key" 2>/dev/null)" = 600 ]; then echo "ok: the key file is 0600"
else echo "FAIL: the key file is missing or not 0600"; fail=1; fi

# 2. again, and the status menu's Disconnect: the viewer closes and nothing else shows.
run_client again 30 env "${test_env[@]}" SILL_TEST_DEVICE_DIR="$T/device" "$bin/SillMenuBar" --synthetic -SillLogFile "$out/again.log" \
    -SillViewerNoBrowse 1 -SillConnect "127.0.0.1:$port" -SillHomeDoor paired -SillViewerInputScript '1 disconnect' -SillQuitAfter 12
# The CLI's line for every ask ("Pairing: ‹device› asked; code …"): the host's own "asked to pair" line
# comes at most once a minute per address, and run 1's ask printed both.
count "$out/host.log" 'Pairing: .* asked; code' 1 "no second ask"
count "$out/host.log" 'Client hello: ' 2 "a second session"
expect "$out/again.out" 'Viewer: viewing ' "the saved Mac, by its key"
expect "$out/again.out" 'Viewer: disconnected \(the person closed the viewer\)' "the status menu's Disconnect closes the viewer"
absent "$out/again.out" 'Viewer: the session is over' "and shows no connect window for it"

# 3. self: an open door of its own, no saved Mac, any key.
run_client self 30 env "${test_env[@]}" "$bin/SillMenuBar" --synthetic -requirePairing NO -SillLogFile "$out/self.log" -SillViewerNoBrowse 1 \
    -SillHomeDoor open -SillViewerSelfConnect 1 -Sill.savedMacs '[]' -SillQuitAfter 12
expect "$out/self.out" 'This is this Mac\.' "its own host refused"
expect "$out/self.out" 'not reconnecting' "and no reconnect"
absent "$out/self.out" 'Viewer: viewing ' "never viewed"

# 4. sheet: a key the host never paired asks, the host shows its code, nobody types it; Quit with the code
# sheet open must end the run (AppKit's terminate does nothing while a window has a sheet: SillApplication).
if run_client sheet 25 env "${test_env[@]}" SILL_TEST_DEVICE_DIR="$T/device-sheet" "$bin/SillMenuBar" --synthetic \
    -SillLogFile "$out/sheet.log" -SillViewerNoBrowse 1 -SillConnect "127.0.0.1:$port" -SillHomeDoor paired \
    -Sill.savedMacs '[]' -SillQuitAfter 8; then
    echo "ok: Quit with the code sheet open ended the run"
fi
count "$out/host.log" 'Pairing: .* asked; code' 2 "the sheet run asked"
expect "$out/sheet.out" "Viewer: Quit: the connect window's sheet ended; the pairing is cancelled\." "Quit ended the sheet first"

# 5. features: the saved Mac again, driven through the viewer's own code by the input script; the host's lines
# of this run alone in host.features.log. The menus' test app starts only now (it leaves by itself after at most
# 120 s, which the runs before this one could use up), so the host is started again beside it: it takes the
# test app's pid when it starts. Its identity and trust list are in $T/host, so the saved device is still paired.
"$T/menufixture" serve "$out/fixture.log" 120 &
fixture=$!
sleep 0.5
kill -TERM "$host" 2>/dev/null; wait "$host" 2>/dev/null || true
base="$(wc -l < "$out/host.log")"
env "${test_env[@]}" SILL_TEST_REMOTE_DIR="$T/host" SILL_TEST_INPUT_LOG=1 SILL_TEST_POINTER_PATH="$T/path" \
    SILL_TEST_ASK_FROM_THIS_MAC=1 SILL_TEST_MENU_PID="$fixture" SILL_TEST_HOTKEYS=defaults \
    SILL_TEST_PASTEBOARD="$hostboard" SILL_TEST_CLIPBOARD_LOG=1 \
    "$bin/SillHost" --synthetic --pairing >> "$out/host.log" 2>&1 &
host=$!
port=""
for _ in $(seq 1 150); do
    port="$(lsof -nP -a -p "$host" -iTCP -sTCP:LISTEN 2>/dev/null | awk 'NR > 1 { sub(/.*:/, "", $9); print $9; exit }' || true)"
    [ -n "$port" ] && break
    sleep 0.1
done
[ -n "$port" ] || { echo "loopback: the host did not come back (see $out/host.log)" >&2; exit 1; }
# The clipboard's driver: once the host has the viewer's copy, the host's board gets one of its own, which the
# host sends to the viewer.
(
    for _ in $(seq 1 300); do
        tail -n +"$((base + 1))" "$out/host.log" | grep -qE 'Test clipboard: [0-9]+ bytes from ' && break
        sleep 0.1
    done
    "$T/pasteboard" read "$hostboard" > "$out/hostboard.txt" 2>/dev/null
    "$T/pasteboard" write "$hostboard" "from the host"
) &
driver=$!
# On the viewer's board before it opens: never sent (StreamClient.viewerOpened), at the first look or after.
"$T/pasteboard" write "$viewerboard" "already here"
run_client features 40 env "${test_env[@]}" SILL_TEST_DEVICE_DIR="$T/device" "$bin/SillMenuBar" --synthetic -SillLogFile "$out/features.log" \
    -SillViewerNoBrowse 1 -SillConnect "127.0.0.1:$port" -SillHomeDoor paired -SillViewerPasteboard "$viewerboard" -Sill.soundMuted 1 \
    -SillViewerInputScript '0.5 becomekey; 1 desktop; 2 aa 1.25; 3 set bitrate=25000000; 3.5 set sendAudio=1; 4 menu Probe/Set Label A; 4.5 menubar; 5 gesture missionControl; 5.5 swipe 1,0; 6 copy from the viewer; 9 becomekey; 10 hold 0; 10.5 sleepwake' \
    -SillQuitAfter 18
kill "$driver" 2>/dev/null; wait "$driver" 2>/dev/null
tail -n +"$((base + 1))" "$out/host.log" > "$out/host.features.log"
hf="$out/host.features.log"
expect "$out/features.out" 'Viewer: viewing ' "a session for the features"
expect "$out/features.out" 'Viewer: toolbar: Windows, Apps, Desktop, Text Size, Settings, Disconnect\.' "the toolbar"
atleast "$hf" 'Streaming a synthetic test pattern' 2 "the Desktop picked again"
expect "$out/features.out" 'Viewer: viewport [0-9]+×[0-9]+ pt, scale 1\.25×, [0-9]+ fps' "Aa 1.25× in the viewport"
absent "$hf" 'Viewport from .* refused' "the host took it"
expect "$hf" 'Settings from .*: bitrate' "a Settings control reached the host"
absent "$hf" 'Settings from .* refused' "and was not refused"
expect "$out/features.out" 'Viewer: menus: menufixture, [0-9]+ menus' "the test app's menus came"
expect "$hf" 'Menu from .*: menufixture › Probe › Set Label A' "the menu item chosen reached the host"
expect "$out/fixture.log" "PRESS 'Set Label A' in 'Probe'" "and the test app"
if [ "$("$T/menufixture" label "$fixture" 2>/dev/null)" = "A" ]; then echo "ok: the test app's label reads A"
else echo "FAIL: the test app's label is not A (the shell running this needs Accessibility)"; fail=1; fi
# The menu bar the viewer installs as it becomes key (a test window never is): the test app's menus (its own
# Edit among them) between Sill and Viewer, Sill's Edit out; then the bar as it was. The keyboard is the
# Windows popover's while it is open, and the picture's again once its close begins.
expect "$out/features.out" 'Viewer input script: menubar installed: Sill, menufixture, File, Edit, Probe, Viewer, Window\.' "the other Mac's menus and Viewer in the bar, Sill's Edit out"
expect "$out/features.out" 'Viewer input script: menubar removed: Sill, Edit, Window\.' "and the bar as it was"
expect "$out/features.out" 'menubar: the Windows popover open; keys taken, the key window aside: false\.' "no key taken under a popover"
expect "$out/features.out" 'menubar: the popover closing; keys taken, the key window aside: true\.' "keys taken again as its close begins"
expect "$hf" 'Gesture from .*: swipe up → Mission Control .*\(not posted: a test host\)' "the Viewer menu's Mission Control"
expect "$hf" 'Gesture from .*: swipe left → ' "a swipe on the picture"
expect "$hf" 'Clipboard: .* shares the clipboard\.' "the viewer shares the clipboard"
expect "$hf" 'Test clipboard: 15 bytes from .* set on the pasteboard' "the viewer's copy reached the host"
same "$(cat "$out/hostboard.txt" 2>/dev/null)" "from the viewer" "the host's board held the viewer's copy"
expect "$hf" 'Test clipboard: change [0-9]+ sent to 1 device' "the host's copy went to the viewer"
same "$("$T/pasteboard" read "$viewerboard")" "from the host" "the viewer's board holds the host's copy"
if "$T/pasteboard" types "$viewerboard" | grep -qx 'me.saffer.sill.clipboard'; then echo "ok: marked as this run's own"
else echo "FAIL: the viewer's board has no me.saffer.sill.clipboard"; fail=1; fi
count "$hf" 'Test clipboard: [0-9]+ bytes from ' 1 "the viewer never sends back what it wrote"
expect "$out/features.out" 'Viewer: clipboard: change [0-9]+ there as the viewer opened; never sent\.' "the clipboard as the viewer opened taken as seen"
absent "$hf" 'Test clipboard: 12 bytes from ' "what was on it then never went"
count "$out/features.out" 'Viewer: clipboard: change [0-9]+ already handled; nothing sent\.' 2 "the first becomekey and the last looked and found nothing new"
count "$hf" 'Test clipboard: change [0-9]+ sent to ' 1 "the host sent its copy to the viewer once"
expect "$hf" 'Audio: a test tone' "the host sends its sound"
expect "$out/features.out" 'audio: format .*a test tone' "the viewer takes it"
absent "$out/features.out" 'audio: engine on' "and plays nothing here, muted"
expect "$out/features.out" 'Viewer input script: asleep: in the foreground: false' "willSleep reached the client"
expect "$out/features.out" 'Viewer input script: awake: in the foreground: true' "and didWake"
expect "$out/features.out" 'Viewer: this Mac sleeps; nothing is held down on the other Mac\.' "the viewer let go as this Mac slept"
count "$hf" 'Test input: key 0 up' 1 "the key held as this Mac slept came up"

if [ "$fail" = 0 ]; then echo "loopback: all passed"; else echo "loopback: FAILED"; fi
exit "$fail"
