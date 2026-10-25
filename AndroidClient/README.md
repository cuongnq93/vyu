# Sill for Android (in progress)

A Kotlin client for Sill's Mac host, for Android foldables first. The design is
`docs/superpowers/specs/2026-10-25-android-client-design.md`; the plans are in `docs/superpowers/plans/`.

## Modules

- `protocol` — the wire format, the JSON payloads, pairing's codes and proofs, and TLS 1.3 with pinned
  keys, as `Sources/StreamProtocol` has them. Plain Kotlin/JVM: its tests run on the Mac.
- `cli` — a JVM client for end-to-end checks against a real Sill host.
- `app` — the Android app: Compose and Material 3; `StreamClient` (dial, pair, session, reconnect),
  `HevcDecoder` (MediaCodec), touch and keyboard input, `NsdBrowser`.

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

The app finds Macs running Sill on this network, or connects to an address (`host:port`; 7455 when the
port is left out). An unpaired Mac shows its 12-digit code when asked; type it on the pairing card. A
session shows the Desktop or a window picked in the bar; tap to click, drag with one finger, hold
still to right-click, scroll with two fingers; Keyboard brings up the soft keyboard, and a Bluetooth
keyboard types too (Ctrl is ⌃, Alt ⌥, the Meta key ⌘). Back disconnects. Leaving the app closes the
session; coming back reconnects. Lost at home, it reconnects by itself.

## Checking on a device

`tools/device-check.sh` builds Sill check (`-Psill.testHooks=true`: application ID
`app.sill.android.check`, beside any installed Sill, and the TEST ONLY launch extras in
`TestHooks.kt`), installs it on the device attached over USB, clears its data, and runs it against a
test `SillHost --synthetic --pairing` on this Mac through `adb reverse`: pairing by address, the
session, the picture, touch and typing (the host logs each event and posts none), the background and
back, the host restarting, and the rows when the device shares this Mac's Wi-Fi. Screenshots go to
`build/device-check/`. It never touches Sill.app. A normal build ignores every test extra.

The app logs with the tag `Sill` (`adb logcat -s Sill:I`); a line never holds a pairing code, a proof
or a key.
