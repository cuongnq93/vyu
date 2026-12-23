#!/bin/bash
# TEST ONLY: the foldable emulator for the redesign's photographs: AVD vyu_fold (Pixel Fold,
# Android 15, arm64 google_apis), headless. It runs only Vyu check (io.github.cuongnq93.vyu.android.check) and a
# test VyuHost on loopback through adb reverse, as the Nokia does; never Vyu.app.
#
#   tools/emu.sh install                      emulator + system image + the AVD (nothing if all exist)
#   tools/emu.sh start                        boot headless, dismiss the keyguard, print the serial
#   tools/emu.sh posture closed|half|flat     the hinge: device_state CLOSED, HALF_OPENED, OPENED
#   tools/emu.sh orient portrait|landscape|auto   portrait = taller than wide, landscape = wider, on either display
#   tools/emu.sh pose laptop|book|cover|coverland   posture + orientation: laptop = half open, hinge across, inner
#                                             tall; book = open flat, hinge down, inner wide; cover = closed upright;
#                                             coverland = closed on its side. How later tasks get each arrangement.
#   tools/emu.sh dark on|off                  night mode
#   tools/emu.sh shot NAME                    screenshot to build/look/NAME.png
#   tools/emu.sh serial                       the running emulator's serial (error if none)
#   tools/emu.sh stop                         kill the emulator
# Run the other tools with ANDROID_SERIAL=$(tools/emu.sh serial).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
android="$(cd "$here/.." && pwd)"
source "$android/env.sh"
img="system-images;android-35;google_apis;arm64-v8a"
avd=vyu_fold
logdir="$android/build/emu"
mkdir -p "$logdir" "$android/build/look"

usage() { sed -n '2,18p' "$0"; exit 2; }

serial() {
    local s
    s="$(adb devices | awk '$1 ~ /^emulator-/ && $2 == "device" {print $1; exit}')"
    [ -n "$s" ] || { echo "FAIL: no emulator is running" >&2; return 1; }
    echo "$s"
}

have_avd() { avdmanager list avd 2>/dev/null | grep -q "Name: $avd"; }
have_pkgs() { [ -x "$ANDROID_HOME/emulator/emulator" ] && [ -d "$ANDROID_HOME/system-images/android-35/google_apis/arm64-v8a" ]; }

install() {
    if ! have_pkgs; then
        sdkmanager --install "emulator" "$img" || { yes | sdkmanager --licenses >/dev/null || true; sdkmanager --install "emulator" "$img"; }
    fi
    if ! have_avd; then
        echo no | avdmanager create avd -n "$avd" -k "$img" -d pixel_fold
    fi
    echo "installed: $avd"
}

boot_wait() {
    local s="$1"
    adb -s "$s" wait-for-device
    for _ in $(seq 1 90); do
        [ "$(adb -s "$s" shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && return 0
        sleep 2
    done
    return 1
}

start() {
    if s="$(serial 2>/dev/null)"; then echo "$s"; return 0; fi
    local gpu
    for gpu in swiftshader_indirect host; do
        nohup emulator -avd "$avd" -no-window -no-audio -no-boot-anim -no-snapshot-save -gpu "$gpu" > "$logdir/emulator.log" 2>&1 &
        local pid=$!
        for _ in $(seq 1 90); do
            sleep 2
            if s="$(serial 2>/dev/null)"; then break; fi
            kill -0 "$pid" 2>/dev/null || break
        done
        if s="$(serial 2>/dev/null)" && boot_wait "$s"; then
            adb -s "$s" shell settings put secure lockscreen.disabled 1
            adb -s "$s" shell wm dismiss-keyguard || true
            adb -s "$s" shell settings put secure immersive_mode_confirmations confirmed || true
            echo "gpu: $gpu" >&2
            echo "$s"
            return 0
        fi
        kill "$pid" 2>/dev/null || true
        sleep 2
    done
    echo "FAIL: the emulator did not boot; see $logdir/emulator.log" >&2
    return 1
}

posture() {
    local s want line id
    s="$(serial)"
    case "${1:-}" in
        closed) want=CLOSED ;;
        half) want=HALF ;;
        flat) want=OPEN ;;
        *) usage ;;
    esac
    # print-states lines: "DeviceState{identifier=N, name='CLOSED', ...}"; the open-flat one is named
    # OPEN (not HALF_OPEN); match whole words so OPEN does not take HALF_OPEN.
    line="$(adb -s "$s" shell cmd device_state print-states | tr -d '\r' | grep -E "name='[A-Z_]*${want}[A-Z_]*'" | grep -v -E "name='(HALF_OPEN|HALF_OPENED)'" | head -1 || true)"
    if [ "$want" = HALF ]; then
        line="$(adb -s "$s" shell cmd device_state print-states | tr -d '\r' | grep -E "name='[A-Z_]*HALF[A-Z_]*'" | head -1 || true)"
    fi
    id="$(printf '%s' "$line" | sed -n 's/.*identifier=\([0-9]*\).*/\1/p')"
    [ -n "$id" ] || { echo "FAIL: no device state for $want:"; adb -s "$s" shell cmd device_state print-states; return 1; }
    echo "posture $1: $line"
    adb -s "$s" shell cmd device_state state "$id"
    sleep 2
}

# orient portrait|landscape|auto: portrait makes the display that is on taller than wide, landscape
# wider than tall, whatever its natural pose is (the Pixel Fold's inner display is natively wide,
# 2208x1840, its outer one tall): the natural size is `wm size`'s, user_rotation 0 or 1 follows.
orient() {
    local s w h want rot
    s="$(serial)"
    case "${1:-}" in
        auto) adb -s "$s" shell settings put system accelerometer_rotation 1; sleep 1; return ;;
        portrait | landscape) want="$1" ;;
        *) usage ;;
    esac
    read -r w h <<< "$(adb -s "$s" shell wm size | tr -d '\r' | grep -i 'physical size' | grep -o '[0-9]*x[0-9]*' | tr x ' ')"
    [ -n "${w:-}" ] || { echo "FAIL: could not read wm size"; return 1; }
    if [ "$want" = portrait ]; then
        if [ "$h" -ge "$w" ]; then rot=0; else rot=1; fi
    else
        if [ "$w" -gt "$h" ]; then rot=0; else rot=1; fi
    fi
    adb -s "$s" shell settings put system accelerometer_rotation 0
    adb -s "$s" shell settings put system user_rotation "$rot"
    echo "orient $want: display ${w}x${h} natural, user_rotation $rot"
    sleep 1
}

# pose laptop|book|cover|coverland: a posture and an orientation together.
pose() {
    case "${1:-}" in
        laptop) posture half; orient portrait ;;      # inner display tall, the hinge across the screen
        book) posture flat; orient landscape ;;       # inner display wide, the hinge down the screen
        cover) posture closed; orient portrait ;;     # outer display upright
        coverland) posture closed; orient landscape ;; # outer display on its side
        *) usage ;;
    esac
}

case "${1:-}" in
    install) install ;;
    start) have_pkgs && have_avd || { echo "FAIL: run tools/emu.sh install first" >&2; exit 1; }; start ;;
    posture) posture "${2:-}" ;;
    orient) orient "${2:-}" ;;
    pose) pose "${2:-}" ;;
    dark)
        case "${2:-}" in on) m=yes ;; off) m=no ;; *) usage ;; esac
        adb -s "$(serial)" shell cmd uimode night "$m" ;;
    shot)
        case "${2:-}" in "" | *[!A-Za-z0-9_-]*) echo "usage: NAME may hold only letters, digits, - and _"; exit 2 ;; esac
        s="$(serial)"
        # Two physical displays (inner, outer): photograph the one that is on, by its id (a bare
        # screencap prints a warning into the PNG and takes the first).
        id="$(adb -s "$s" shell dumpsys display | grep 'DisplayDeviceInfo{' | grep -E 'state ON,' | grep -o 'uniqueId="local:[0-9]*"' | head -1 | grep -o '[0-9][0-9]*' || true)"
        adb -s "$s" exec-out screencap -p ${id:+-d "$id"} > "$android/build/look/$2.png"
        echo "shot: $android/build/look/$2.png" ;;
    serial) serial ;;
    stop) adb -s "$(serial)" emu kill ;;
    *) usage ;;
esac
