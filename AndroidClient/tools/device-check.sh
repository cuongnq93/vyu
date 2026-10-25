#!/bin/bash
# TEST ONLY: Sill check (the app built with -Psill.testHooks=true, application ID
# app.sill.android.check) on the Android device attached over USB, against a test SillHost on this
# Mac reached through adb reverse (the device's 127.0.0.1:PORT is the Mac's). It pairs with the code
# the host prints, then checks what plan 2 built, step by step. Sill check's data is cleared first;
# no other app on the device is touched. The host is lib/testhost.sh's: --synthetic, loopback only,
# the software encoder, its input logged and never posted; never Sill.app.
#   AndroidClient/tools/device-check.sh      (ANDROID_SERIAL picks the device when several are attached)
# Screenshots go to AndroidClient/build/device-check/.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
android="$(cd "$here/.." && pwd)"
root="$(cd "$android/.." && pwd)"
source "$android/env.sh"
app=app.sill.android.check
activity="$app/app.sill.android.MainActivity"
shots="$android/build/device-check"
mkdir -p "$shots"
work="$(mktemp -d "${TMPDIR:-/tmp}/sill-device.XXXXXX")"
host_pid=""
reversed=""
cleanup() {
    for p in $reversed; do adb reverse --remove "tcp:$p" >/dev/null 2>&1 || true; done
    if [ -n "$host_pid" ]; then kill "$host_pid" 2>/dev/null || true; fi
    rm -rf "$work"
}
trap cleanup EXIT

adb get-state >/dev/null 2>&1 || { echo "FAIL: no Android device (adb devices -l)"; exit 1; }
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

# wait_quietly PATTERN SECONDS: like wait_log, but says nothing and returns 1 when the pattern never comes.
wait_quietly() {
    for _ in $(seq 1 $(($2 * 2))); do
        if applog | grep -q -- "$1"; then return 0; fi
        sleep 0.5
    done
    return 1
}

shot() {
    adb exec-out screencap -p > "$shots/$1.png"
    echo "  shot: $shots/$1.png"
}

echo "1. Pairing by address, then the session"
start_host home
reverse "$home_port"
adb logcat -c
adb shell am start -n "$activity" --es sillConnect "127.0.0.1:$home_port" --es sillCode "$code" >/dev/null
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
adb shell input tap "$cx" "$cy"
sleep 1
check "$work/home.log" "Test input: left mouse down" "a tap clicked"
adb shell input swipe "$((cx - pw / 4))" "$cy" "$((cx + pw / 4))" "$cy" 500
sleep 1
check "$work/home.log" "Test input: left mouse drag" "a swipe dragged"
adb shell input swipe "$cx" "$cy" "$cx" "$cy" 900
sleep 1
check "$work/home.log" "Test input: right mouse down" "a press held still right-clicked"
adb shell input text sill
sleep 1
check "$work/home.log" "Test input: key" "typed text reached the Mac"
shot 3-input
echo "4. Away and back: the session closes in the background and comes back in front"
adb shell input keyevent KEYCODE_HOME
wait_log "lifecycle: in the background" 10
sleep 1
check "$work/home.log" "Client left" "the host saw the session close"
adb shell am start -n "$activity" >/dev/null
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

echo "6. The rows: the test host on this network, tapped (only when the device shares this Mac's Wi-Fi)"
stop_host
export SILL_TEST_SERVICE_TYPE=_silltest._tcp
HOST_DIR="$work/home" start_host rows
unset SILL_TEST_SERVICE_TYPE
reverse "$home_port"
adb shell am force-stop "$app"
adb logcat -c
adb shell am start -n "$activity" --es sillServiceType _silltest._tcp --ez sillDialLoopback true --es sillTapRow "'Sill test'" >/dev/null
if wait_quietly "nsd: found Sill test" 20; then
    echo "  ok: the app listed the test host"
    wait_log "session: dialing" 10
    wait_log "session: connected to" 30
    shot 6-row
else
    echo "  SKIP: no row in 20 s (is the device on this Mac's Wi-Fi?); the rows were not checked on the device"
fi
echo "All device checks passed."
