#!/bin/bash
# TEST ONLY: Sill check (the app built with -Psill.testHooks=true, application ID
# app.sill.android.check) on the Android device attached over USB, against a test SillHost on this
# Mac reached through adb reverse (the device's 127.0.0.1:PORT is the Mac's). It pairs with the code
# the host prints, then checks what plans 2 and 3 built, step by step. Sill check's data is cleared first;
# no other app on the device is touched. The host is lib/testhost.sh's: --synthetic, loopback only,
# the software encoder, its input logged and never posted; never Sill.app.
#   AndroidClient/tools/device-check.sh      (ANDROID_SERIAL picks the device when several are attached)
# Screenshots go to AndroidClient/build/device-check/. It refuses to run while the device is locked
# (SKIP, exit 2) and never tries to unlock it; it taps, swipes, types and photographs only while Sill
# check owns the focused window (lib/device.sh), and Sill check is stopped however it ends.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
android="$(cd "$here/.." && pwd)"
root="$(cd "$android/.." && pwd)"
source "$android/env.sh"
app=app.sill.android.check
activity="$app/app.sill.android.MainActivity"
shots="$android/build/device-check"
mkdir -p "$shots"
# device_ready, require_focus and app_nodes: look.sh's guards.
source "$here/lib/device.sh"
work="$(mktemp -d "${TMPDIR:-/tmp}/sill-device.XXXXXX")"
host_pid=""
proxy_pid=""
reversed=""
cleanup() {
    for p in $reversed; do adb reverse --remove "tcp:$p" >/dev/null 2>&1 || true; done
    if [ -n "$host_pid" ]; then kill "$host_pid" 2>/dev/null || true; fi
    if [ -n "$proxy_pid" ]; then kill "$proxy_pid" 2>/dev/null || true; fi
    # Sill check would otherwise keep dialling a host that is gone.
    adb shell am force-stop "$app" >/dev/null 2>&1 || true
    rm -rf "$work"
}
trap cleanup EXIT

device_ready
echo "device: $(adb get-serialno)"
echo "Building SillHost and Sill check…"
(cd "$root" && swift build -c release --product SillHost > "$work/build.log" 2>&1) || { cat "$work/build.log"; exit 1; }
(cd "$android" && ./gradlew -q :app:assembleDebug -Psill.testHooks=true)
adb install -r "$android/app/build/outputs/apk/debug/app-debug.apk" >/dev/null
adb shell pm clear "$app" >/dev/null
source "$here/lib/testhost.sh"

# reverse PORT [MAC_PORT]: the device's 127.0.0.1:PORT reaches the Mac's 127.0.0.1:MAC_PORT (PORT by default).
reverse() {
    adb reverse "tcp:$1" "tcp:${2:-$1}" >/dev/null
    case " $reversed " in *" $1 "*) ;; *) reversed="$reversed $1" ;; esac
}

applog() { adb logcat -d -s Sill:I; }

# wait_log PATTERN SECONDS [COUNT]: the app logs PATTERN COUNT times (1 by default) within SECONDS, else fail.
wait_log() {
    local count="${3:-1}"
    for _ in $(seq 1 $(($2 * 2))); do
        if [ "$(applog | grep -c -- "$1" || true)" -ge "$count" ]; then
            echo "  ok: the app logged \"$1\""
            return 0
        fi
        sleep 0.5
    done
    echo "FAIL: the app did not log \"$1\" (${count}×) within $2 s"
    applog | tail -40
    exit 1
}

# wait_for FILE PATTERN SECONDS WORDS: a line of a test host's log matches PATTERN within SECONDS, else fail.
wait_for() {
    for _ in $(seq 1 $(($3 * 2))); do
        if grep -q -- "$2" "$1"; then echo "  ok: $4"; return 0; fi
        sleep 0.5
    done
    echo "FAIL: $4 (no \"$2\" in $1 within $3 s)"
    tail -30 "$1"
    exit 1
}

# wait_quietly PATTERN SECONDS: like wait_log, but says nothing and returns 1 when the pattern never comes.
wait_quietly() {
    for _ in $(seq 1 $(($2 * 2))); do
        if applog | grep -q -- "$1"; then return 0; fi
        sleep 0.5
    done
    return 1
}

shot() {
    require_focus
    adb exec-out screencap -p $(screen_args) > "$shots/$1.png"
    echo "  shot: $shots/$1.png"
}

# tap_xy X Y, swipe X1 Y1 X2 Y2 MS, type_text TEXT, key KEYCODE: input to the device, each only while
# Sill check owns the focused window.
tap_xy() { require_focus; adb shell input tap "$1" "$2"; }
swipe() { require_focus; adb shell input swipe "$@"; }
type_text() { require_focus; adb shell input text "$1"; }
key() { require_focus; adb shell input keyevent "$1"; }

# wait_hold: Sill check logged that window commands are held (every launch against a test host waits for it).
wait_hold() { wait_log "test hooks: window picks, window commands and launches are held" 10; }

# absent FILE PATTERN WHAT: FILE has no line with PATTERN, else print them and fail.
absent() {
    if grep -q -- "$2" "$1"; then
        echo "FAIL: $3"; grep -- "$2" "$1"; exit 1
    fi
    echo "  ok: $3"
}

# relaunch [EXTRA…]: Sill check started afresh against the ui host (paired in step 7), window
# commands held (the test host acts on them for real), with these extras; waits for the session.
relaunch() {
    adb shell am force-stop "$app"
    adb logcat -c
    adb shell am start -n "$activity" --es sillConnect "127.0.0.1:$home_port" --es sillCode "$code" --ez sillHoldCommands true --es sillOrient portrait "$@" >/dev/null
    wait_hold
    wait_log "session: connected to" 30
    sleep 3
}

# ui_bounds TEXT: "left top right bottom" of the first element of Sill check's on the screen whose
# text, or content description (a window's lights, the trackpad), starts with TEXT, any case
# (app_nodes: uiautomator's dump to the terminal, no file on the device); nothing when none. TEXT may
# give the English and the Vietnamese words as "English|Tiếng Việt": Sill check follows the device's
# language, and the Nokia's is Vietnamese (res/values-vi).
ui_bounds() {
    local nodes alt found a
    nodes="$(app_nodes)"
    IFS='|' read -r -a alt <<< "$1"
    for a in "${alt[@]}"; do
        found="$(printf '%s\n' "$nodes" | grep -i -m1 -F -e "text=\"$a" -e "content-desc=\"$a" \
            | grep -o 'bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' | grep -o '[0-9][0-9]*' | tr '\n' ' ' || true)"
        if [ -n "$found" ]; then echo "$found"; return 0; fi
    done
}

# tap_text TEXT: a tap in the middle of the first element whose text or content description starts with TEXT, else fail.
tap_text() {
    local b
    read -r -a b <<< "$(ui_bounds "$1")"
    [ "${#b[@]}" -eq 4 ] || { echo "FAIL: nothing on the screen reads \"$1\""; exit 1; }
    tap_xy $(((b[0] + b[2]) / 2)) $(((b[1] + b[3]) / 2))
}

# tap_exact TEXT: a tap on the one element whose text or content description is exactly TEXT, which may give
# the English and the Vietnamese words as "English|Tiếng Việt"; fails unless exactly one element matches (a
# dialog's title "Pair with …?" never answers to its button "Pair": tap_text's prefix match would).
tap_exact() {
    local nodes alt a n found="" hits=0
    nodes="$(app_nodes)"
    IFS='|' read -r -a alt <<< "$1"
    for a in "${alt[@]}"; do
        n="$(printf '%s\n' "$nodes" | grep -c -F -e "text=\"$a\"" -e "content-desc=\"$a\"" || true)"
        if [ "$n" -gt 0 ]; then
            hits=$((hits + n))
            found="$(printf '%s\n' "$nodes" | grep -m1 -F -e "text=\"$a\"" -e "content-desc=\"$a\"" \
                | grep -o 'bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' | grep -o '[0-9][0-9]*' | tr '\n' ' ')"
        fi
    done
    [ "$hits" -eq 1 ] || { echo "FAIL: $hits elements read exactly \"$1\" (one wanted)"; exit 1; }
    local b
    read -r -a b <<< "$found"
    tap_xy $(((b[0] + b[2]) / 2)) $(((b[1] + b[3]) / 2))
}

# tap_below TEXT PIXELS: a tap PIXELS under the first element whose text starts with TEXT; 1 when none.
tap_below() {
    local b
    read -r -a b <<< "$(ui_bounds "$1")"
    [ "${#b[@]}" -eq 4 ] || return 1
    tap_xy $(((b[0] + b[2]) / 2)) $((b[3] + $2))
}

# logged NAME: the centres the phone arrangement logged for NAME (buttons or caps), "x,y" each in screen pixels.
logged() { applog | grep -o "phone: $1 at [0-9, ]*" | tail -1 | sed "s/phone: $1 at //" || true; }

# tap_at X,Y: a tap at a point as the app logs it.
tap_at() { tap_xy "${1%,*}" "${1#*,}"; }

# count FILE PATTERN: how many lines of FILE hold PATTERN.
count() { grep -c -- "$2" "$1" || true; }

# picture_lit NAME: the screen (saved as NAME.png beside the others) shows a picture where the app last
# logged it, not black: the mean brightness of a grid of points inside it, read from a raw screencap.
picture_lit() {
    local px py pw ph
    read -r px py pw ph <<< "$(applog | grep -o 'stream: picture on screen at [0-9]*,[0-9]* [0-9]*x[0-9]*' | tail -1 | sed 's/.* at //; s/[,x]/ /g')"
    [ -n "${ph:-}" ] || { echo "FAIL: the app logged no picture position"; exit 1; }
    shot "$1"
    adb exec-out screencap $(screen_args) > "$work/screen.raw"
    python3 -I - "$work/screen.raw" "$px" "$py" "$pw" "$ph" <<'PY' || { echo "FAIL: the picture is black after the change (at $px,$py ${pw}x$ph)"; exit 1; }
import struct, sys
raw = open(sys.argv[1], "rb").read()
w, h = struct.unpack("<II", raw[:8])
head = len(raw) - w * h * 4  # 12 bytes, or 16 with the colour space (Android 9 and later)
x0, y0, pw, ph = (int(v) for v in sys.argv[2:6])
levels = []
for i in range(1, 10):
    for j in range(1, 10):
        x, y = x0 + pw * i // 10, y0 + ph * j // 10
        if 0 <= x < w and 0 <= y < h:
            r, g, b = raw[head + (y * w + x) * 4: head + (y * w + x) * 4 + 3]
            levels.append((r + g + b) / 3)
mean = sum(levels) / max(len(levels), 1)
print(f"  ok: the picture shows (mean level {mean:.0f} of 255 over {len(levels)} points)" if mean > 20 else f"  mean level {mean:.0f}")
sys.exit(0 if mean > 20 else 1)
PY
}

# one_codec WHAT: the app configured its decoder once since the launch: WHAT kept the codec running.
one_codec() {
    local n
    n="$(applog | grep -c 'video: configured' || true)"
    [ "$n" -eq 1 ] || { echo "FAIL: $1 configured the decoder again ($n configurations)"; applog | grep 'video: configured'; exit 1; }
    echo "  ok: $1 kept the decoder (one configuration)"
}

echo "1. Pairing by address, then the session"
device_ready # again: the build took a while
start_host home
reverse "$home_port"
adb logcat -c
adb shell am start -n "$activity" --es sillConnect "127.0.0.1:$home_port" --es sillCode "$code" --ez sillHoldCommands true --es sillOrient portrait >/dev/null
wait_hold
wait_log "pairing: card for" 30
wait_log "pairing: paired with" 30
wait_log "session: connected to" 20
check "$work/home.log" "Client connected" "the host served the session"
sleep 2
shot 1-stream

echo "2. The picture"
wait_log "video: configured 1512x948" 20
wait_log "frames rendered" 20
wait_log "stream: picture on screen at" 10
sleep 3
shot 2-picture
echo "3. Touch and typing"
read -r px py pw ph <<< "$(applog | grep -o 'stream: picture on screen at [0-9]*,[0-9]* [0-9]*x[0-9]*' | tail -1 | sed 's/.* at //; s/[,x]/ /g')"
[ -n "${ph:-}" ] || { echo "FAIL: the app logged no picture position"; exit 1; }
cx=$((px + pw / 2))
cy=$((py + ph / 2))
tap_xy "$cx" "$cy"
sleep 1
check "$work/home.log" "Test input: left mouse down" "a tap clicked"
swipe "$((cx - pw / 4))" "$cy" "$((cx + pw / 4))" "$cy" 500
sleep 1
check "$work/home.log" "Test input: left mouse drag" "a swipe dragged"
swipe "$cx" "$cy" "$cx" "$cy" 900
sleep 1
check "$work/home.log" "Test input: right mouse down" "a press held still right-clicked"
type_text sill
sleep 1
check "$work/home.log" "Test input: key" "typed text reached the Mac"
shot 3-input
echo "4. Away and back: the session closes in the background and comes back in front"
key KEYCODE_HOME
wait_log "lifecycle: in the background" 10
sleep 1
check "$work/home.log" "Client left" "the host saw the session close"
adb shell am start -n "$activity" --es sillOrient portrait >/dev/null
wait_log "lifecycle: in front again" 10
wait_log "session: connected to" 30 2
sleep 3
shot 4-back

echo "5. The host restarts: the app dials again by itself"
old_port="$home_port"
stop_host
wait_log "reconnect: dial 1" 15 2
HOST_DIR="$work/home" start_host home2
reverse "$old_port" "$home_port"
wait_log "session: connected to" 60 3
check "$work/home2.log" "Client connected" "the restarted host served the session"
shot 5-reconnected

echo "6. The rows: the test host listed on this network, tapped (only when the device shares this Mac's Wi-Fi)"
stop_host
export SILL_TEST_SERVICE_TYPE=_silltest._tcp
HOST_DIR="$work/home" start_host rows
unset SILL_TEST_SERVICE_TYPE
reverse "$home_port"
# The host listens on 127.0.0.1 alone, so its own registration is on lo0 alone (dns-sd -L says
# "interface 1", 2026-10-26) and no device sees it. dns-sd registers a stand-in on every interface
# for the rest of this step: the test type (never _sill._tcp), the host's port, and its own TXT
# record (p, and r, so the row reads Paired). The device dials the row at 127.0.0.1 (sillDialLoopback),
# which adb reverse takes to the host. The tag stays in $work: it is never printed.
for _ in $(seq 1 20); do
    if grep -q 'Test service registered as' "$work/rows.log"; then break; fi
    sleep 0.25
done
service="$(sed -n 's/.*Test service registered as "\([^"]*\)".*/\1/p' "$work/rows.log" | head -1)"
[ -n "$service" ] || { echo "FAIL: the test host did not register its test type"; cat "$work/rows.log"; exit 1; }
dns-sd -L "$service" _silltest._tcp local > "$work/lookup.txt" 2>&1 &
lookup_pid=$!
sleep 2
kill "$lookup_pid" 2>/dev/null || true
tag="$(grep -o 'r=[A-Za-z0-9_-]*' "$work/lookup.txt" | head -1 | cut -c3- || true)"
[ -n "$tag" ] || { echo "FAIL: no recognition tag in the test host's TXT record"; exit 1; }
dns-sd -R "Sill test LAN" _silltest._tcp local "$home_port" p=1 "r=$tag" > "$work/proxy.log" 2>&1 &
proxy_pid=$!
adb shell am force-stop "$app"
adb logcat -c
adb shell am start -n "$activity" --es sillServiceType _silltest._tcp --ez sillDialLoopback true --es sillTapRow "'Sill test'" --ez sillHoldCommands true --es sillOrient portrait >/dev/null
wait_hold
if wait_quietly "found Sill test LAN" 20; then
    echo "  ok: the app listed the test host"
    applog | grep -E '(nsd|mdns): found Sill test LAN' | sed 's/^/    /' || true
    wait_log "session: dialing" 10
    wait_log "session: connected to" 30
    shot 6-row
else
    echo "  SKIP: no row in 20 s (is the device on this Mac's Wi-Fi?); the rows were not checked on the device"
fi
kill "$proxy_pid" 2>/dev/null || true
proxy_pid=""
echo "7. Settings: the panel opens, and Standard reaches the Mac"
stop_host
start_host ui
reverse "$home_port"
adb shell pm clear "$app" >/dev/null
adb logcat -c
adb shell am start -n "$activity" --es sillConnect "127.0.0.1:$home_port" --es sillCode "$code" --ez sillHoldCommands true --es sillOpen settings --es sillOrient portrait >/dev/null
wait_hold
wait_log "pairing: paired with" 60
wait_log "session: connected to" 30
sleep 3
shot 7-settings
if [ -z "$(ui_bounds "Standard|Tiêu chuẩn")" ]; then
    # A phone's panel is shorter than the Settings: Resolution sits under Quality's seven rows.
    read -r sw sh <<< "$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1 | tr x ' ')"
    swipe $((sw / 2)) $((sh * 5 / 6)) $((sw / 2)) $((sh / 2)) 300
    sleep 1
fi
tap_text "Standard|Tiêu chuẩn"
sleep 2
check "$work/ui.log" "Settings from .*Retina → points" "Standard reached the Mac"
shot 7-standard

echo "8. The Apps drawer: a tap on an app is held, nothing sent"
relaunch --es sillOpen apps
shot 8-apps
tap_below "Open now|Đang mở" 60 || tap_below "All apps|Tất cả ứng dụng" 60 || { echo "FAIL: no app list on the screen"; exit 1; }
wait_log "held: " 5
echo "  $(applog | grep -o 'held: .*' | tail -1)"
absent "$work/ui.log" "Selecting window\|Window [0-9]* [a-zA-Z]*: \(done\|refused\)\|Launch failed" "the host acted on nothing for the app tap"

echo "9. A window's lights: a tap on one is held, nothing sent"
if grep 'Catalog → ' "$work/ui.log" | tail -1 | grep -q ': 0 windows'; then
    echo "  SKIP: this Mac lists no window, so there is no thumbnail to hold"
else
    relaunch --es sillOpen lights
    shot 9-lights
    # The lights' symbols are for the eye; TalkBack and uiautomator read their labels (Task 6).
    tap_text "Minimize window|Thu nhỏ cửa sổ"
    wait_log "held: window" 5
    absent "$work/ui.log" "Selecting window\|Window [0-9]* [a-zA-Z]*: \(done\|refused\)\|Launch failed" "the host acted on nothing for the light tap"
fi

echo "10. Aa: a slide from the button across the stops to 1.5×"
relaunch --es sillOrient portrait --es sillOpen aa
shot 10-aa
# The hook's stops (open from the start) log where each one is; their spacing is the distance a finger
# travels from the button for one detent (AaButton). The slide itself starts on a fresh screen, as a
# finger's would: the hook's ruler is a state of its own.
wait_log "aa: stops at" 5
read -r s0 s1 _ <<< "$(applog | grep -o 'aa: stops at [0-9 ]*' | tail -1 | sed 's/aa: stops at //')"
[ -n "${s1:-}" ] || { echo "FAIL: the app logged no stops for the Aa ruler"; exit 1; }
spacing=$((s1 - s0))
[ "$spacing" -gt 0 ] || { echo "FAIL: the Aa stops' spacing reads $spacing px"; exit 1; }
echo "  the stops are $spacing px apart"
relaunch --es sillOrient portrait
aa="$(logged buttons | cut -d' ' -f2)"
[ -n "$aa" ] || { echo "FAIL: the app logged no row 1 (is the phone arrangement on screen?)"; exit 1; }
# The scale starts at 1×; 1.5× is two stops on (0.5, 0.75, 1, 1.25, 1.5): two spacings and a third of one
# more, so the finger ends between the stop and the next.
swipe "${aa%,*}" "${aa#*,}" $((${aa%,*} + 2 * spacing + spacing / 3)) "${aa#*,}" 600
wait_log "scale 1.5" 5

echo "11. The Mac's pointer over the picture"
relaunch --es sillOrient portrait
shot 11-pointer

echo "12. The phone held upright: a latched ⌘ on a key, then the trackpad"
read -r -a caps <<< "$(logged caps)"
[ "${#caps[@]}" -eq 6 ] || { echo "FAIL: the app logged no key row (is the phone arrangement on screen?)"; exit 1; }
tap_at "${caps[4]}"
sleep 0.5
tap_at "${caps[1]}"
sleep 1
check "$work/ui.log" "Test input: key 48 down (command)" "cmd then tab sent ⌘Tab"
read -r tx ty tw th <<< "$(applog | grep -o 'phone: trackpad at [0-9]*,[0-9]* [0-9]*x[0-9]*' | tail -1 | sed 's/.* at //; s/[,x]/ /g')"
[ -n "${th:-}" ] || { echo "FAIL: the app logged no trackpad"; exit 1; }
moves="$(count "$work/ui.log" "Test input: pointer move")"
swipe $((tx + tw / 4)) $((ty + th / 2)) $((tx + tw / 2)) $((ty + th / 2)) 500
sleep 1
[ "$(count "$work/ui.log" "Test input: pointer move")" -gt "$moves" ] || { echo "FAIL: a stroke on the trackpad moved nothing"; exit 1; }
echo "  ok: a stroke on the trackpad moved the Mac's pointer"
shot 12-trackpad
clicks="$(count "$work/ui.log" "Test input: left mouse down (none)")"
tap_xy $((tx + tw / 2)) $((ty + th / 2))
sleep 1
[ "$(count "$work/ui.log" "Test input: left mouse down (none)")" -gt "$clicks" ] || { echo "FAIL: a tap on the trackpad clicked nothing, or with a modifier still held"; exit 1; }
echo "  ok: a tap on the trackpad clicked, the latch spent"

echo "13. The four arrangements"
relaunch --es sillOrient portrait
wait_log "layout: CoverPortrait" 5
shot 13-phone
relaunch --es sillOrient landscape
wait_log "layout: CoverLandscape" 5
shot 13-landscape
relaunch --es sillOrient portrait --es sillLayout laptop
wait_log "layout: Laptop(" 5
shot 13-laptop
relaunch --es sillOrient portrait --es sillLayout book
wait_log "layout: Book(" 5
shot 13-book
echo "   A turn mid-session, then a fold: the picture stays (one SurfaceView for the session)"
relaunch --es sillOrient portrait --ei sillTurnAfterMs 4000
wait_log "hook: turn to landscape" 10
wait_log "layout: CoverLandscape" 5
sleep 1.5
one_codec "the turn"
picture_lit 13-turned
relaunch --es sillOrient portrait --es sillLayout laptop --es sillLayoutAfter book --ei sillLayoutAfterMs 4000
wait_log "hook: layout to book" 10
wait_log "layout: Book(" 5
sleep 1.5
one_codec "the fold"
picture_lit 13-folded
echo "14. The deck: typing on the Mac keyboard, and ⌘ twice to lock it"
relaunch --es sillOrient portrait --es sillLayout laptop
wait_log "layout: Laptop(" 5
wait_log "deck: keys" 5
deck_xy() { applog | grep -o 'deck: keys .*' | tail -1 | tr ' ' '\n' | grep "^$1@" | head -1 | sed 's/.*@//'; }
for k in h i s lcommand; do
    [ -n "$(deck_xy "$k")" ] || { echo "FAIL: the app logged no deck key $k"; exit 1; }
done
shot 14-deck
tap_at "$(deck_xy h)"
sleep 0.4
tap_at "$(deck_xy i)"
sleep 1
# The host logs macOS virtual key codes: h is 4, i is 34, s is 1, ⌘ is 55.
check "$work/ui.log" "Test input: key 4 down (none)" "h reached the Mac as key 4"
check "$work/ui.log" "Test input: key 34 down (none)" "i reached the Mac as key 34"
# Two quick taps on ⌘ (inside the 300 ms the latch allows) lock it. Each `input` call is its own process
# and can take longer than that on a slow machine, so a double tap that came too slowly (latched, then
# let go) is tried again: s then sends ⌘S with the lock held, and a second s shows it still is.
cmd="$(deck_xy lcommand)"
require_focus
locked=0
for _ in 1 2 3 4; do
    adb shell "input tap ${cmd%,*} ${cmd#*,}; input tap ${cmd%,*} ${cmd#*,}"
    sleep 0.6
    before="$(count "$work/ui.log" "Test input: key 1 down (command)")"
    tap_at "$(deck_xy s)"
    sleep 0.8
    if [ "$(count "$work/ui.log" "Test input: key 1 down (command)")" -gt "$before" ]; then locked=1; break; fi
    echo "  (the double tap came too slowly; trying again)"
done
[ "$locked" = 1 ] || { echo "FAIL: ⌘ was never locked by two quick taps"; grep "Test input: key" "$work/ui.log" | tail -12; exit 1; }
before="$(count "$work/ui.log" "Test input: key 1 down (command)")"
tap_at "$(deck_xy s)"
sleep 1
after="$(count "$work/ui.log" "Test input: key 1 down (command)")"
[ $((after - before)) -eq 1 ] || { echo "FAIL: the lock did not hold for the second s"; grep "Test input: key" "$work/ui.log" | tail -12; exit 1; }
check "$work/ui.log" "Test input: key 55 flags changed (command)" "⌘'s own key (55) went down around s"
echo "  ok: ⌘S twice with ⌘ locked"
shot 14-deck-typed
echo "15. A password through adb reverse: paired for good; then the one-time password: a guest, saved nowhere"
stop_host
printf 'Harbor-Lamp-7-Quiet\n' > "$work/pw.txt"; chmod 600 "$work/pw.txt"
start_host pw --remote --password-file "$work/pw.txt" --one-time-password
reverse "$home_port"
adb shell pm clear "$app" >/dev/null
adb logcat -c
adb shell am start -n "$activity" --ez sillHoldCommands true --es sillOrient portrait --es sillAddMac "127.0.0.1:$home_port" --es sillPassword 'Harbor-Lamp-7-Quiet' >/dev/null
wait_for "$work/pw.log" 'paired with the unattended password' 30 "paired with the unattended password"
wait_for "$work/pw.log" 'Client connected' 15 "the session after the password"
if applog | grep -q 'pairing: K made in'; then echo "  K: $(applog | grep -o 'K made in [0-9]* ms' | tail -1)"; fi
if applog | grep -q 'Harbor'; then echo "FAIL: the password reached the log"; exit 1; fi
otp="$(one_time_password pw)"
adb shell pm clear "$app" >/dev/null
adb logcat -c
adb shell am start -n "$activity" --ez sillHoldCommands true --es sillOrient portrait --es sillAddMac "127.0.0.1:$home_port" --es sillPassword "$otp" >/dev/null
wait_for "$work/pw.log" 'joined with the one-time password' 30 "let in as a guest"
if applog | grep -q "$otp"; then echo "FAIL: the one-time password reached the log"; exit 1; fi
if adb shell run-as "$app" ls files 2>/dev/null | grep -q saved-macs.json; then
    adb shell run-as "$app" cat files/saved-macs.json | grep -q '"macs":\[\]' || { echo "FAIL: a guest was saved"; exit 1; }
fi
echo "  ok: the guest was saved nowhere"
echo "16. A sill://pair link from another app: a confirmation, nothing dialed until Pair"
stop_host
start_host link --remote
reverse "$remote_port"
adb shell pm clear "$app" >/dev/null
adb logcat -c
view_link() { adb shell am start -n "$activity" -a android.intent.action.VIEW -d "'$link'" --es sillServiceType _silltest._tcp --ez sillHoldCommands true --es sillOrient portrait >/dev/null; }
view_link
wait_log "link: offered for" 15
sleep 2
shot 15-link-confirm
absent "$work/link.log" "Client connected" "the link dialed nothing by itself"
absent "$work/link.log" "Remote client connected" "the link reached the host's door no more than that"
if applog | grep -q 'sill://'; then echo "FAIL: the link reached the log"; exit 1; fi
echo "  ok: nothing of the link in the log"
view_link   # again, while the dialog shows: onNewIntent, replacing the offer
wait_log "link: offered for" 15 2
sleep 2
absent "$work/link.log" "Client connected" "a second link dialed nothing either"
if applog | grep -q 'pairing: by link'; then echo "FAIL: the link began pairing before Pair"; exit 1; fi
absent "$work/link.log" "Paired" "the host paired nothing before Pair"
absent "$work/link.log" "Pairing: a wrong code" "the host saw no pairing try before Pair"
tap_exact "Pair|Ghép đôi"
wait_log "pairing: paired with" 30
wait_log "session: connected to" 30
check "$work/link.log" "Client connected" "the host saw a connection only after Pair"
adb shell am force-stop "$app"
echo "All device checks passed."
