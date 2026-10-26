#!/bin/bash
# TEST ONLY: puts Sill check (the -Psill.testHooks=true build, app.sill.android.check) on the Android
# device attached over USB into one state and photographs it, for a plan's device steps. Sill check's
# data is cleared, it pairs by address with the code a test SillHost prints (lib/testhost.sh:
# --synthetic, loopback only, the software encoder, its input logged and never posted; never
# Sill.app), reached through adb reverse, waits for the session and 3 s more, and the screen goes to
# AndroidClient/build/look/NAME.png. No other app on the device is touched.
#
#   tools/look.sh NAME [--no-connect] [--keep] [extra…]
#       extra         more `am start` extras, e.g. --es sillOpen settings; a value with a space
#                     needs inner quotes (--es sillTapRow "'Sill test'"): adb shell splits it again
#       --no-connect  no host, no session: the connect screen
#       --keep        leave the host and Sill check running, for the commands below
#   tools/look.sh shoot NAME   the screenshot alone
#   tools/look.sh tap TEXT     tap the middle of the first thing on screen whose text is TEXT
#   tools/look.sh stop         end what --keep left: the host, the adb reverse, Sill check
#
# Every launch passes --ez sillHoldCommands true (window picks, window buttons and app launches are
# logged and never sent: the synthetic host would carry them out on this Mac's real windows) and
# browses the test type _silltest._tcp, so the Sill.app on this Mac is never listed and no test can
# tap it. It refuses to run while the device is locked, and never tries to unlock it.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
android="$(cd "$here/.." && pwd)"
root="$(cd "$android/.." && pwd)"
source "$android/env.sh"
app=app.sill.android.check
activity="$app/app.sill.android.MainActivity"
shots="$android/build/look"
kept="$shots/kept.env"
mkdir -p "$shots"

usage() {
    echo "usage: tools/look.sh NAME [--no-connect] [--keep] [extra…] | shoot NAME | tap TEXT | stop"
    exit 2
}

# The device is attached and unlocked; the screen is woken (never unlocked).
device_ready() {
    adb get-state >/dev/null 2>&1 || { echo "FAIL: no Android device (adb devices -l)"; exit 1; }
    adb shell input keyevent KEYCODE_WAKEUP
    local keyguard
    keyguard="$(adb shell 'dumpsys window | grep -o isKeyguardShowing=[a-z]*' || true)"
    case "$keyguard" in
        *isKeyguardShowing=true*) echo "SKIP: the device is locked; unlock it, then run this again"; exit 2 ;;
        *isKeyguardShowing=false*) ;;
        *) echo "FAIL: could not tell whether the device is locked"; exit 1 ;;
    esac
}

# NAME is a file name under build/look: letters, digits, - and _ only.
valid_name() {
    case "$1" in
        "" | *[!A-Za-z0-9_-]*) echo "usage: NAME may hold only letters, digits, - and _"; exit 2 ;;
    esac
}

# Only Sill check is ever photographed or tapped: its window must have the focus.
require_focus() {
    local focus hash owner
    focus="$(adb shell 'dumpsys window | grep mCurrentFocus' || true)"
    case "$focus" in
        *"$app/"*) return 0 ;;
    esac
    # A popup of Sill check's own (the window lights) has no component name, only a localized title:
    # decide by the owner of the focused window, the `package=` its block in `dumpsys window windows`
    # names. A system window (the shade, a dialog) or another app's overlay names another package.
    hash="$(printf '%s' "$focus" | sed -n 's/.*Window{\([0-9a-f]*\) u0 .*/\1/p')"
    if [ -n "$hash" ]; then
        owner="$(adb shell dumpsys window windows | awk -v h="$hash" '
            /^ *Window #[0-9]+ Window\{/ { inblock = index($0, "{" h " ") > 0; next }
            inblock && /package=/ { match($0, /package=[^ ]*/); print substr($0, RSTART + 8, RLENGTH - 8); exit }')"
        [ "$owner" = "$app" ] && return 0
    fi
    echo "FAIL: $app does not have the focus, so nothing is photographed or tapped (${focus:-no focused window})"
    exit 1
}

# Is pid $1 the test host this script started?
is_test_host() {
    local cmd
    cmd="$(ps -p "$1" -o command= 2>/dev/null || true)"
    case "$cmd" in *SillHost*--synthetic*) return 0 ;; *) return 1 ;; esac
}

shoot() {
    require_focus
    adb exec-out screencap -p > "$shots/$1.png"
    echo "shot: $shots/$1.png"
}

# logged PATTERN: Sill check has logged PATTERN since the log was last cleared.
logged() { [ "$(adb logcat -d -s Sill:I | grep -c -- "$1" || true)" -ge 1 ]; }

# tap TEXT: the middle of the first element whose text (or content description) is exactly TEXT,
# from a uiautomator dump of the screen.
tap() {
    local out bounds x1 y1 x2 y2
    require_focus
    out="$(adb shell uiautomator dump /sdcard/sill-look.xml 2>&1 || true)"
    bounds="$(adb exec-out cat /sdcard/sill-look.xml 2>/dev/null | tr '>' '\n' | grep -F "package=\"$app\"" | grep -F -e "text=\"$1\"" -e "content-desc=\"$1\"" | grep -o 'bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' | head -1 || true)"
    adb shell rm -f /sdcard/sill-look.xml
    [ -n "$bounds" ] || { echo "FAIL: nothing on screen reads \"$1\" ($out)"; exit 1; }
    read -r x1 y1 x2 y2 <<< "$(echo "$bounds" | grep -o '[0-9][0-9]*' | tr '\n' ' ')"
    adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2))
    echo "tapped \"$1\" at $(((x1 + x2) / 2)),$(((y1 + y2) / 2))"
}

# A warning when the host an earlier --keep left has gone (shoot and tap would show a dead session).
check_kept() {
    [ -f "$kept" ] || return 0
    local host_pid="" home_port="" work=""
    source "$kept"
    if [ -n "$host_pid" ] && ! is_test_host "$host_pid"; then
        echo "WARNING: the host --keep left (pid $host_pid) is gone"
    fi
}

# What an earlier --keep left, from kept.env: the host stopped, its reverse removed, Sill check stopped.
end_kept() {
    [ -f "$kept" ] || return 0
    local host_pid="" home_port="" work=""
    source "$kept"
    if [ -n "$home_port" ]; then adb reverse --remove "tcp:$home_port" >/dev/null 2>&1 || true; fi
    if [ -n "$host_pid" ]; then
        if is_test_host "$host_pid"; then kill "$host_pid" 2>/dev/null || true; else echo "note: pid $host_pid is not a test host any more; not killed"; fi
    fi
    adb shell am force-stop "$app" >/dev/null 2>&1 || true
    if [ -n "$work" ]; then rm -rf "$work"; fi
    rm -f "$kept"
}

case "${1:-}" in
    "" | -*) usage ;;
    shoot) [ -n "${2:-}" ] || usage; valid_name "$2"; device_ready; check_kept; shoot "$2"; exit 0 ;;
    tap) [ -n "${2:-}" ] || usage; device_ready; check_kept; tap "$2"; exit 0 ;;
    stop) end_kept; echo "stopped"; exit 0 ;;
esac

name="$1"
valid_name "$name"
shift
connect=1
keep=0
extras=()
for a in "$@"; do
    case "$a" in
        --no-connect) connect=0 ;;
        --keep) keep=1 ;;
        *) extras+=("$a") ;;
    esac
done
device_ready
end_kept

work="$(mktemp -d "${TMPDIR:-/tmp}/sill-look.XXXXXX")"
host_pid=""
home_port=""
kept_now=0
cleanup() {
    [ "$kept_now" = 1 ] && return 0
    if [ -n "$home_port" ]; then adb reverse --remove "tcp:$home_port" >/dev/null 2>&1 || true; fi
    if [ -n "$host_pid" ]; then kill "$host_pid" 2>/dev/null || true; fi
    adb shell am force-stop "$app" >/dev/null 2>&1 || true
    rm -rf "$work"
}
trap cleanup EXIT

if [ "$connect" = 1 ]; then
    echo "Building SillHost and Sill check…"
    (cd "$root" && swift build -c release --product SillHost > "$work/build.log" 2>&1) || { cat "$work/build.log"; exit 1; }
else
    echo "Building Sill check…"
fi
(cd "$android" && ./gradlew -q :app:assembleDebug -Psill.testHooks=true)
adb install -r "$android/app/build/outputs/apk/debug/app-debug.apk" >/dev/null
adb shell pm clear "$app" >/dev/null
launch=(adb shell am start -n "$activity" --es sillServiceType _silltest._tcp --ez sillHoldCommands true)
if [ "$connect" = 1 ]; then
    source "$here/lib/testhost.sh"
    start_host look
    adb reverse "tcp:$home_port" "tcp:$home_port" >/dev/null
    launch+=(--es sillConnect "127.0.0.1:$home_port" --es sillCode "$code")
fi
adb logcat -c
"${launch[@]}" ${extras[@]+"${extras[@]}"} >/dev/null
if [ "$connect" = 1 ]; then
    for _ in $(seq 1 60); do
        if logged "session: connected to"; then break; fi
        sleep 0.5
    done
    if ! logged "session: connected to"; then
        echo "FAIL: no session in 30 s"
        adb logcat -d -s Sill:I | tail -30
        echo "--- $work/look.log"
        tail -30 "$work/look.log"
        exit 1
    fi
fi
sleep 3
shoot "$name"
if [ "$keep" = 1 ]; then
    printf 'host_pid=%q\nhome_port=%q\nwork=%q\n' "$host_pid" "$home_port" "$work" > "$kept"
    kept_now=1
    if [ "$connect" = 1 ]; then
        echo "kept: the host's home door $home_port, its log $work/look.log; tools/look.sh stop ends it"
    else
        echo "kept: Sill check on its connect screen; tools/look.sh stop ends it"
    fi
fi
