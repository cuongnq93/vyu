#!/bin/bash
# TEST ONLY: photographs the redesign's artboards (the design brief's §11.1) on the foldable emulator
# (tools/emu.sh) with Sill check (app.sill.android.check), against a test SillHost (lib/testhost.sh:
# --synthetic, loopback only, the software encoder, its input logged and never posted; never
# Sill.app). Each board puts the emulator in its pose, starts Sill check through tools/look.sh (every
# launch passes --ez sillHoldCommands true: window picks, window lights and app launches are logged
# and never sent) and copies the photograph to AndroidClient/build/artboards/NAME-THEME.png (git-ignored).
#
#   tools/artboards.sh [--theme light|dark|both] [NAME…]
#       --theme   dark (the default): every board in the dark theme; light: the boards marked ☀ in the
#                 light theme; both: both. The system theme is never touched: sillTheme forces one.
#       NAME      only these boards (L1 … V1, below); none: all of them.
#
#   L1 ☀ Desktop streaming            L8  the gallery's Keyboard section (modifier states, caps, a key pressed)
#   L2   the gallery's Sill bar       L9  the system keyboard over the deck (🌐 tapped)
#   L3   fn held (F1–F12)             L10 the host gone: reconnecting, the deck dimmed
#   L4   Aa's stops                   L11 ☀ the connect screen
#   L5   Apps open, "te" typed        L12 the connect screen, the address field focused
#   L6   Settings                     L13 pairing, the number pad on the deck
#   L7   a window's lights
#   B1 ☀ book, stream   B2 the Mac's keyboard anchored   B3 Settings   B4 connect   B5 pairing
#   C1 ☀ cover upright, stream   C2 the system keyboard   C3 cover on its side   C4 connect   C5 pairing   C6 Settings
#   V1   Vietnamese: L1, L6, L11 and L13 again, with the Vietnamese strings (the app's locale, then reset)
#
# Not here, and why. L2 as the brief draws it (a window streaming, the second one marked): a window pick
# is held (never sent) so the test host cannot be made to stream one; the gallery's Sill bar marks the
# second window as watched instead, and L2 stays on the user's list for the real Mac. U1–U3: the
# emulator has no Fold8 Ultra size (DeckGeometryTest and BookLayoutTest check the Ultra's numbers).
# R1, R2, K1 and I1–I6 are the design agent's sheets. T1 is the posture sequence, tools/artboards.sh T1.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
android="$(cd "$here/.." && pwd)"
root="$(cd "$android/.." && pwd)"
source "$android/env.sh"
app=app.sill.android.check
activity="$app/app.sill.android.MainActivity"
out="$android/build/artboards"
looks="$android/build/look"
mkdir -p "$out" "$looks"
source "$here/lib/device.sh"

theme_mode=dark
names=()
while [ $# -gt 0 ]; do
    case "$1" in
        --theme) theme_mode="${2:-}"; shift 2 ;;
        -*) echo "usage: tools/artboards.sh [--theme light|dark|both] [NAME…]"; exit 2 ;;
        *) names+=("$1"); shift ;;
    esac
done
case "$theme_mode" in light | dark | both) ;; *) echo "usage: --theme light|dark|both"; exit 2 ;; esac

ANDROID_SERIAL="${ANDROID_SERIAL:-$("$here/emu.sh" serial)}"
export ANDROID_SERIAL
case "$ANDROID_SERIAL" in emulator-*) ;; *) echo "FAIL: artboards.sh runs on the emulator (ANDROID_SERIAL=$ANDROID_SERIAL)"; exit 2 ;; esac

shots=()
locale=""
work=""
host_pid=""
rev_port=""
cleanup() {
    if [ -n "$host_pid" ]; then kill "$host_pid" 2>/dev/null || true; fi
    if [ -n "$rev_port" ]; then adb reverse --remove "tcp:$rev_port" >/dev/null 2>&1 || true; fi
    "$here/look.sh" stop >/dev/null 2>&1 || true
    adb shell cmd locale set-app-locales "$app" --locales "" >/dev/null 2>&1 || true
    adb shell am force-stop "$app" >/dev/null 2>&1 || true
    if [ -n "$work" ]; then rm -rf "$work"; fi
}
trap cleanup EXIT

# done_board NAME THEME: the photograph look.sh took, copied under its board's name.
done_board() {
    cp "$looks/$1.png" "$out/$1-$2.png"
    shots+=("$out/$1-$2.png")
}

# run_look ARGS…: look.sh, once more when the window had no focus yet (right after a pose change).
run_look() {
    if "$here/look.sh" "$@" > "$work/look.out" 2>&1; then return 0; fi
    if grep -q "does not have the focus" "$work/look.out"; then
        "$here/look.sh" stop >/dev/null 2>&1 || true
        sleep 4
        "$here/look.sh" "$@" > "$work/look.out" 2>&1 && return 0
    fi
    cat "$work/look.out"
    exit 1
}

# look NAME THEME [look.sh options and extras…]: one run of look.sh, paired (the identity is kept across runs).
look() {
    local name="$1" theme="$2"
    shift 2
    case " $* " in
        *" sillOpen "*)
            # A sillOpen board waits for its hook (it acts 1.5 s after the window list, later on a slow
            # emulator) and for the panel's animation, then photographs.
            run_look "$name" --paired --keep --es sillTheme "$theme" "$@"
            for _ in $(seq 1 40); do
                if adb logcat -d -s Sill:I | grep -q "hook: open"; then break; fi
                sleep 0.5
            done
            sleep 3
            finish_kept "$name" "$theme"
            ;;
        *)
            run_look "$name" --paired --es sillTheme "$theme" "$@"
            done_board "$name" "$theme"
            ;;
    esac
}

# keep_look NAME THEME [extras…]: as look, but Sill check and the host stay up for more input.
keep_look() {
    local name="$1" theme="$2"
    shift 2
    run_look "$name" --paired --keep --es sillTheme "$theme" "$@"
}

# finish_kept NAME THEME: photograph again, copy, and end the kept run.
finish_kept() {
    "$here/look.sh" shoot "$1" >/dev/null
    done_board "$1" "$2"
    "$here/look.sh" stop >/dev/null
}

# tap_label TEXT: a tap in the middle of the first Sill check element whose text or description starts with TEXT.
tap_label() {
    "$here/look.sh" tap "$1" >/dev/null
}

# lit_check LABEL: the picture (where the app last logged it) is not black on the screen now, as device-check's
# picture_lit reads it: the mean level of a grid of points inside it, from a raw screencap. Prints the verdict.
lit_check() {
    local px py pw ph
    read -r px py pw ph <<< "$(adb logcat -d -s Sill:I | grep -o 'stream: picture on screen at [0-9]*,[0-9]* [0-9]*x[0-9]*' | tail -1 | sed 's/.* at //; s/[,x]/ /g')"
    if [ -z "${ph:-}" ]; then echo "  $1: no picture position logged"; return 0; fi
    adb exec-out screencap $(screen_args) > "$work/screen.raw"
    python3 -I - "$work/screen.raw" "$px" "$py" "$pw" "$ph" "$1" <<'PY'
import struct, sys
raw = open(sys.argv[1], "rb").read()
w, h = struct.unpack("<II", raw[:8])
head = len(raw) - w * h * 4
x0, y0, pw, ph = (int(v) for v in sys.argv[2:6])
levels = []
for i in range(1, 10):
    for j in range(1, 10):
        x, y = x0 + pw * i // 10, y0 + ph * j // 10
        if 0 <= x < w and 0 <= y < h:
            o = head + (y * w + x) * 4
            r, g, b = raw[o:o + 3]
            levels.append((r + g + b) / 3)
mean = sum(levels) / max(len(levels), 1)
print(f"  {sys.argv[6]}: picture {'lit' if mean > 20 else 'BLACK'} (mean level {mean:.0f} of 255 over {len(levels)} points, screen {w}x{h}, picture at {x0},{y0} {pw}x{ph})")
PY
}

# deck_key ID: the centre the app logged for the deck's key ID ("x,y").
deck_key() {
    adb logcat -d -s Sill:I | grep -o 'deck: keys .*' | tail -1 | tr ' ' '\n' | grep "^$1@" | head -1 | sed 's/.*@//'
}

# pairing NAME THEME [extras…]: the pairing card, from a fresh test host and a cleared Sill check, no code typed.
pairing() {
    local name="$1" theme="$2"
    shift 2
    local home_port="" remote_port="" code="" link=""
    "$here/look.sh" stop >/dev/null 2>&1 || true
    (cd "$root" && swift build -c release --product SillHost >/dev/null 2>&1)
    (cd "$android" && ./gradlew -q :app:assembleDebug -Psill.testHooks=true)
    adb install -r "$android/app/build/outputs/apk/debug/app-debug.apk" >/dev/null
    adb shell pm clear "$app" >/dev/null
    if [ -n "$locale" ]; then adb shell cmd locale set-app-locales "$app" --locales "$locale" >/dev/null; fi
    source "$here/lib/testhost.sh"
    start_host "pair-$name" >/dev/null
    adb reverse "tcp:$home_port" "tcp:$home_port" >/dev/null
    rev_port="$home_port"
    adb logcat -c
    adb shell am start -n "$activity" --es sillServiceType _silltest._tcp --ez sillHoldCommands true \
        --es sillTheme "$theme" --es sillConnect "127.0.0.1:$home_port" "$@" >/dev/null
    for _ in $(seq 1 40); do
        if adb logcat -d -s Sill:I | grep -q "pairing: card for"; then break; fi
        sleep 0.5
    done
    adb logcat -d -s Sill:I | grep -q "pairing: card for" || { echo "FAIL: no pairing card for $name"; exit 1; }
    sleep 2
    "$here/look.sh" shoot "$name" >/dev/null
    done_board "$name" "$theme"
    adb reverse --remove "tcp:$home_port" >/dev/null 2>&1 || true
    rev_port=""
    kill "$host_pid" 2>/dev/null || true
    host_pid=""
    adb shell am force-stop "$app" >/dev/null 2>&1 || true
    # The pairing left Sill check's data without a paired Mac; the next paired look pairs again by itself.
}

# connect_screen NAME THEME [extras…]: the connect screen (no host).
connect_screen() {
    local name="$1" theme="$2"
    shift 2
    # look.sh's pm clear would reset the app's locale: with one set, keep the data (--paired) and the locale.
    local keep=()
    if [ -n "$locale" ]; then keep=(--paired); fi
    run_look "$name" --no-connect ${keep[@]+"${keep[@]}"} --es sillTheme "$theme" "$@"
    done_board "$name" "$theme"
}

themes_for() { # sun-marked board? -> themes to take
    case "$theme_mode:$1" in
        dark:*) echo dark ;;
        light:sun) echo light ;;
        light:*) echo "" ;;
        both:sun) echo "dark light" ;;
        both:*) echo dark ;;
    esac
}

wanted() {
    if [ ${#names[@]} -eq 0 ]; then [ "$1" != T1 ]; return; fi
    local n
    for n in "${names[@]}"; do [ "$n" = "$1" ] && return 0; done
    return 1
}

# board NAME POSE KIND: whether it is asked for, the pose set, and the themes it takes.
begin() {
    wanted "$1" || return 1
    "$here/emu.sh" pose "$2" >/dev/null
    sleep 2 # a pose change leaves the window without focus for a moment
    return 0
}

work="$(mktemp -d "${TMPDIR:-/tmp}/sill-boards.XXXXXX")"
device_ready

# T1: the posture sequence under a screen recording (not part of "all": run tools/artboards.sh T1).
# Folded (cover upright) → open flat (book) → half open (laptop) → open flat → folded, 15 s of
# screenrecord; the file goes to build/artboards/T1.mp4 and is deleted on the emulator. The session
# must not end ("session: ended" never logged), the picture must not go black (read the video).
if [ ${#names[@]} -gt 0 ] && wanted T1; then
    "$here/emu.sh" pose cover >/dev/null
    keep_look T1-start dark
    adb logcat -c
    adb shell screenrecord --time-limit 15 /sdcard/t1.mp4 &
    rec=$!
    sleep 1
    lit_check "T1 cover"
    for p in book laptop book cover; do
        "$here/emu.sh" pose "$p" >/dev/null
        sleep 1.5
        lit_check "T1 $p"
    done
    wait "$rec" || true
    adb pull /sdcard/t1.mp4 "$out/T1.mp4" >/dev/null
    adb shell rm -f /sdcard/t1.mp4
    echo "T1: $out/T1.mp4"
    echo "T1: session ended lines: $(adb logcat -d -s Sill:I | grep -c 'session: ended' || true)"
    adb logcat -d -s Sill:I | grep 'layout: ' | sed 's/^/T1:   /'
    "$here/look.sh" stop >/dev/null
    shots+=("$out/T1.mp4")
fi

# ---- Laptop (half open, hinge across, inner display tall) ----
for t in $(themes_for sun); do begin L1 laptop && look L1 "$t"; done
for t in $(themes_for dark); do
    begin L2 laptop && look L2 "$t" --no-connect --ez sillGallery true
    begin L3 laptop && look L3 "$t" --ez sillFnHeld true
    begin L4 laptop && look L4 "$t" --es sillOpen aa
    if begin L5 laptop; then
        keep_look L5 "$t" --es sillOpen apps
        for k in t e; do
            xy="$(deck_key "$k")"
            [ -n "$xy" ] || { echo "FAIL: no deck key $k logged"; exit 1; }
            adb shell input tap "${xy%,*}" "${xy#*,}"
            sleep 0.4
        done
        sleep 1
        finish_kept L5 "$t"
    fi
    begin L6 laptop && look L6 "$t" --es sillOpen settings
    begin L7 laptop && look L7 "$t" --es sillOpen lights
    if begin L8 laptop; then
        # The gallery's Keyboard section: every modifier state, caps lock on, a key pressed. The gallery's
        # pairing cards take no focus (preview mode), so the swipes bring the section up and it stays.
        keep_look L8 "$t" --no-connect --ez sillGallery true
        sleep 2
        # The gallery's first touch is taken by its lights popup (it dismisses), so a tap goes first; the
        # swipes run along the right margin, clear of every control.
        adb shell input tap 1800 2000
        sleep 1
        adb shell input swipe 1815 1900 1815 1100 600
        sleep 1
        adb shell input swipe 1815 1900 1815 1300 600
        sleep 1.5
        "$here/look.sh" shoot L8 >/dev/null
        done_board L8 "$t"
        "$here/look.sh" stop >/dev/null
    fi
    begin L9 laptop && look L9 "$t" --ez sillSystemKeyboard true
    if begin L10 laptop; then
        keep_look L10 "$t"
        kept_host="$(. "$looks/kept.env"; echo "$host_pid")"
        kill "$kept_host" 2>/dev/null || true
        sleep 6
        finish_kept L10 "$t"
    fi
done
for t in $(themes_for sun); do begin L11 laptop && connect_screen L11 "$t"; done
for t in $(themes_for dark); do
    if begin L12 laptop; then
        keep_look L12 "$t" --no-connect
        # The address field is in the Add a Mac sheet, behind the deck's Add a Mac… (English or Vietnamese).
        tap_label "Add a Mac…" || tap_label "Thêm Mac…" || true
        sleep 1
        tap_label "Address, or a sill://pair link" || tap_label "Địa chỉ, hoặc một link sill://pair" || true
        sleep 1
        finish_kept L12 "$t"
    fi
    begin L13 laptop && pairing L13 "$t"
done

# ---- Book (open flat, hinge down, inner display wide) ----
for t in $(themes_for sun); do begin B1 book && look B1 "$t"; done
for t in $(themes_for dark); do
    if begin B2 book; then
        keep_look B2 "$t"
        tap_label "Show the keyboard" || true
        sleep 1
        finish_kept B2 "$t"
    fi
    begin B3 book && look B3 "$t" --es sillOpen settings
    begin B4 book && connect_screen B4 "$t"
    begin B5 book && pairing B5 "$t"
done

# ---- The cover ----
for t in $(themes_for sun); do begin C1 cover && look C1 "$t"; done
for t in $(themes_for dark); do
    begin C2 cover && look C2 "$t" --ez sillSystemKeyboard true
    begin C3 coverland && look C3 "$t"
    begin C4 cover && connect_screen C4 "$t"
    begin C5 cover && pairing C5 "$t"
    begin C6 cover && look C6 "$t" --es sillOpen settings
done

# ---- Vietnamese: the app's own locale, reset by the trap ----
if wanted V1; then
    adb shell pm clear "$app" >/dev/null 2>&1 || true
    locale=vi
    adb shell cmd locale set-app-locales "$app" --locales vi >/dev/null
    for t in $(themes_for dark); do
        "$here/emu.sh" pose laptop >/dev/null
        look V1-L1 "$t"
        look V1-L6 "$t" --es sillOpen settings
        connect_screen V1-L11 "$t"
        pairing V1-L13 "$t"
    done
    locale=""
    adb shell cmd locale set-app-locales "$app" --locales "" >/dev/null || true
fi

"$here/emu.sh" pose laptop >/dev/null || true
echo "photographs:"
for s in ${shots[@]+"${shots[@]}"}; do echo "  $s"; done
