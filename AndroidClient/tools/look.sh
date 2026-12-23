#!/bin/bash
# TEST ONLY: puts Vyu check (the -Pvyu.testHooks=true build, io.github.cuongnq93.vyu.android.check) on the Android
# device attached over USB into one state and photographs it, for a plan's device steps. Vyu check's
# data is cleared, it pairs by address with the code a test VyuHost prints (lib/testhost.sh:
# --synthetic, loopback only, the software encoder, its input logged and never posted; never
# Vyu.app), reached through adb reverse, waits for the session and 3 s more, and the screen goes to
# AndroidClient/build/look/NAME.png. No other app on the device is touched.
#
#   tools/look.sh NAME [--no-connect] [--keep] [extra…]
#       extra         more `am start` extras, e.g. --es vyuOpen settings; a value with a space
#                     needs inner quotes (--es vyuTapRow "'Vyu test'"): adb shell splits it again
#       --no-connect  no host, no session: the connect screen
#       --keep        leave the host and Vyu check running, for the commands below
#       --paired      keep the pairing across runs (for a Mac that locks while nobody is there, whose test
#                     host then refuses every pairing ask): the host's identity and trust list live in
#                     build/look/paired-host (0700, git-ignored), Vyu check's data is NOT cleared, and the
#                     device reaches the host at 127.0.0.1:47711 (adb reverse to the host's port) every
#                     time, so the saved Mac is found by that address and dialled pinned, no ask. The first
#                     --paired run pairs as usual (the Mac unlocked); later ones connect while it is locked.
#                     Delete build/look/paired-host and clear Vyu check's data to start over.
#                 LOOK_HOST_FLAGS="--remote" in the environment starts the host with those flags too (the
#                 remote door, whose port gets an adb reverse of its own, the same port on the device, so
#                 kind 18's 127.0.0.1 address reaches it; --keep keeps that reverse with the host's)
#   tools/look.sh shoot NAME   the screenshot alone
#   tools/look.sh tap TEXT     tap the middle of the first thing on screen whose text is TEXT
#   tools/look.sh stop         end what --keep left: the host, the adb reverse, Vyu check
#
# Every launch passes --ez vyuHoldCommands true (window picks, window buttons and app launches are
# logged and never sent: the synthetic host would carry them out on this Mac's real windows) and
# browses the test type _vyutest._tcp, so the Vyu.app on this Mac is never listed and no test can
# tap it. It refuses to run while the device is locked, and never tries to unlock it.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
android="$(cd "$here/.." && pwd)"
root="$(cd "$android/.." && pwd)"
source "$android/env.sh"
app=io.github.cuongnq93.vyu.check
activity="$app/io.github.cuongnq93.vyu.android.MainActivity"
shots="$android/build/look"
kept="$shots/kept.env"
paired=0
paired_port=47711
paired_dir="$shots/paired-host"
mkdir -p "$shots"
# device_ready, require_focus (only Vyu check is ever photographed or tapped) and app_nodes.
source "$here/lib/device.sh"

usage() {
    echo "usage: tools/look.sh NAME [--no-connect] [--keep] [--paired] [extra…] | shoot NAME | tap TEXT | stop"
    exit 2
}

# NAME is a file name under build/look: letters, digits, - and _ only.
valid_name() {
    case "$1" in
        "" | *[!A-Za-z0-9_-]*) echo "usage: NAME may hold only letters, digits, - and _"; exit 2 ;;
    esac
}

# Is pid $1 the test host this script started?
is_test_host() {
    local cmd
    cmd="$(ps -p "$1" -o command= 2>/dev/null || true)"
    case "$cmd" in *VyuHost*--synthetic*) return 0 ;; *) return 1 ;; esac
}

shoot() {
    require_focus
    adb exec-out screencap -p $(screen_args) > "$shots/$1.png"
    echo "shot: $shots/$1.png"
}

# logged PATTERN: Vyu check has logged PATTERN since the log was last cleared.
logged() { [ "$(adb logcat -d -s Vyu:I | grep -c -- "$1" || true)" -ge 1 ]; }

# tap TEXT: the middle of the first element of Vyu check's whose text (or content description) is
# exactly TEXT, from a uiautomator dump of the screen.
tap() {
    local bounds x1 y1 x2 y2
    require_focus
    bounds="$(app_nodes | grep -F -e "text=\"$1\"" -e "content-desc=\"$1\"" | grep -o 'bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' | head -1 || true)"
    [ -n "$bounds" ] || { echo "FAIL: nothing on screen reads \"$1\""; exit 1; }
    read -r x1 y1 x2 y2 <<< "$(echo "$bounds" | grep -o '[0-9][0-9]*' | tr '\n' ' ')"
    adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2))
    echo "tapped \"$1\" at $(((x1 + x2) / 2)),$(((y1 + y2) / 2))"
}

# A warning when the host an earlier --keep left has gone (shoot and tap would show a dead session).
check_kept() {
    [ -f "$kept" ] || return 0
    local host_pid="" home_port="" remote_port="" work=""
    source "$kept"
    if [ -n "$host_pid" ] && ! is_test_host "$host_pid"; then
        echo "WARNING: the host --keep left (pid $host_pid) is gone"
    fi
}

# What an earlier --keep left, from kept.env: the host stopped, its reverse removed, Vyu check stopped.
end_kept() {
    [ -f "$kept" ] || return 0
    local host_pid="" home_port="" remote_port="" work=""
    source "$kept"
    if [ -n "$home_port" ]; then adb reverse --remove "tcp:$home_port" >/dev/null 2>&1 || true; fi
    if [ -n "$remote_port" ]; then adb reverse --remove "tcp:$remote_port" >/dev/null 2>&1 || true; fi
    adb reverse --remove "tcp:$paired_port" >/dev/null 2>&1 || true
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
        --paired) paired=1 ;;
        *) extras+=("$a") ;;
    esac
done
device_ready
echo "device: $(adb get-serialno)"
end_kept

work="$(mktemp -d "${TMPDIR:-/tmp}/vyu-look.XXXXXX")"
host_pid=""
home_port=""
remote_port=""
kept_now=0
cleanup() {
    [ "$kept_now" = 1 ] && return 0
    if [ -n "$home_port" ]; then adb reverse --remove "tcp:$home_port" >/dev/null 2>&1 || true; fi
    if [ -n "$remote_port" ]; then adb reverse --remove "tcp:$remote_port" >/dev/null 2>&1 || true; fi
    if [ "$paired" = 1 ]; then adb reverse --remove "tcp:$paired_port" >/dev/null 2>&1 || true; fi
    if [ -n "$host_pid" ]; then kill "$host_pid" 2>/dev/null || true; fi
    adb shell am force-stop "$app" >/dev/null 2>&1 || true
    rm -rf "$work"
}
trap cleanup EXIT

if [ "$connect" = 1 ]; then
    echo "Building VyuHost and Vyu check…"
    (cd "$root" && swift build -c release --product VyuHost > "$work/build.log" 2>&1) || { cat "$work/build.log"; exit 1; }
else
    echo "Building Vyu check…"
fi
(cd "$android" && ./gradlew -q :app:assembleDebug -Pvyu.testHooks=true)
adb install -r "$android/app/build/outputs/apk/debug/app-debug.apk" >/dev/null
if [ "$paired" = 1 ]; then echo "paired: Vyu check's data kept"; else adb shell pm clear "$app" >/dev/null; fi
launch=(adb shell am start -n "$activity" --es vyuServiceType _vyutest._tcp --ez vyuHoldCommands true)
if [ "$connect" = 1 ]; then
    source "$here/lib/testhost.sh"
    if [ "$paired" = 1 ]; then
        mkdir -p -m 700 "$paired_dir"
        chmod 700 "$paired_dir"
        # shellcheck disable=SC2086 # LOOK_HOST_FLAGS is a list of flags
        HOST_DIR="$paired_dir" start_host look ${LOOK_HOST_FLAGS:-}
        adb reverse "tcp:$paired_port" "tcp:$home_port" >/dev/null
        launch+=(--es vyuConnect "127.0.0.1:$paired_port" --es vyuCode "$code")
    else
        # shellcheck disable=SC2086 # LOOK_HOST_FLAGS is a list of flags
        start_host look ${LOOK_HOST_FLAGS:-}
        adb reverse "tcp:$home_port" "tcp:$home_port" >/dev/null
        launch+=(--es vyuConnect "127.0.0.1:$home_port" --es vyuCode "$code")
    fi
    # The remote door, at its own port on the device too: kind 18 names it at 127.0.0.1.
    if [ -n "$remote_port" ]; then adb reverse "tcp:$remote_port" "tcp:$remote_port" >/dev/null; fi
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
        adb logcat -d -s Vyu:I | tail -30
        echo "--- $work/look.log"
        tail -30 "$work/look.log"
        exit 1
    fi
fi
sleep 3
shoot "$name"
if [ "$keep" = 1 ]; then
    printf 'host_pid=%q\nhome_port=%q\nremote_port=%q\nwork=%q\n' "$host_pid" "$home_port" "$remote_port" "$work" > "$kept"
    kept_now=1
    if [ "$connect" = 1 ]; then
        echo "kept: the host's home door $home_port${remote_port:+, remote door $remote_port}, its log $work/look.log; tools/look.sh stop ends it"
    else
        echo "kept: Vyu check on its connect screen; tools/look.sh stop ends it"
    fi
fi
