# Sill for Android (in progress)

A Kotlin client for Sill's Mac host, for Android foldables first. The design is
`docs/superpowers/specs/2026-10-25-android-client-design.md`; the plans are in `docs/superpowers/plans/`.

## Modules

- `protocol` — the wire format, the JSON payloads, pairing's codes and proofs, and TLS 1.3 with pinned
  keys, as `Sources/StreamProtocol` has them. Plain Kotlin/JVM: its tests run on the Mac.
- `cli` — a JVM client for end-to-end checks against a real Sill host.
- `app` — the Android app: Compose and Material 3; `StreamClient` (dial, pair, session, reconnect),
  `HevcDecoder` (MediaCodec), touch, keyboard and trackpad input, `NsdBrowser` with a unicast mDNS
  query, and the stream screen's arrangements (`StreamLayout`, androidx.window's fold).

## Build and test

    source AndroidClient/env.sh
    cd AndroidClient
    ./gradlew :protocol:test          # every check, against golden vectors from Swift
    tools/e2e.sh                      # pair and stream from a test SillHost on loopback (never Sill.app)

When `Sources/StreamProtocol` changes, run `tools/golden/generate.sh` and commit the JSON it writes.

The end-to-end script starts `SillHost --synthetic --pairing` with `SILL_TEST_LOOPBACK=1`,
`SILL_TEST_SOFTWARE_ENCODER=1` and `SILL_TEST_NO_ROUTER=1`: a test pattern on 127.0.0.1 alone, never
the hardware encoder, its input logged and never posted.

## The app

    ./gradlew :app:assembleDebug && adb install -r app/build/outputs/apk/debug/app-debug.apk

The app finds Macs running Sill on this network (NSD, and a unicast mDNS query for networks that
keep multicast from the phone), lists the Macs it paired with that the network does not show
("Saved"), or connects to an address (`host:port`; 7455 when the port is left out). An unpaired Mac
shows its 12-digit code when asked; type it on the pairing card. The unicast query reads replies only
from this network's own subnets or a link-local address, at most 16 Macs a reply and 32 at a time
(`UnicastReplies`).

**Local network.** With targetSdk 36 Android asks no permission for the local network: NSD, the
unicast mDNS query and the sockets to the Mac need only INTERNET and ACCESS_NETWORK_STATE. Android's
`ACCESS_LOCAL_NETWORK` first appears in API 37's SDK (checked 2026-11-12): raising targetSdk to 37
will need it asked for on the connect screen, with words for a refusal.

The stream screen takes one of four arrangements, from the window's size and the fold (`StreamLayout`;
the design is in `design/android/`):

- **Laptop** (a foldable half open with the hinge across, or its inner display held upright): the picture
  above the fold, the deck below it. The deck is the Sill bar (esc, Desktop, the windows, Apps, Aa,
  Settings), a Mac keyboard in 14.5-unit rows and the trackpad. Hold fn and the bar shows F1 to F12; tap
  fn (the globe) and the system keyboard comes up over the deck. Shift, control, option and command
  have three states: tap to latch (the next key or click, then it lets go), tap again within 300 ms to
  lock, tap a locked one to release; hold one with a finger and press a key with another for a chord.
  Caps lock lights by this device's guess.
- **Book** (the inner display open flat, hinge down the screen): the picture with the bar always on
  top, clear of the band around the fold, and the Mac's keyboard anchored at the bottom when
  the Keyboard button asks for it.
- **Paired Macs at any address.** A Mac paired once is recognized by its key wherever it is typed,
  Tailscale included; a Saved row tries each address that worked, one per host, at most four.
- **Remote.** A Mac that lets paired devices in from outside (Remote Access, over Tailscale or another
  VPN) is a Remote row, "Away from home", when this network does not list it. Its addresses come from
  the Mac's signed kind 18, taken only on a session pinned to that Mac's saved key (never a guest's, an
  open door's or an unsaved address's), and only when newer than what is saved. A tap dials them in the
  order the policy gives (a key that worked first, one try per host, at most four); a Remote dial takes
  its own Mac's key alone. The route says how it got there ("through Tailscale", "through your VPN",
  "over the internet", "by address"), and each failure has its words. A session lost away from home
  dials again by itself about 10 s after the loss, as the Swift client does, with the same lines
  ("Reconnecting to ‹Mac›…", the quiet line, the stop).
- **Cover portrait** (the outer display, or a phone, held upright): the picture in a 16:10 pane, a row
  of Apps, Aa, Keyboard, Desktop and Settings, the window strip, six keys (esc, tab, ctrl, opt, cmd,
  shift) and a trackpad; nothing moves when the system keyboard comes up.
- **Cover landscape**: a compact bar over the picture.

Changing posture (folding, unfolding, turning) changes the arrangement without ending the session or
restarting the decoder. The connect screen and the pairing card follow the same arrangements: on the
Laptop's deck an address is typed on the Mac keyboard and the 12-digit code on a number pad.
Settings › This device has the device's own settings (typing haptics, pointer speed and the like).
The app is in English and Vietnamese (`res/values`, `res/values-vi`), following the system language.

On the picture: tap to click, drag with one finger, hold still to right-click, scroll with two
fingers. On the trackpad: one finger moves the Mac's pointer, a tap clicks, a two-finger tap
right-clicks, two fingers scroll, hold then drag to drag. Apps lists the Mac's open apps (a tap
shows one's window, again its next) and the rest (a tap opens it); hold a window's thumbnail for its
close, minimize and full-screen buttons; Aa slides between five text sizes, applied when you let
go; Settings has Quality, Resolution, Frame Rate and Disconnect. The Mac's pointer shows over the
picture while the Mac moves it. Keyboard brings up the soft keyboard, and a Bluetooth keyboard types
too (Ctrl is ⌃, Alt ⌥, the Meta key ⌘). Back closes a panel, else disconnects. Leaving the app
closes the session; coming back reconnects. Lost at home, it reconnects by itself, and only to the key it
connected to: a Mac that lets any device in (Open) included, whose reconnect ends when another key answers
(a tap on its row connects again).

## Passwords, Add a Mac and links

A Mac that says it takes a password (TXT `w`) opens the pairing card on its Password tab; the Code tab
has the Mac's 12-digit code (a button asks the Mac for one). The Mac's **unattended password** (set in
Sill's Settings › Devices on the Mac) pairs this device for good; its **one-time password** (the Mac's
menu) lets a **guest** in for one session: a guest is kept in memory alone, for 60 s after its last
session, and is never saved, listed as Remote or handed addresses. A refused password says how many
tries are left, or how long to wait (`retryAfter`, never retried by itself: the button waits). K
(PBKDF2, 600,000 rounds) is made before the connection to the Mac opens, off the main thread, and
the log says how long it took (`pairing: K made in N ms`); the password lives in a `CharArray` zeroed
as soon as K is made, and neither it, K, a proof nor a link is ever logged. A password typed at a row
of a Mac already saved always pins that Mac's saved key; a Mac with a new key, another key under the
name, or none to pin is paired by its code alone.

**Add a Mac…** (the connect screen): an address, with the password or the code, or a pasted
`sill://pair` link (shown as "A pairing link"; its button is the confirmation). A `sill://pair` link
opened from another app is always offered behind a confirmation ("Pair with ‹Mac›?") and never dials
until Pair is tapped, also when it arrives while the app is open.

Security notes: a typed name's resolved address is pinned (the key seen there is what a later
connect expects); a Mac set up again (a new key) is paired again by its code; the system keyboard's
field and the input method may keep transient copies of a typed password that the app cannot zero,
and the Laptop deck's own keyboard avoids that (the password is typed on the deck, in the app's own
buffer). The Mac's kind and size give its glyph on the rows (laptop, mini, iMac, Studio, Pro).

## Checking on a device

`tools/device-check.sh` builds Sill check (`-Psill.testHooks=true`: application ID
`app.sill.android.check`, beside any installed Sill, and the TEST ONLY launch extras in
`TestHooks.kt`), installs it on the device attached over USB, clears its data, and runs it against a
test `SillHost --synthetic --pairing` on this Mac through `adb reverse`: pairing by address, the
session, the picture, touch and typing (the host logs each event and posts none), the background and
back, the host restarting, and the rows when the device shares this Mac's Wi-Fi; then the Settings
panel and a change the Mac takes, the Apps drawer and a window's buttons, Aa (a slide from the button across the stops, by the spacing the app logs as `aa: stops at …`), the Mac's pointer, a
latched ⌘ on the key row and the trackpad, a photograph of each arrangement, a turn and a fold
mid-session that keep the picture and its decoder, and typing on the deck (h and i, then ⌘ locked with
two quick taps and s twice: the host logs `key 4`, `key 34`, then `key 1` with command twice).
Steps 15 and 16 pair with a password (then as a guest with the one-time password, saved nowhere) and
check that a `sill://pair` link from another app waits for its confirmation.
Screenshots go to `build/device-check/`. It never touches Sill.app. Like `tools/look.sh` (both
source `tools/lib/device.sh`), it refuses a locked device (SKIP, exit 2) and never unlocks one, taps,
types and photographs only while Sill check has the focus, reads only Sill check's nodes from the
screen, and stops Sill check however it ends. A normal build ignores every test extra.

The test host acts for real on a window picked, a window's buttons and an app's launch (it lists
this Mac's own windows and apps), so every check runs Sill check with `sillHoldCommands`, which logs
those as `held: …` and sends nothing.

## One state on the screen

A foldable emulator, `sill_fold` (Pixel Fold, Android 15, arm64 google_apis), stands in for a hinge:
`tools/emu.sh install|start|posture closed|half|flat|orient portrait|landscape|auto|pose laptop|book|cover|coverland|dark on|off|shot NAME|serial|stop`
(headless; `install` downloads the emulator and the system image once). `orient portrait` makes the
display that is on taller than wide and `landscape` wider, whichever its natural pose (the inner display
is natively wide, 2208x1840). `pose` is how a check gets each arrangement: `laptop` (half open, the hinge
across the screen, inner display tall), `book` (open flat, hinge down the screen, inner wide), `cover`
(closed, upright) and `coverland` (closed, on its side). Run the other tools against it with
`ANDROID_SERIAL=$(tools/emu.sh serial)`; with two devices attached they refuse to guess and say so. The
app on the emulator reaches the test host through `adb reverse`, as on a USB device. A test host's
pairing ask needs this Mac unlocked; `tools/look.sh NAME --paired` pairs once and then reuses the
pairing (identity in `build/look/paired-host`, data kept, the host always at 127.0.0.1:47711 on the
device), so later runs connect even while the Mac is locked.

`tools/look.sh NAME [--no-connect] [--keep] [extra…]` builds Sill check and a test host, pairs,
connects and photographs the screen to `build/look/NAME.png`; the extras put the app in a state
first (NAME always comes first):

    tools/look.sh phone --es sillOrient portrait
    tools/look.sh settings --es sillOpen settings
    tools/look.sh tabletop --es sillOrient portrait --es sillLayout tabletop

`--no-connect` stops at the connect screen. `--keep` leaves the host and the app running and writes
`build/look/kept.env` (`host_pid`, `home_port`, `work`; the host's log is `$work/look.log`), so a
step can `source` it; `tools/look.sh shoot NAME` photographs again, `tools/look.sh tap TEXT` taps
the first thing on the screen whose text or content description is TEXT, and `tools/look.sh stop`
ends what `--keep` left (the host, the `adb reverse`, Sill check).

The TEST ONLY launch extras: `sillConnect`, `sillCode`, `sillServiceType`, `sillDialLoopback` and
`sillTapRow`; `sillOpen settings|apps|lights|aa` (the Settings panel, the Apps drawer, the first
thumbnail's buttons or the Aa ruler, 1.5 s after the first window list); `sillDecoderMaxWidth N` (no
decoder takes a picture wider than N px: the decoder's notice with the test pattern); `sillLayout
laptop|book|cover|coverland` (an arrangement whatever the size; `laptop` stands a hinge 24 dp tall
across the middle; the older names tabletop, halves, phone and landscape still work);
`sillOrient portrait|landscape`; `sillTurnAfterMs N` (N ms after the first window list, the activity turns, portrait ↔ landscape); `sillLayoutAfter NAME` with `sillLayoutAfterMs
N` (4000 by default: then the arrangement changes to NAME without a turn, a fold); `sillTheme
light|dark` (that theme whatever the system's); `sillGallery true` (the TEST ONLY gallery of the deck's
parts instead of the connect screen); `sillFnHeld true` (the Sill bar as with fn held: F1 to F12);
`sillSystemKeyboard true` (1.5 s after the first window list, the system keyboard comes up as the
Keyboard key does); `sillHoldCommands true`.

## The redesign's photographs

`tools/artboards.sh [--theme light|dark|both] [NAME…]` photographs the design brief's artboards
(§11.1: L1 to L13 for the Laptop, B1 to B5 for the Book, C1 to C6 for the cover, V1 in Vietnamese) on
the foldable emulator (`tools/emu.sh`, `sill_fold`): each board puts it in its pose (`emu.sh pose`),
runs `look.sh --paired` with the extras that open what the board shows (`sillOpen`, `sillGallery`,
`sillFnHeld`, `sillSystemKeyboard`, `sillTheme`) and copies the photograph to
`build/artboards/NAME-THEME.png`. Dark is the default; the boards marked ☀ also come in light with
`--theme both`. `tools/artboards.sh T1` records the posture sequence (cover, book, laptop, book, cover)
to `build/artboards/T1.mp4` and photographs the picture at each pose. Every launch holds window
commands, as the other tools do. The pictures are not committed.

Left out: L2 as drawn (a window pick is held, so the test host cannot stream a second window; the
gallery's Sill bar marks the second window instead), and U1 to U3, the Fold8 Ultra: the emulator has
no Fold8 Ultra size, and `DeckGeometryTest` and `BookLayoutTest` check the Ultra's numbers instead.

The app logs with the tag `Sill` (`adb logcat -s Sill:I`); a line never holds a pairing code, a proof
or a key.

An image from the Mac is decoded only when its header's size is within a cap (`ImageLimits`: a
thumbnail 512 px a side, an icon or the cursor 256 px); a larger one, or one with no size, is dropped,
not scaled down. A session keeps the thumbnails of the windows in its latest window list and at most 64
more, and at most 512 app icons, the oldest going first.

The keyboard is asked to learn nothing from what is typed in Sill (`IME_FLAG_NO_PERSONALIZED_LEARNING`,
`ImeFlags`): what goes to the Mac, the address field and the pairing code.

Passwords: the pairing card's password field (system keyboard) is overwritten before it is emptied and
is hidden from autofill, but the keyboard app and the text system may keep transient copies the app
cannot zero. In the laptop pose the deck types into a buffer the app zeroes, which avoids that.

## Test hooks for passwords (Sill check only)

`--es sillAddMac HOST:PORT` opens the Add a Mac sheet (with `sillPassword`, submits it on the Password
tab), `--es sillPassword TEXT` types a password when the card is at its Password step, `--es
sillPairingTab code|password` picks a tab once the card is open, `--ez sillTapRemote true` taps the first
Remote row. `tools/look.sh` takes `LOOK_HOST_FLAGS="--remote --password-file F --one-time-password"` for
the host.

## Untested on a device

The photographs and device checks were not run for plan 5 (no device or emulator was used); to run:
- `tools/device-check.sh` on the emulator (`ANDROID_SERIAL=$(tools/emu.sh serial)`) and the Nokia: steps
  15 (password, guest) and 16 (link), and the K time in the log (over 3 s is a finding).
- `tools/look.sh`, `cover` and `laptop`, dark, each to compare with `design/android/components/*.md`:
  `pair-password` (host `--password-file`, kept with `--keep`; a `w=1` row by `dns-sd -R "Sill test LAN"
  _silltest._tcp local "$home_port" p=1 w=1`, then `--no-connect --es sillServiceType _silltest._tcp
  --ez sillDialLoopback true --es sillTapRow "'Sill test'"`), `pair-code-ask` (plus `--es sillPairingTab
  code`), `pair-wrong` (plus `--es sillPassword 'Harbor-Lamp-7-Quite'`), `add-mac` (`--no-connect --es
  sillAddMac 127.0.0.1:7455`), `remote-row` (`LOOK_HOST_FLAGS="--remote"`, `sillTapRemote`), `guest`
  (`--es sillAddMac 127.0.0.1:$port --es sillPassword "$otp" --es sillOpen settings`), `link-confirm`;
  two in Vietnamese (`adb shell cmd locale set-app-locales app.sill.android.check --locales vi`).
- By hand: Remote Access through a real Tailscale (the Remote row, "through Tailscale"; Tailscale off:
  "Tailscale looks off on this device"); a `sill://pair` link from a browser (confirmation, no automatic
  dial); the local network on a real Android 16 (no permission box, NSD still sees the Mac); a Vietnamese
  password with diacritics set on the Mac and typed here; a guest: Disconnect ‹guest› on the Mac (its
  words, no reconnect), the guest losing the network under 60 s (reconnects) and over 60 s (the session
  ends).
