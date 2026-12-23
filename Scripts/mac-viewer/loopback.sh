#!/bin/bash
# TEST ONLY (docs/superpowers/plans/2026-11-05-mac-viewer-2-session.md, 2026-11-05-mac-viewer-3-toolbar-menus-
# clipboard.md): Vyu.app's client against a synthetic host on this Mac's loopback. Nothing reaches this Mac's
# keyboard, clipboard or hardware encoder, and Vyu.app is never touched:
# - both processes are test hosts (`--synthetic`, loopback only, the software encoder, no router);
# - the host posts nothing (it prints what it would post);
# - the client is the bare debug VyuMenuBar binary: its own defaults domain VyuMenuBar (deleted at the
#   end), its device key in a test folder (never a keychain), and it never browses;
# - the menus are the test app's (Scripts/menufixture.swift, VYU_TEST_MENU_PID), which never takes the front;
#   the host reads them over Accessibility, which the shell running this needs (as Scripts/menu-check does);
# - the clipboard on both sides is a named test pasteboard (Scripts/mac-viewer/pasteboard.swift reads and
#   writes them), never this Mac's clipboard;
# - the features run's client is muted (-Vyu.soundMuted 1): the host's test tone never plays here;
# - the sheet run's code sheet shows on a screen, behind every window, for a few seconds (AppKit brings a
#   window with a sheet onto a screen), never key.
# Runs:
#   1. pair: the client asks, the host's code (from its stdout) pairs it, a session streams, Quit ends it;
#   2. again: a relaunch connects to the saved Mac with the key from the test folder, with no ask, and the
#      status menu's Disconnect ends the session;
#   3. self: the client dials its own host and is refused with "This is this Mac.";
#   4. sheet: Quit while the code sheet shows ends the run;
#   5. features: the saved Mac again, driven through the viewer's own code by the input script.
# The password runs (docs/superpowers/plans/2026-11-06-password-access-and-connect-window.md, Task 9), against a
# second host with an unattended password (in a 0600 file), the one-time password fixed, a short pause and grace,
# and every guest cut off 6 s after it joins:
#   6. pwpair: the unattended password pairs a new device for good, the Mac saved once, and a session follows;
#   7. pwpause: four wrong passwords from the test client, spaced past the gate's 1, 2, 4 and 8 s, a fifth from
#      the viewer pauses password pairing, and the right one within the pause gets the Mac's pause;
#   8. guest: the one-time password, typed in lower case with a dash: a guest session, nothing saved, ended by
#      the Mac 6 s in with its words;
#   9. guestsettings: a guest's settings change refused, its kind 18 with no addresses (the test client);
#   10. oldhost: a host built from before password access answers a password `closed`: "Update Vyu on …";
#   11. otp: a third host, its one-time password not fixed, so it changes: when a guest uses it, after five wrong
#       tries (the first of them the old one), and when a device already paired types it, which stays paired.
# The Discovered tab's second source (the main window):
#   12. tailnet: canned Tailscale status (-VyuTailnetStatus, never the CLI) naming two online Macs, one of them
#       a fifth synthetic host on 127.0.0.1:7455; the client asks both and finds the one running Vyu, and the
#       host it asked logs no connection. Skipped while 127.0.0.1:7455 is busy.
# The file runs (issue #5), against a sixth host with boards of its own: a copy's files crossing between two
# Macs (kind 46), both ways, byte for byte, with a limit at each end:
#   13. files: three files and one with a space in its name from the host, two back from the viewer, each
#       byte for byte, and a 2 MB copy refused at each end in turn (the viewer's limit is 1 MB), its name
#       still arriving as text;
#   14. filesbig: 200 MB from the host through Scripts/vyurelay.py (200 Mbit/s, 20 ms each way, standing in
#       for Tailscale), byte for byte, while the picture keeps streaming;
#   15. filescancel: the same copy stopped from the viewer 4 s in, with nothing half-copied offered.
# The password runs' test client is Scripts/mac-viewer/pwclient.swift, built here with StreamProtocol's sources:
# vyuclient.py's --pair-password and --pair-one-time need a Python with TLS 1.3, which this Mac's python3
# (3.9.6, LibreSSL 2.8.3) is not. Nothing prints the password: the runs check it is in no log.
# Every run has a watchdog: a client still running long after its Quit is stopped, and fails.
#   Scripts/mac-viewer/loopback.sh    exit 0 when every expectation holds; logs in .build/mac-viewer/loopback/
set -uo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
export DEVELOPER_DIR="${DEVELOPER_DIR:-/Applications/Xcode.app/Contents/Developer}"
out="$root/.build/mac-viewer/loopback"
T="$out/t"
rm -rf "$out"; mkdir -p "$T"; chmod 700 "$T"
cd "$root"
# The password runs' test client: StreamProtocol's sources and pwclient.swift as one module, their
# `import StreamProtocol` lines dropped (as Scripts/lock-check/build.sh builds frames.swift).
build_pwclient() {
    local src="$out/pwclient-src"
    mkdir -p "$src"
    for f in Sources/StreamProtocol/*.swift; do sed '/^import StreamProtocol$/d' "$f" > "$src/$(basename "$f")"; done
    sed '/^import StreamProtocol$/d' Scripts/mac-viewer/pwclient.swift > "$src/main.swift"
    swiftc "$src"/*.swift -o "$T/pwclient"
}
{ swift build --product VyuHost && swift build --product VyuMenuBar \
    && swiftc -O Scripts/menufixture.swift -o "$T/menufixture" -framework AppKit \
    && swiftc -O Scripts/mac-viewer/pasteboard.swift -o "$T/pasteboard" -framework AppKit \
    && build_pwclient; } > "$out/build.log" 2>&1 \
    || { echo "loopback: the build failed (see $out/build.log)" >&2; exit 1; }
bin="$(swift build --show-bin-path)"
printf '0 756 474\n' > "$T/path"
# VYU_TEST_LOCK_IGNORE_MAC: this Mac's own console and screen are not read, so every host here counts as
# unlocked (SessionLock; a test host's hook, which Vyu.app ignores). Without it a run started while the
# screen is locked proves nothing: a locked Mac shows no window, pauses the clipboard, withholds the sound
# and will not show a pairing code, which is what LockPolicy is for and what Scripts/lock-check tests. On an
# unlocked Mac it changes nothing.
test_env=(VYU_TEST_LOOPBACK=1 VYU_TEST_SOFTWARE_ENCODER=1 VYU_TEST_NO_ROUTER=1 VYU_TEST_LOCK_IGNORE_MAC=1)
hostboard=io.github.cuongnq93.vyu.test.loopback.host
viewerboard=io.github.cuongnq93.vyu.test.loopback.viewer
filesboard=io.github.cuongnq93.vyu.test.loopback.files.host
fileviewerboard=io.github.cuongnq93.vyu.test.loopback.files.viewer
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
host=""; host2=""; host3=""; host4=""; host5=""; host6=""; fixture=""; relay=""
cleanup() {
    if [ -n "$host" ]; then kill -TERM "$host" 2>/dev/null; wait "$host" 2>/dev/null; fi
    if [ -n "$host2" ]; then kill -TERM "$host2" 2>/dev/null; wait "$host2" 2>/dev/null; fi
    if [ -n "$host3" ]; then kill -TERM "$host3" 2>/dev/null; wait "$host3" 2>/dev/null; fi
    if [ -n "$host4" ]; then kill -TERM "$host4" 2>/dev/null; wait "$host4" 2>/dev/null; fi
    if [ -n "$host5" ]; then kill -TERM "$host5" 2>/dev/null; wait "$host5" 2>/dev/null; fi
    if [ -n "$host6" ]; then kill -TERM "$host6" 2>/dev/null; wait "$host6" 2>/dev/null; fi
    if [ -n "$relay" ]; then kill -TERM "$relay" 2>/dev/null; wait "$relay" 2>/dev/null; fi
    "$T/pasteboard" release "$filesboard" 2>/dev/null; "$T/pasteboard" release "$fileviewerboard" 2>/dev/null
    if [ -n "$fixture" ]; then kill -TERM "$fixture" 2>/dev/null; wait "$fixture" 2>/dev/null; fi
    "$T/pasteboard" release "$hostboard" 2>/dev/null; "$T/pasteboard" release "$viewerboard" 2>/dev/null
    # The board of the runs without -VyuViewerPasteboard, whose viewer takes its change count as it opens.
    "$T/pasteboard" release io.github.cuongnq93.vyu.test.viewer 2>/dev/null
    defaults delete VyuMenuBar > /dev/null 2>&1 || true
}
trap cleanup EXIT
defaults delete VyuMenuBar > /dev/null 2>&1 || true
"$T/pasteboard" clear "$hostboard"; "$T/pasteboard" clear "$viewerboard"

# The host: pairing required at its TLS home door; an ask from this Mac itself is judged as any other.
env "${test_env[@]}" VYU_TEST_REMOTE_DIR="$T/host" VYU_TEST_INPUT_LOG=1 VYU_TEST_POINTER_PATH="$T/path" \
    VYU_TEST_ASK_FROM_THIS_MAC=1 \
    "$bin/VyuHost" --synthetic --pairing > "$out/host.log" 2>&1 &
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
run_client pair 40 env "${test_env[@]}" VYU_TEST_DEVICE_DIR="$T/device" "$bin/VyuMenuBar" --synthetic -VyuLogFile "$out/pair.log" \
    -VyuViewerNoBrowse 1 -VyuConnect "127.0.0.1:$port" -VyuHomeDoor paired -VyuHomeCode "$code" \
    -VyuViewerInputScript '1 move 0.5,0.5; 1.5 click 0.25,0.25; 2 rclick 0.75,0.75; 2.5 key 0; 3 cmd 13; 3.5 scroll 40; 4.5 wheel 3; 5 tagged 11; 5.5 resign; 6 bardrag' \
    -VyuQuitAfter 20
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
run_client again 30 env "${test_env[@]}" VYU_TEST_DEVICE_DIR="$T/device" "$bin/VyuMenuBar" --synthetic -VyuLogFile "$out/again.log" \
    -VyuViewerNoBrowse 1 -VyuConnect "127.0.0.1:$port" -VyuHomeDoor paired -VyuViewerInputScript '1 disconnect' -VyuQuitAfter 12
# The CLI's line for every ask ("Pairing: ‹device› asked; code …"): the host's own "asked to pair" line
# comes at most once a minute per address, and run 1's ask printed both.
count "$out/host.log" 'Pairing: .* asked; code' 1 "no second ask"
count "$out/host.log" 'Client hello: ' 2 "a second session"
expect "$out/again.out" 'Viewer: viewing ' "the saved Mac, by its key"
expect "$out/again.out" 'Viewer: disconnected \(the person closed the viewer\)' "the status menu's Disconnect closes the viewer"
absent "$out/again.out" 'Viewer: the session is over' "and shows no connect window for it"

# 3. self: an open door of its own, no saved Mac, any key.
run_client self 30 env "${test_env[@]}" "$bin/VyuMenuBar" --synthetic -requirePairing NO -VyuLogFile "$out/self.log" -VyuViewerNoBrowse 1 \
    -VyuHomeDoor open -VyuViewerSelfConnect 1 -Vyu.savedMacs '[]' -VyuQuitAfter 12
expect "$out/self.out" 'This is this Mac\.' "its own host refused"
expect "$out/self.out" 'not reconnecting' "and no reconnect"
absent "$out/self.out" 'Viewer: viewing ' "never viewed"

# 4. sheet: a key the host never paired asks, the host shows its code, nobody types it; Quit with the code
# sheet open must end the run (AppKit's terminate does nothing while a window has a sheet: VyuApplication).
if run_client sheet 25 env "${test_env[@]}" VYU_TEST_DEVICE_DIR="$T/device-sheet" "$bin/VyuMenuBar" --synthetic \
    -VyuLogFile "$out/sheet.log" -VyuViewerNoBrowse 1 -VyuConnect "127.0.0.1:$port" -VyuHomeDoor paired \
    -Vyu.savedMacs '[]' -VyuQuitAfter 8; then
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
env "${test_env[@]}" VYU_TEST_REMOTE_DIR="$T/host" VYU_TEST_INPUT_LOG=1 VYU_TEST_POINTER_PATH="$T/path" \
    VYU_TEST_ASK_FROM_THIS_MAC=1 VYU_TEST_MENU_PID="$fixture" VYU_TEST_HOTKEYS=defaults \
    VYU_TEST_PASTEBOARD="$hostboard" VYU_TEST_CLIPBOARD_LOG=1 \
    "$bin/VyuHost" --synthetic --pairing >> "$out/host.log" 2>&1 &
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
run_client features 40 env "${test_env[@]}" VYU_TEST_DEVICE_DIR="$T/device" "$bin/VyuMenuBar" --synthetic -VyuLogFile "$out/features.log" \
    -VyuViewerNoBrowse 1 -VyuConnect "127.0.0.1:$port" -VyuHomeDoor paired -VyuViewerPasteboard "$viewerboard" -Vyu.soundMuted 1 \
    -VyuViewerInputScript '0.5 becomekey; 1 desktop; 2 aa 1.25; 3 set bitrate=25000000; 3.5 set sendAudio=1; 3.8 chrome report; 4 menu Probe/Set Label A; 4.5 menubar; 5 gesture missionControl; 5.5 swipe 1,0; 6 copy from the viewer; 6.6 chrome off; 7.2 chrome on; 8.8 chrome report; 9 becomekey; 10 hold 0; 10.5 sleepwake' \
    -VyuQuitAfter 18
kill "$driver" 2>/dev/null; wait "$driver" 2>/dev/null
tail -n +"$((base + 1))" "$out/host.log" > "$out/host.features.log"
hf="$out/host.features.log"
expect "$out/features.out" 'Viewer: viewing ' "a session for the features"
expect "$out/features.out" 'Viewer: toolbar: Windows, Apps, Desktop, Text Size, Settings, Disconnect\.' "the toolbar"
# The window's style (ViewerChrome): full window unless turned off, the title bar gone a second after the
# session came and a press at the picture's top the picture's; switched off and on with the window open, the
# window keeping its frame and the content the title bar's 52 points; hidden again a second after.
full='style: full window; window [0-9]+×[0-9]+, content [0-9]+×[0-9]+; title bar [0-9]+ pt, hidden; a press 10 pt under the top edge lands on the picture'
count "$out/features.out" 'Viewer: full window: the picture fills the window, the toolbar shows at its top edge\.' 2 "the full-window style as the window is made, and switched on again"
count "$out/features.out" "Viewer input script: $full" 2 "the picture fills the window, its title bar hidden, before the switch and after"
count "$out/features.out" 'Viewer: toolbar and title bar above the picture\.' 1 "switched off"
expect "$out/features.out" 'Viewer input script: style: toolbar; window [0-9]+×[0-9]+, content [0-9]+×[0-9]+; title bar [0-9]+ pt, shown; a press 10 pt under the top edge lands on the title bar' "the toolbar style: the title bar shown, above the picture"
styles="$(sed -nE 's/style: full window;/style: full;/; s/.*style: (full|toolbar); window ([0-9]+)×([0-9]+), content ([0-9]+)×([0-9]+); title bar ([0-9]+) pt.*/\1 \2 \3 \4 \5 \6/p' "$out/features.out")"
same "$(echo "$styles" | awk '{ print $2 "×" $3 }' | sort -u | wc -l | tr -d ' ')" 1 "the window keeps its frame through both switches"
same "$(echo "$styles" | awk '$1 == "toolbar" { print $3 - $5 - $6 }')" 0 "in the toolbar style the content is the window less the title bar"
same "$(echo "$styles" | awk '$1 == "full" && $2 == $4 && $3 == $5 { n++ } END { print n + 0 }')" 3 "in the full-window style the content is the whole window"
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
# Edit among them) between Vyu and Viewer, Vyu's Edit out; then the bar as it was. The keyboard is the
# Windows popover's while it is open, and the picture's again once its close begins.
expect "$out/features.out" 'Viewer input script: menubar installed: Vyu, menufixture, File, Edit, Probe, Viewer, Window\.' "the other Mac's menus and Viewer in the bar, Vyu's Edit out"
expect "$out/features.out" 'Viewer input script: menubar removed: Vyu, Edit, Window\.' "and the bar as it was"
expect "$out/features.out" 'menubar: the Windows popover open; keys taken, the key window aside: false\.' "no key taken under a popover"
expect "$out/features.out" 'menubar: the popover closing; keys taken, the key window aside: true\.' "keys taken again as its close begins"
expect "$hf" 'Gesture from .*: swipe up → Mission Control .*\(not posted: a test host\)' "the Viewer menu's Mission Control"
expect "$hf" 'Gesture from .*: swipe left → ' "a swipe on the picture"
expect "$hf" 'Clipboard: .* shares the clipboard\.' "the viewer shares the clipboard"
expect "$hf" 'Test clipboard: 15 bytes from .* set on the pasteboard' "the viewer's copy reached the host"
same "$(cat "$out/hostboard.txt" 2>/dev/null)" "from the viewer" "the host's board held the viewer's copy"
expect "$hf" 'Test clipboard: change [0-9]+ sent to 1 device' "the host's copy went to the viewer"
same "$("$T/pasteboard" read "$viewerboard")" "from the host" "the viewer's board holds the host's copy"
if "$T/pasteboard" types "$viewerboard" | grep -qx 'io.github.cuongnq93.vyu.clipboard'; then echo "ok: marked as this run's own"
else echo "FAIL: the viewer's board has no io.github.cuongnq93.vyu.clipboard"; fail=1; fi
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

# The password runs (docs/superpowers/plans/2026-11-06-password-access-and-connect-window.md, Task 9): a second
# host with an unattended password, the one-time password fixed, short pauses and grace, and a guest cut
# off 6 s after it joins. The first host runs on, unchanged. A pause of 15 s, not the plan's 4: the viewer that
# types the fifth wrong password quits 5 s after it starts, and the next one must still find the pause.
# VYU_TEST_NO_SCREEN: no run here needs a real window.
printf 'Tq7-vx2Lp9zWmK\n' > "$T/pw"; chmod 600 "$T/pw"
env "${test_env[@]}" VYU_TEST_NO_SCREEN=1 VYU_TEST_REMOTE_DIR="$T/host2" VYU_TEST_ONE_TIME=K7M2X9PQ VYU_TEST_PASSWORD_PAUSE=15 \
    VYU_TEST_GUEST_GRACE=5 VYU_TEST_DISCONNECT_GUEST_AFTER=6 VYU_TEST_ASK_FROM_THIS_MAC=1 \
    "$bin/VyuHost" --synthetic --pairing --password-file "$T/pw" --one-time-password > "$out/host2.log" 2>&1 &
host2=$!
port2=""
for _ in $(seq 1 150); do
    port2="$(lsof -nP -a -p "$host2" -iTCP -sTCP:LISTEN 2>/dev/null | awk 'NR > 1 { sub(/.*:/, "", $9); print $9; exit }' || true)"
    [ -n "$port2" ] && grep -q "One-time password: " "$out/host2.log" && break
    sleep 0.1
done
[ -n "$port2" ] || { echo "loopback: the password host gave no port (see $out/host2.log)" >&2; exit 1; }
echo "password host on 127.0.0.1:$port2"
# The client's saved Macs: Vyu.savedMacs is one line of JSON, so its Macs are counted by their "macID" keys.
saved_macs() { defaults read VyuMenuBar Vyu.savedMacs 2>/dev/null | grep -o '"macID"' | wc -l | tr -d ' '; }
# -VyuHomeDoor paired pins the one saved Mac when exactly one is saved (StreamClient.connectFromLaunchArgument),
# and these runs dial a host none of them paired with: each starts with none saved, so the client asks, and
# -VyuHomePassword types the password where it would ask.
forget_saved() { defaults delete VyuMenuBar Vyu.savedMacs > /dev/null 2>&1 || true; }

# 6. pwpair: the unattended password pairs a new device for good, and a session follows.
forget_saved
saved_before="$(saved_macs)"
run_client pwpair 30 env "${test_env[@]}" VYU_TEST_DEVICE_DIR="$T/device2" "$bin/VyuMenuBar" --synthetic -VyuLogFile "$out/pwpair.log" \
    -VyuViewerNoBrowse 1 -VyuConnect "127.0.0.1:$port2" -VyuHomeDoor paired -VyuHomePassword 'Tq7-vx2Lp9zWmK' -VyuQuitAfter 10
expect "$out/pwpair.out" 'harness: typing the password instead of asking' "the client typed the password"
expect "$out/host2.log" 'Password: .* paired with the unattended password from ' "the host paired it with the password"
expect "$out/pwpair.out" 'Viewer: viewing ' "the session"
absent "$out/host2.log" 'Tq7-vx2Lp9zWmK' "the password never in the host's log"
absent "$out/pwpair.out" 'Tq7-vx2Lp9zWmK' "nor in the client's"
saved_after="$(saved_macs)"
same "$((saved_after - saved_before))" 1 "the Mac saved once"

# 7. pwpause: four wrong passwords from the test client, a fifth from the viewer pauses, the right one waits.
# Each try comes after the gate's spacing (1, 2, 4, then 8 s after a wrong one) and never meets `busy`: 2, 4 and
# 6 s between the client's, 9 s before the viewer's.
for i in 1 2 3 4; do
    "$T/pwclient" "$port2" 2 none --identity="$T/wrong" --pair-password='wrong-Password-1' > "$out/wrong$i.out" 2>&1
    expect "$out/wrong$i.out" "\"reason\": ?\"password\".*\"triesLeft\": ?$((5 - i))" "wrong password $i: $((5 - i)) left before a pause"
    sleep $((i < 4 ? i * 2 : 9))
done
forget_saved
run_client pwpause 20 env "${test_env[@]}" VYU_TEST_DEVICE_DIR="$T/device3" "$bin/VyuMenuBar" --synthetic -VyuLogFile "$out/pwpause.log" \
    -VyuViewerNoBrowse 1 -VyuConnect "127.0.0.1:$port2" -VyuHomeDoor paired -VyuHomePassword 'wrong-Password-1' -VyuQuitAfter 5
expect "$out/host2.log" 'Password: 5 wrong passwords at the home door; password pairing paused there for 15 seconds' "the fifth wrong one pauses the home door"
absent "$out/host2.log" 'wrong passwords at the remote door' "and only the home door (each door its own gate; host2 has no remote door)"
expect "$out/pwpause.out" 'pairing: failed: Too many wrong passwords\. Try again in 15 seconds\.' "the viewer says so in the Mac's words"
run_client pwpaused 20 env "${test_env[@]}" VYU_TEST_DEVICE_DIR="$T/device3" "$bin/VyuMenuBar" --synthetic -VyuLogFile "$out/pwpaused.log" \
    -VyuViewerNoBrowse 1 -VyuConnect "127.0.0.1:$port2" -VyuHomeDoor paired -VyuHomePassword 'Tq7-vx2Lp9zWmK' -VyuQuitAfter 4
expect "$out/pwpaused.out" 'pairing: failed: Too many wrong passwords\. Try again in [0-9]+ seconds?\.' "the right one within the pause, in the Mac's words"
absent "$out/pwpaused.out" 'Viewer: viewing ' "and no session"
count "$out/host2.log" 'paired with the unattended password' 1 "only run 6 paired with it"

# 8. guest: the one-time password, typed in lower case with a dash: a guest session, nothing saved, cut off at 6 s.
forget_saved
saved_before="$(saved_macs)"
run_client guest 30 env "${test_env[@]}" VYU_TEST_DEVICE_DIR="$T/device4" "$bin/VyuMenuBar" --synthetic -VyuLogFile "$out/guest.log" \
    -VyuViewerNoBrowse 1 -VyuConnect "127.0.0.1:$port2" -VyuHomeDoor paired -VyuHomePassword 'k7m2-x9pq' -VyuQuitAfter 12
expect "$out/guest.out" 'harness: typing the password instead of asking' "the guest typed the one-time password"
expect "$out/host2.log" 'Guest: .* joined with the one-time password from ' "the host let the guest in"
expect "$out/guest.out" 'Viewer: viewing ' "the guest's session"
expect "$out/host2.log" 'Guest: .* disconnected from this Mac\.' "Disconnect Guest (the test hook at 6 s)"
expect "$out/guest.out" 'ended your guest session' "the guest heard the Mac's words"
absent "$out/guest.out" 'Reconnecting to ' "and does not reconnect"
saved_after="$(saved_macs)"
same "$saved_after" "$saved_before" "a guest's Mac never saved"

# 9. guestsettings: a guest's settings change is refused (a test client is enough: the host's rule).
"$T/pwclient" "$port2" 4 desktop --identity="$T/guest2" --pair-one-time=K7M2X9PQ --set=bitrate=25000000@2 > "$out/guest2.out" 2>&1
expect "$out/guest2.out" 'PAIR ok: .* as a guest' "a second guest"
expect "$out/host2.log" 'Settings from .* refused: a guest' "a guest's settings change refused"
expect "$out/guest2.out" 'hostSettings at [0-9.]+ \(answering 1\): bitrate=15000000' "and answered with the Mac's own bitrate"
expect "$out/guest2.out" '"addresses": ?\[\]' "a guest's kind 18 has no addresses"
expect "$out/guest2.out" '"remoteAccess": ?false' "nor Remote Access"
kill -TERM "$host2" 2>/dev/null; wait "$host2" 2>/dev/null; host2=""
# Neither password in any line of these runs (the host prints the one-time password only as K7M2‑X9PQ, with its
# non-breaking hyphen: what --one-time-password is for).
cat "$out/host2.log" "$out"/wrong*.out "$out"/pwpair.* "$out"/pwpause.* "$out"/pwpaused.* "$out"/guest.* "$out/guest2.out" \
    > "$out/password-runs.txt" 2>/dev/null
absent "$out/password-runs.txt" 'Tq7-vx2Lp9zWmK|wrong-Password-1' "the passwords typed in no line of runs 6 to 9"
absent "$out/password-runs.txt" 'K7M2X9PQ|k7m2-x9pq' "nor the one-time password as typed"
# A guest's reconnect within its grace (spec §8.2, 5) is no run here: a viewer dialled by -VyuConnect has no
# automatic reconnect for a guest (an address session has no row, and a guest's kind 18 no addresses), so
# nothing would dial again through a relay. The host's half (a session within the grace admitted, one after
# it refused) is the plan's Task 5 live run and Tests/checks/guest-pass; the device's is for two real Macs.

# 10. oldhost: a Mac from before this plan answers a password `closed`: the client says to update it.
oldsrc="$T/oldhost"; mkdir -p "$oldsrc"
git archive 4796b20 | tar -x -C "$oldsrc"
# 4796b20 is Sill, before the rename: there the product is SillHost and the test hooks are SILL_TEST_*.
# Its home door is the same TLS with the same ALPNs, which is what this run is about.
old_env=(SILL_TEST_LOOPBACK=1 SILL_TEST_SOFTWARE_ENCODER=1 SILL_TEST_NO_ROUTER=1 SILL_TEST_LOCK_IGNORE_MAC=1 SILL_TEST_NO_SCREEN=1)
if ( cd "$oldsrc" && swift build --product SillHost > "$out/oldbuild.log" 2>&1 ); then
    env "${old_env[@]}" SILL_TEST_REMOTE_DIR="$T/host3" "$oldsrc/.build/debug/SillHost" --synthetic --pairing > "$out/host3.log" 2>&1 &
    host3=$!; port3=""
    for _ in $(seq 1 150); do
        port3="$(lsof -nP -a -p "$host3" -iTCP -sTCP:LISTEN 2>/dev/null | awk 'NR > 1 { sub(/.*:/, "", $9); print $9; exit }' || true)"
        [ -n "$port3" ] && break; sleep 0.1
    done
    if [ -n "$port3" ]; then
        forget_saved
        run_client oldhost 20 env "${test_env[@]}" VYU_TEST_DEVICE_DIR="$T/device5" "$bin/VyuMenuBar" --synthetic -VyuLogFile "$out/oldhost.log" \
            -VyuViewerNoBrowse 1 -VyuConnect "127.0.0.1:$port3" -VyuHomeDoor paired -VyuHomePassword 'Tq7-vx2Lp9zWmK' -VyuQuitAfter 5
        expect "$out/oldhost.out" 'pairing: failed: Update Vyu on .* to use a password\.' "an older Mac: update it"
        absent "$out/oldhost.out" 'Tq7-vx2Lp9zWmK' "the password in none of its lines"
    else
        echo "FAIL: the old host gave no port (see host3.log)"; fail=1
    fi
    kill -TERM "$host3" 2>/dev/null; wait "$host3" 2>/dev/null; host3=""
else
    echo "FAIL: the old host did not build (see oldbuild.log)"; fail=1
fi

# 11. otp: the one-time password not fixed (spec §8.2, 3: "to see it change"), on a host of its own with both
# passwords and no VYU_TEST_ONE_TIME. It prints each one-time password as Vyu.app's menu shows it (K7M2‑X9PQ, a
# non-breaking hyphen); the client types it folded, letters and digits alone, as a device folds it. No line here
# names one.
# RUN 11 BEGIN (this block and expect and absent run alone too, after `printf … > "$T/pw"`: the plan's Results)
env "${test_env[@]}" VYU_TEST_NO_SCREEN=1 VYU_TEST_REMOTE_DIR="$T/host4" \
    "$bin/VyuHost" --synthetic --pairing --password-file "$T/pw" --one-time-password > "$out/host4.log" 2>&1 &
host4=$!
# The one-time passwords the host has printed, folded, one a line in order; and a wait for the Nth.
one_times() { sed -nE 's/.*One-time password: (.*)$/\1/p' "$out/host4.log" | LC_ALL=C sed 's/[^A-Za-z0-9]//g'; }
one_time() {   # N: the Nth, once printed (3 s at most), else nothing
    local n
    for _ in $(seq 1 30); do
        n="$(one_times | sed -n "$1p")"; [ -n "$n" ] && { echo "$n"; return; }
        sleep 0.1
    done
}
differs() {    # new, old, what: a one-time password drawn again, never printed
    if [ -n "$1" ] && [ "$1" != "$2" ]; then echo "ok: $3"; else echo "FAIL: $3 (none, or the same as before)"; fail=1; fi
}
port4=""
for _ in $(seq 1 150); do
    port4="$(lsof -nP -a -p "$host4" -iTCP -sTCP:LISTEN 2>/dev/null | awk 'NR > 1 { sub(/.*:/, "", $9); print $9; exit }' || true)"
    [ -n "$port4" ] && [ -n "$(one_times)" ] && break
    sleep 0.1
done
if [ -n "$port4" ] && [ -n "$(one_times)" ]; then
    echo "one-time password host on 127.0.0.1:$port4"
    otp1="$(one_time 1)"
    # A guest with it, whose kind 21 ("show your pairing code") the Mac ignores, as a paired session's.
    "$T/pwclient" "$port4" 3 none --identity="$T/otp-guest" --device=otpguest --pair-one-time="$otp1" --pairing-wanted@1 \
        > "$out/otp-guest.out" 2>&1
    expect "$out/otp-guest.out" 'PAIR ok: .* as a guest' "a guest with the one-time password the host printed"
    expect "$out/host4.log" 'Guest: otpguest .*joined with the one-time password from .*; it changed\.' "the host's guest line"
    expect "$out/otp-guest.out" 'kind 21 at ' "the guest asked for the pairing code"
    absent "$out/host4.log" 'Pairing: .* asked to pair' "and the Mac ignored it, as a paired session's"
    otp2="$(one_time 2)"
    differs "$otp2" "$otp1" "a new one-time password once the guest used it"
    # The old one again: wrong, the first of five. K for a new one-time password is derived about 0.1 s after it is
    # drawn, and a try sooner is `busy`; a second is plenty.
    sleep 1
    "$T/pwclient" "$port4" 0 --identity="$T/otp-wrong" --pair-one-time="$otp1" > "$out/otp-old.out" 2>&1
    expect "$out/otp-old.out" '"reason": ?"password".*"triesLeft": ?4' "the old one-time password refused: 4 tries left before it changes"
    # Four more wrong ones, each after the gate's spacing (1, 2, 4, then 8 s after a wrong one): 2, 3, 5 and 9 s.
    for i in 2 3 4 5; do
        sleep $((i == 2 ? 2 : (i == 3 ? 3 : (i == 4 ? 5 : 9))))
        "$T/pwclient" "$port4" 0 --identity="$T/otp-wrong" --pair-one-time='ZZZZ-2222' > "$out/otp-wrong$i.out" 2>&1
        [ "$i" -lt 5 ] && expect "$out/otp-wrong$i.out" "\"reason\": ?\"password\".*\"triesLeft\": ?$((5 - i))" \
            "wrong one-time password $i: $((5 - i)) left before it changes"
    done
    expect "$out/otp-wrong5.out" '"message": ?"Wrong one-time password\. .* shows a new one now\.".*"triesLeft": ?0' \
        "the fifth: the Mac shows a new one"
    expect "$out/host4.log" 'Guest: the one-time password changed \(5 wrong tries\)\.' "the host says why it changed"
    otp3="$(one_time 3)"
    differs "$otp3" "$otp2" "a new one-time password after five wrong tries"
    # A device paired with the unattended password types the current one-time password: still paired, no guest.
    "$T/pwclient" "$port4" 0 --identity="$T/otp-paired" --device=otppaired --pair-password='Tq7-vx2Lp9zWmK' > "$out/otp-pair.out" 2>&1
    expect "$out/host4.log" 'Password: otppaired .*paired with the unattended password from ' "a device paired with the unattended password"
    sleep 1
    base4="$(wc -l < "$out/host4.log")"
    "$T/pwclient" "$port4" 3 none --identity="$T/otp-paired" --device=otppaired --pair-one-time="$otp3" --set=bitrate=25000000@1 \
        > "$out/otp-paired.out" 2>&1
    expect "$out/otp-paired.out" 'PAIR ok: ' "the paired device typed the one-time password"
    absent "$out/otp-paired.out" 'as a guest|"access"' "its answer a paired device's, not a guest's"
    expect "$out/host4.log" 'Guest: otppaired .*typed the one-time password from .*; it is paired already, and the password changed\.' \
        "the host keeps it paired"
    tail -n +"$((base4 + 1))" "$out/host4.log" > "$out/host4.paired.log"
    expect "$out/host4.paired.log" 'Settings from .*: bitrate' "its settings change taken, as a paired device's"
    absent "$out/host4.paired.log" 'refused: a guest' "never refused as a guest's"
    expect "$out/otp-paired.out" 'hostSettings at [0-9.]+ \(answering 1\): bitrate=25000000' "and answered with it"
    absent "$out/host4.log" 'otppaired .*\(guest\)' "no guest record of it"
    otp4="$(one_time 4)"
    differs "$otp4" "$otp3" "a new one-time password once the paired device used it"
    cat "$out/host4.log" "$out"/otp-*.out > "$out/otp-runs.txt" 2>/dev/null
    absent "$out/otp-runs.txt" 'Tq7-vx2Lp9zWmK' "the unattended password in no line of run 11"
    # Never printed, also on a failure: the check names no one-time password.
    if grep -qF -e "${otp1:-.}" -e "${otp2:-.}" -e "${otp3:-.}" -e "${otp4:-.}" "$out/otp-runs.txt"; then
        echo "FAIL: a one-time password as typed in a line of run 11"; fail=1
    else
        echo "ok: no one-time password as typed in any line of run 11"
    fi
else
    echo "FAIL: the one-time password host gave no port or one-time password (see host4.log)"; fail=1
fi
kill -TERM "$host4" 2>/dev/null; wait "$host4" 2>/dev/null; host4=""
# RUN 11 END

# RUN 12: tailnet. The main window's Discovered tab looks on this Mac's Tailscale network too: Tailscale's
# own status is read, every online Mac of it is asked whether it runs Vyu, and the ones that answer get a
# card. Nothing of Tailscale runs here: -VyuTailnetStatus hands the client canned JSON in place of the
# CLI (TEST ONLY, the bare binary alone), and its one reachable peer is a fifth synthetic host on
# 127.0.0.1:7455, the door every Mac listens on. The run is skipped when that port is busy, which it is
# while Vyu.app's own Remote Access listens here.
if lsof -nP -iTCP:7455 -sTCP:LISTEN > /dev/null 2>&1; then
    echo "skipped: run 12 (tailnet) needs 127.0.0.1:7455, which is busy"
else
    env "${test_env[@]}" VYU_TEST_REMOTE_DIR="$T/host5" \
        "$bin/VyuHost" --synthetic --pairing --remote=7455 > "$out/host5.log" 2>&1 &
    host5=$!
    for _ in $(seq 1 100); do grep -q 'Remote access: listening on port 7455' "$out/host5.log" && break; sleep 0.1; done
    cat > "$T/tailnet.json" <<'JSON'
{
  "BackendState": "Running",
  "Self": {"ID": "nSelf", "HostName": "this-mac", "DNSName": "this-mac.test.ts.net.", "OS": "macOS",
           "Online": true, "TailscaleIPs": ["100.64.0.1"]},
  "Peer": {
    "nodekey:aaa": {"ID": "nDoor", "HostName": "loopback-mac", "DNSName": "loopback-mac.test.ts.net.",
                    "OS": "macOS", "Online": true, "TailscaleIPs": ["127.0.0.1"]},
    "nodekey:bbb": {"ID": "nQuiet", "HostName": "quiet-mac", "DNSName": "quiet-mac.test.ts.net.",
                    "OS": "macOS", "Online": true, "TailscaleIPs": ["100.64.0.9"]},
    "nodekey:ccc": {"ID": "nPhone", "HostName": "a-phone", "DNSName": "a-phone.test.ts.net.", "OS": "iOS",
                    "Online": true, "TailscaleIPs": ["100.64.0.8"]},
    "nodekey:ddd": {"ID": "nOff", "HostName": "asleep-mac", "DNSName": "asleep-mac.test.ts.net.",
                    "OS": "macOS", "Online": false, "TailscaleIPs": ["100.64.0.7"]}
  }
}
JSON
    run_client tailnet 60 env "${test_env[@]}" VYU_TEST_DEVICE_DIR="$T/device" "$bin/VyuMenuBar" --synthetic \
        -VyuLogFile "$out/tailnet.log" -VyuViewerNoBrowse 1 -VyuTailnetStatus "$T/tailnet.json" \
        -VyuMainWindowAfter 1 -VyuQuitAfter 25
    expect "$out/tailnet.log" 'Tailnet: 1 of 2 Macs on your Tailscale network runs? Vyu\.' \
        "the two online Macs asked, the one running Vyu found"
    expect "$out/host5.log" 'Remote access: listening on port 7455' "the fifth host's door"
    absent "$out/host5.log" 'Client connected|Paired ' "the probe never connects, pairs or sends a thing"
    absent "$out/tailnet.log" 'a-phone|asleep-mac|this-mac' "no phone, no Mac that is offline, and never this Mac"
    kill -TERM "$host5" 2>/dev/null; wait "$host5" 2>/dev/null; host5=""
fi
# RUN 12 END

# The file runs (issue #5): a copy's files crossing between two Macs (kind 46), both ways, byte for byte, and
# a large one through a shaped relay standing in for Tailscale. A fifth host of its own, with boards of its
# own, so nothing of the runs before it is in the way; VYU_TEST_NO_SCREEN: neither needs a real window.
#   13. files: three files from the host, two back from the viewer, each byte for byte, and a copy over the
#       limit at each end refused with its reason, its name still arriving as text;
#   14. filesbig: 200 MB from the host through Scripts/vyurelay.py (shaped, with a delay), byte for byte,
#       while the picture keeps streaming.
mkdir -p "$T/files/src" "$T/files/back"
for n in 1 2 3; do
    # Each file a different size, with bytes no text could be: a byte-for-byte compare means something.
    dd if=/dev/urandom of="$T/files/src/file$n.bin" bs=1024 count=$((n * 37)) status=none
done
printf 'a name with spaces\n' > "$T/files/src/a name.txt"
dd if=/dev/urandom of="$T/files/back/back1.bin" bs=1024 count=91 status=none
printf 'from the viewer\n' > "$T/files/back/back2.txt"
dd if=/dev/urandom of="$T/files/big.bin" bs=1048576 count=2 status=none          # over the viewer's 1 MB limit
# The features run's host and the menus' test app are done with: this one takes over $T/host, where the
# device this suite paired is, so it needs no pairing of its own.
kill -TERM "$host" 2>/dev/null; wait "$host" 2>/dev/null || true; host=""
if [ -n "$fixture" ]; then kill -TERM "$fixture" 2>/dev/null; wait "$fixture" 2>/dev/null || true; fixture=""; fi
env "${test_env[@]}" VYU_TEST_NO_SCREEN=1 VYU_TEST_REMOTE_DIR="$T/host" VYU_TEST_ASK_FROM_THIS_MAC=1 \
    VYU_TEST_PASTEBOARD="$filesboard" VYU_TEST_CLIPBOARD_LOG=1 \
    "$bin/VyuHost" --synthetic --pairing --clipboard-file-limit=1073741824 > "$out/host6.log" 2>&1 &
host6=$!
port6=""
for _ in $(seq 1 150); do
    port6="$(lsof -nP -a -p "$host6" -iTCP -sTCP:LISTEN 2>/dev/null | awk 'NR > 1 { sub(/.*:/, "", $9); print $9; exit }' || true)"
    [ -n "$port6" ] && break
    sleep 0.1
done
[ -n "$port6" ] || { echo "loopback: the files host gave no port (see $out/host6.log)" >&2; exit 1; }
# By now the password runs have left several Macs saved, so `-VyuHomeDoor paired` would pin none of them
# and the client would ask: the saved Macs are forgotten and this host's code pairs it again (its trust list
# is $T/host's, which this device's key is already in, so the host shows the code and takes it at once).
code6="$(sed -nE 's/.*Pair with ([0-9]{4} [0-9]{4} [0-9]{4}).*/\1/p' "$out/host6.log" | head -1 | tr -d ' ')"
[ -n "$code6" ] || { echo "loopback: the files host gave no code (see $out/host6.log)" >&2; exit 1; }
forget_saved
echo "files host on 127.0.0.1:$port6"

# 13. files. The viewer's limit is 1 MB and the host's 1 GB (its flag, so the 200 MB of run 14 fits), so the
# smaller one counts both ways:
# the four small files cross, and the 2 MB one is refused at each end in turn, by its own limit on the
# viewer and by the viewer's announced limit on the host.
# What is on a board when the other side first subscribes is never sent (HostClipboard.startLooking,
# StreamClient.viewerOpened), so every copy here is made after the session is up.
"$T/pasteboard" clear "$fileviewerboard"; "$T/pasteboard" clear "$filesboard"
(
    sleep 2.5; "$T/pasteboard" writefiles "$filesboard" "$T/files/src/file1.bin" "$T/files/src/file2.bin" "$T/files/src/file3.bin" "$T/files/src/a name.txt"
    sleep 2;   "$T/pasteboard" readfiles "$fileviewerboard" > "$out/files-viewer-got.txt" 2>/dev/null
    sleep 0.5; "$T/pasteboard" writefiles "$fileviewerboard" "$T/files/back/back1.bin" "$T/files/back/back2.txt"
    sleep 4;   "$T/pasteboard" readfiles "$filesboard" > "$out/files-host-got.txt" 2>/dev/null
               "$T/pasteboard" writefiles "$filesboard" "$T/files/big.bin"
    sleep 2.5; "$T/pasteboard" writefiles "$fileviewerboard" "$T/files/big.bin"
) &
driver=$!
run_client files 40 env "${test_env[@]}" VYU_TEST_DEVICE_DIR="$T/device" "$bin/VyuMenuBar" --synthetic \
    -VyuLogFile "$out/files.log" -VyuViewerNoBrowse 1 -VyuConnect "127.0.0.1:$port6" -VyuHomeDoor paired \
    -VyuViewerPasteboard "$fileviewerboard" -Vyu.clipboardFileLimit 1048576 -Vyu.soundMuted 1 \
    -VyuHomeCode "$code6" \
    -VyuViewerInputScript '0.5 becomekey; 6.5 becomekey; 13 becomekey' -VyuQuitAfter 18
kill "$driver" 2>/dev/null; wait "$driver" 2>/dev/null
expect "$out/host6.log" 'Clipboard: sending 4 files .* to ' "the host sent its four files"
expect "$out/files.out" 'Viewer: Clipboard: receiving 4 files .* from ' "the viewer took them"
expect "$out/files.out" 'Viewer: Clipboard: 4 files from .* are ready to paste' "and has them whole"
same "$(wc -l < "$out/files-viewer-got.txt" | tr -d ' ')" 4 "four file URLs on the viewer's board"
viewer_ok=1
while IFS= read -r got; do
    src="$T/files/src/$(basename "$got")"
    if [ ! -f "$src" ] || ! cmp -s "$src" "$got"; then viewer_ok=0; echo "  differs: $got"; fi
done < "$out/files-viewer-got.txt"
same "$viewer_ok" 1 "every file the viewer got is the host's, byte for byte"
expect "$out/files.out" 'Viewer: Clipboard: sending 2 files .* to ' "the viewer sent two back"
expect "$out/host6.log" 'Clipboard: 2 files from .* are ready to paste' "the host has them whole"
same "$(wc -l < "$out/files-host-got.txt" | tr -d ' ')" 2 "two file URLs on the host's board"
host_ok=1
while IFS= read -r got; do
    src="$T/files/back/$(basename "$got")"
    if [ ! -f "$src" ] || ! cmp -s "$src" "$got"; then host_ok=0; echo "  differs: $got"; fi
done < "$out/files-host-got.txt"
same "$host_ok" 1 "every file the host got is the viewer's, byte for byte"
expect "$out/host6.log" 'Too large to send: 2 MB of files, and the limit with .* is 1 MB' "the host refuses a copy over the viewer's limit"
expect "$out/files.out" 'Viewer: clipboard: Too large to send: 2 MB of files, and the limit with .* is 1 MB' "and the viewer over its own"
expect "$out/host6.log" 'Test clipboard: change [0-9]+ sent to 1 device' "the name of the copy too large still went as text"
absent "$out/files.out" 'Viewer: Clipboard: receiving 1 file' "and no copy of it crossed"
expect "$out/files.out" 'Viewer: clipboard: the other Mac takes up to 1 GB of files' "the host announced its own limit (--clipboard-file-limit)"

# 14. filesbig: 200 MB from the host to the viewer through a shaped relay (200 Mbit/s, 20 ms each way), as a
# connection through Tailscale would be. The picture must keep streaming while it crosses: the host's send
# path for a copy's bytes is the sound's, never counted in `inflight`, and the copy's own window
# (ClipboardFiles.windowBytes) keeps its queue short.
dd if=/dev/urandom of="$T/files/huge.bin" bs=1048576 count=200 status=none
python3 Scripts/vyurelay.py --listen 0 --to "127.0.0.1:$port6" --delay-ms 20 --rate-mbps 200 > "$out/relay.log" 2>&1 &
relay=$!
relayport=""
for _ in $(seq 1 100); do
    relayport="$(sed -nE 's/.*listening on 127\.0\.0\.1:([0-9]+).*/\1/p' "$out/relay.log" | head -1)"
    [ -n "$relayport" ] && break
    sleep 0.1
done
if [ -z "$relayport" ]; then
    relayport="$(lsof -nP -a -p "$relay" -iTCP -sTCP:LISTEN 2>/dev/null | awk 'NR > 1 { sub(/.*:/, "", $9); print $9; exit }' || true)"
fi
if [ -z "$relayport" ]; then
    echo "FAIL: the relay gave no port (see $out/relay.log)"; fail=1
else
    echo "relay on 127.0.0.1:$relayport → 127.0.0.1:$port6"
    "$T/pasteboard" clear "$fileviewerboard"; "$T/pasteboard" clear "$filesboard"
    base6="$(wc -l < "$out/host6.log")"
    # Copied once the session is up, as in run 12: what is on the board when the viewer subscribes is
    # never sent. Read back while the client still runs, before it quits and gives the board up.
    (
        sleep 3; "$T/pasteboard" writefiles "$filesboard" "$T/files/huge.bin"
        for _ in $(seq 1 400); do
            grep -q 'is ready to paste' "$out/filesbig.out" 2>/dev/null && break
            sleep 0.25
        done
        "$T/pasteboard" readfiles "$fileviewerboard" > "$out/filesbig-got.txt" 2>/dev/null
    ) &
    bigdriver=$!
    began="$(date +%s)"
    run_client filesbig 180 env "${test_env[@]}" VYU_TEST_DEVICE_DIR="$T/device" "$bin/VyuMenuBar" --synthetic \
        -VyuLogFile "$out/filesbig.log" -VyuViewerNoBrowse 1 -VyuConnect "127.0.0.1:$relayport" -VyuHomeDoor paired \
        -VyuViewerPasteboard "$fileviewerboard" -Vyu.clipboardFileLimit 536870912 -Vyu.soundMuted 1 \
        -VyuViewerInputScript '1 desktop' -VyuQuitAfter 60
    kill "$bigdriver" 2>/dev/null; wait "$bigdriver" 2>/dev/null
    echo "filesbig: $(( $(date +%s) - began )) s"
    tail -n +"$((base6 + 1))" "$out/host6.log" > "$out/host6.big.log"
    expect "$out/host6.big.log" 'Clipboard: sending 1 file \(200 MB\) to ' "the host starts the 200 MB copy"
    expect "$out/filesbig.out" 'Viewer: Clipboard: 1 file from .* is ready to paste' "the viewer has it whole"
    big_got="$(head -1 "$out/filesbig-got.txt" 2>/dev/null || true)"
    if [ -n "$big_got" ] && cmp -s "$T/files/huge.bin" "$big_got"; then echo "ok: 200 MB byte for byte"
    else echo "FAIL: the 200 MB file differs (or never arrived)"; fail=1; fi
    # The picture kept streaming: the host's once-a-second lines while the copy crossed, each with frames out.
    sed -n "/Clipboard: sending 1 file/,/1 file sent/p" "$out/host6.big.log" > "$out/host6.during.log"
    atleast "$out/host6.during.log" '\[1s\].*enc\.out [1-9]' 3 "frames encoded in each of several seconds while it crossed"
    atleast "$out/host6.during.log" 'net\.sent [1-9]' 3 "and sent to the device"
    absent "$out/filesbig.out" 'Viewer: the session is over' "the session never dropped"

    # 15. filescancel: the same 200 MB copy again, stopped from the viewer 4 s in (the Settings popover's
    # Cancel). Nothing half-copied is offered, and the other Mac hears it and stops reading.
    "$T/pasteboard" clear "$fileviewerboard"; "$T/pasteboard" clear "$filesboard"
    base6="$(wc -l < "$out/host6.log")"
    ( sleep 3; "$T/pasteboard" writefiles "$filesboard" "$T/files/huge.bin" ) &
    canceldriver=$!
    run_client filescancel 60 env "${test_env[@]}" VYU_TEST_DEVICE_DIR="$T/device" "$bin/VyuMenuBar" --synthetic \
        -VyuLogFile "$out/filescancel.log" -VyuViewerNoBrowse 1 -VyuConnect "127.0.0.1:$relayport" -VyuHomeDoor paired \
        -VyuViewerPasteboard "$fileviewerboard" -Vyu.clipboardFileLimit 536870912 -Vyu.soundMuted 1 \
        -VyuViewerInputScript '1 desktop; 6 cancelfiles' -VyuQuitAfter 12
    kill "$canceldriver" 2>/dev/null; wait "$canceldriver" 2>/dev/null
    tail -n +"$((base6 + 1))" "$out/host6.log" > "$out/host6.cancel.log"
    expect "$out/filescancel.out" 'Viewer input script: the file copy cancelled\.' "the viewer cancelled it"
    expect "$out/filescancel.out" 'Viewer: Clipboard: the file copy with .* stopped' "and said so"
    expect "$out/host6.cancel.log" 'Clipboard: the file copy with .* stopped' "the host heard it and stopped reading"
    absent "$out/filescancel.out" 'is ready to paste' "nothing half-copied was offered"
    if "$T/pasteboard" readfiles "$fileviewerboard" > /dev/null 2>&1; then
        echo "FAIL: the cancelled copy left file URLs on the viewer's board"; fail=1
    else
        echo "ok: the cancelled copy left nothing on the viewer's board"
    fi
fi
kill -TERM "$relay" 2>/dev/null; wait "$relay" 2>/dev/null; relay=""
kill -TERM "$host6" 2>/dev/null; wait "$host6" 2>/dev/null; host6=""
# RUN 15 END

if [ "$fail" = 0 ]; then echo "loopback: all passed"; else echo "loopback: FAILED"; fi
exit "$fail"
