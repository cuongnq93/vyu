# The Android device's guards, shared by look.sh and device-check.sh. TEST ONLY.
# The caller sets $app (Vyu check's application ID, io.github.cuongnq93.vyu.android.check) before sourcing.
#
# Nothing here unlocks the device or touches another app: a check runs only while the device is
# unlocked, and taps, swipes, typing and screenshots only while Vyu check owns the focused window.

# device_ready: the device is attached and unlocked; the screen is woken, never unlocked. A locked
# device is a SKIP (exit 2); a device whose lock cannot be read, a FAIL.
device_ready() {
    if [ -z "${ANDROID_SERIAL:-}" ]; then
        local devs
        devs="$(adb devices | awk 'NR>1 && $2=="device" {print $1}')"
        if [ "$(printf '%s\n' "$devs" | grep -c .)" -ge 2 ]; then
            echo "set ANDROID_SERIAL to one of: $(echo $devs)"
            exit 2
        fi
    fi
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

# require_focus: Vyu check owns the focused window, else nothing is tapped, typed or photographed:
# a SKIP (exit 2) when the device locked meanwhile, else a FAIL (exit 1).
require_focus() {
    local focus hash owner keyguard
    focus="$(adb shell 'dumpsys window | grep mCurrentFocus' || true)"
    case "$focus" in
        *"$app/"*) return 0 ;;
    esac
    # A popup of Vyu check's own (the window lights) has no component name, only a localized title:
    # decide by the owner of the focused window, the `package=` its block in `dumpsys window windows`
    # names. A system window (the shade, a dialog) or another app's overlay names another package.
    hash="$(printf '%s' "$focus" | sed -n 's/.*Window{\([0-9a-f]*\) u0 .*/\1/p')"
    if [ -n "$hash" ]; then
        owner="$(adb shell dumpsys window windows | awk -v h="$hash" '
            /^ *Window #[0-9]+ Window\{/ { inblock = index($0, "{" h " ") > 0; next }
            inblock && /package=/ { match($0, /package=[^ ]*/); print substr($0, RSTART + 8, RLENGTH - 8); exit }')"
        [ "$owner" = "$app" ] && return 0
    fi
    keyguard="$(adb shell 'dumpsys window | grep -o isKeyguardShowing=[a-z]*' || true)"
    case "$keyguard" in
        *isKeyguardShowing=true*) echo "SKIP: the device locked; nothing more is tapped or photographed (unlock it, then run this again)"; exit 2 ;;
    esac
    echo "FAIL: $app does not have the focus, so nothing is tapped, typed or photographed (${focus:-no focused window})"
    exit 1
}

# app_nodes: the nodes of the screen's uiautomator dump that are Vyu check's, one per line (the dump
# goes to the terminal, no file on the device). Every other app's and the system's are left out.
app_nodes() {
    adb exec-out uiautomator dump /dev/tty 2>/dev/null | tr '>' '\n' | grep -F "package=\"$app\"" || true
}

# screen_args: the screencap option naming the display that is on, for a device with two physical
# displays (a foldable's inner and outer); nothing for a device with one (a bare screencap is then right).
screen_args() {
    local info id
    info="$(adb shell dumpsys display | grep 'DisplayDeviceInfo{' || true)"
    [ "$(printf '%s\n' "$info" | grep -c .)" -ge 2 ] || return 0
    id="$(printf '%s\n' "$info" | grep -E 'state ON,' | grep -o 'uniqueId="local:[0-9]*"' | head -1 | grep -o '[0-9][0-9]*' || true)"
    [ -z "$id" ] || echo "-d $id"
}
