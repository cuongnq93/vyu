# Sill for Android (in progress)

A Kotlin client for Sill's Mac host, for Android foldables first. The design is
`docs/superpowers/specs/2026-10-25-android-client-design.md`; the plans are in `docs/superpowers/plans/`.

## Modules

- `protocol` — the wire format, the JSON payloads, pairing's codes and proofs, and TLS 1.3 with pinned
  keys, as `Sources/StreamProtocol` has them. Plain Kotlin/JVM: its tests run on the Mac.
- `cli` — a JVM client for end-to-end checks against a real Sill host.
- `app` — the Android app (a TLS spike for now).

## Build and test

    source AndroidClient/env.sh
    cd AndroidClient
    ./gradlew :protocol:test          # every check, against golden vectors from Swift
    tools/e2e.sh                      # pair and stream from a test SillHost on loopback (never Sill.app)

When `Sources/StreamProtocol` changes, run `tools/golden/generate.sh` and commit the JSON it writes.

The end-to-end script starts `SillHost --synthetic --pairing` with `SILL_TEST_LOOPBACK=1`,
`SILL_TEST_SOFTWARE_ENCODER=1` and `SILL_TEST_NO_ROUTER=1`: a test pattern on 127.0.0.1 alone, never
the hardware encoder, its input logged and never posted.

## The keystore spike (app)

`app` is, for now, `SpikeActivity`: it pairs with a Sill host and runs a session with this device's
key in AndroidKeyStore. It was verified on a Nokia 5.4 (Android 12) over USB, against a test host on
the Mac (`SillHost --synthetic --pairing`, loopback only). `adb reverse` makes the phone's
127.0.0.1:PORT reach the Mac's loopback:

    ./gradlew :app:assembleDebug && adb install -r app/build/outputs/apk/debug/app-debug.apk
    adb reverse tcp:PORT tcp:PORT
    adb shell am start -n app.sill.android/.SpikeActivity --es target 127.0.0.1:PORT --es code CODE
    adb logcat -d -s SillSpike        # ends with SPIKE OK …

`--es code` is needed only on the first run: the pin is kept after that.

An emulator works too: it reaches the Mac's loopback at 10.0.2.2:PORT, with no `adb reverse`.
