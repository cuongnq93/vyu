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
