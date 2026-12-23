# Vyu

Vyu streams one Mac window, or the whole desktop, to an iPhone, an iPad, an
Android device or another Mac, and sends that device's touches, clicks, keys
and scrolls back. No account, no server: the Mac captures with
ScreenCaptureKit, encodes HEVC with VideoToolbox and sends the frames over
TCP, found with Bonjour at home or dialled through the owner's own VPN away
from home. Free, open source, a tip jar, no subscription.

Vyu is a fork of [Sill](https://github.com/Saffsanity/sill) by Noah Saffer,
Apache-2.0 (NOTICE). It signs and releases under its own identity: Apple team
**XGUSCP933D**, bundle IDs **io.github.cuongnq93.vyu.mac** and
**io.github.cuongnq93.vyu**, Android applicationId
**io.github.cuongnq93.vyu**, releases in **cuongnq93/vyu**. Read
`docs/BRIEF.md` before product-level work; `docs/DEVELOPMENT.md` is the long
developer guide and `docs/release-checklist.md` the release procedure. The
`docs/*-plan.md` files are Sill's design records, kept for the reasoning
behind each feature: their names, paths and dates are history, not
instructions.

## Current step

**Vyu's own icon, and a README that shows Vyu for Mac (2026-12-23, branch
`icon-readme` from `bb57ec1a`, with `main` merged in after the update check).**
The artwork and the README's pictures were still Sill's: a window pane on a
sill in teal on graphite, and six App Store screenshots of the iPad app. Both
are Vyu's own now, and so are the sample names in every preview and fixture.

- **The mark is two windows**: a window behind, the window you are viewing in
  front of it, and that Mac's pointer in it, on a coral gradient (#FF8A5C down
  to #D92E62), the direction the owner chose from four. Nothing in it is drawn
  by hand: `Scripts/make-icon-art.py` holds the geometry once (the 1024 grid:
  the window behind at (150, 226), the one in front at (314, 368), both 560 ×
  430 with a corner of 84, the pointer a four-point polygon stroked 34 with
  round joins) and writes every file from it — `design/AppIcon.svg`, the Icon
  Composer document's three layers, the pre-masked art for macOS 14–15 and for
  16 and 32 px, the four menu bar states, the Android adaptive and notification
  icons with their VectorDrawables, and the iOS icon. `--check` writes nothing
  and exits 1 when a file, or `StatusGlyph.swift`, has drifted from it.
- It renders PNGs with Quick Look, which needed two findings to use: Quick Look
  lays an SVG out in a page of its own and never draws one larger than that, so
  a 21-point glyph asked for at 42 px came back 6 px wide (the wrapper is 1024
  points whatever the art's units), and it flattens every thumbnail onto white,
  so each picture is rendered on white and on black and the alpha solved from
  the pair (a = 1 − (white − black), the black pass the colour premultiplied).
  Without that the legacy icon's corners and every menu bar template were
  opaque white.
- **The menu bar**: `StatusGlyph.swift` draws the same mark from the same
  numbers, scaled to the 21 × 18 pt box, the window behind outlined (a template
  image is one colour) and each state cut out of the one in front — nothing,
  a dot of radius 1.9, a picture 7 × 4.6, or a badge of radius 3 with a 1 pt
  gap notched around it. The icon's pointer is no mark there: at 18 pt it is
  six pixels across and reads as noise, looked at pixel for pixel against a
  window-shaped hole before it was dropped.
- **The README's pictures** are Vyu for Mac, in light and dark behind a
  `<picture>`, with the icon above the title: the main window, the viewer
  showing another Mac, the pairing window and Settings. Vyu draws them itself
  through `-VyuReadmeShots <dir>`, which lays out the real windows offscreen —
  the real toolbar, the real title bars — and writes each at 2×;
  `Scripts/make-readme-shots.sh` builds the binary, runs it and copies the
  eight into `design/screenshots`. Everything in them is made up, the viewer's
  desktop included (`ViewerPreview`: a wallpaper, a menu bar and one window
  with grey lines in it): no window of this Mac's, no wallpaper of Apple's, no
  tailnet, nothing recorded, no window ordered in.
- **The sample names**: "Noah’s MacBook Pro", "Noah’s iPad" and
  "noahs-macbook-pro" were preview, mock and fixture data in the app, the
  checks and the Android golden vectors. They are Alex's now, the same length,
  so every truncation and layout holds; three assertions moved with them
  ("alexs-macbook-pro" sorts where "noahs-" did not). The comments that record
  Noah's decisions, and NOTICE and the README's credit, are untouched.
- Verified: `swift build -c release`; `Tests/checks/run-all.sh`, all 77;
  `Scripts/make-icon.sh` (actool, iconutil) and the `.icns` unpacked and looked
  at at 32 and 128 px; `Scripts/make-app.sh` without `--install`, with
  Assets.car and AppIcon.icns in the bundle; `Scripts/make-dmg.sh` ad hoc; the
  iOS app for the generic simulator; the Android debug APK and its `:protocol`
  tests against the golden written again; the app's `glyphs.png` against the
  generated SVGs, pixel for pixel (worst difference 2 of 255); the icon looked
  at at 1024, 128, 32 and 16 px and under the three Android masks; each of the
  eight README pictures looked at, light and dark.
- **Untested, for the owner:** the icon on a real Dock, in the Finder and in
  Launchpad on macOS 26 or later, where Icon Composer's own lighting and mask
  apply (only `actool`'s output and the pre-masked art could be looked at
  here); the menu bar glyph in a real menu bar, light and dark, and with the
  menu open; the Android launcher icon on a device; the disk image's window in
  the Finder with its new coral arrow.

**The update check is back, reading Vyu's own releases (2026-12-23, branch
`update-check` from `ec290166`).** Commit `f3e920ab` had removed it when the
fork's source of releases was still upstream's; it is back before the first
public release, reading **cuongnq93/vyu** alone. Once a day, and from Check
Now, Vyu.app asks `https://api.github.com/repos/cuongnq93/vyu/releases/latest`
whether a newer release is out, and offers it in three quiet places and one
notification. It never downloads or installs anything: every way in opens the
release's page on GitHub.

- Where the person sees it: the status menu's "Vyu 0.8.0 Is Available…" with
  "You have 0.7.1; opens its download page"; a small accent-coloured line
  between the main window's sidebar groups and its foot; Settings › General's
  Updates section (Check for updates automatically, on by default; the line;
  Open Release Page…; Check Now); and one macOS notification per new version,
  whose click opens the page. Notification permission is asked for at the
  first release to announce, never at launch, and a refusal costs nothing: the
  other three still say it. Vyu.app alone notifies (UNUserNotificationCenter
  wants a bundle, and a test host must show nothing).
- What goes out: a GET with `User-Agent: Vyu/‹version›`, GitHub's Accept and
  API version headers, a fixed `Accept-Language: en`, and If-None-Match after
  a first answer. An ephemeral URLSession with no cookies, no cache and no
  credentials; redirects only within api.github.com; 1 MB and 10 s at most.
  No token, no identifier, nothing about the Mac or its devices.
- What is refused: drafts, prereleases, a tag that is no version, a release no
  newer than what runs, and any `html_url` that is not `https://github.com/
  cuongnq93/vyu/…` — another repository's page (upstream's included) is never
  offered or opened, and a notification's URL is read through the same rule
  again when it is clicked.
- The words show the tag's own digits (`Offer.shown`: v0.8.0 reads 0.8.0),
  while `VyuVersion`, which drops trailing zeros, does the comparing.
- Where: `Sources/VyuMenuBar/UpdatePolicy.swift` (pure, `Tests/checks/
  update-policy`, 153 checks and 28 of 28 mutants, in CI's matrix) and
  `UpdateChecker.swift` with `UpdateNotifier`; `updateCheck` in HostSettings,
  with `updateLastCheck`, `updateETag`, `updateLatestTag`, `updateLatestURL`
  and `updateNotifiedTag` beside it; the `-VyuUpdate*` test hooks and the
  update previews in DebugHooks; `Scripts/vyufeed.py`, the stand-in feed.
- Verified: `swift build -c release`, no warning; the check and its mutants;
  `Tests/checks/run-all.sh`; the bare binary against `vyufeed.py` on 127.0.0.1
  (a newer release, the same one, an older one, a prerelease, a draft, 404, a
  body that is not a release, a redirect elsewhere, a release page in another
  repository); `-VyuRenderPreviews`.
- **Untested, for the owner:** everything that needs a real Vyu.app — the
  macOS notification itself (its permission prompt, its click, that it comes
  once per version), the menu item and the sidebar line under a pointer, and a
  real check against GitHub once a release exists there.

**Vyu, the fork's own name and identity (2026-12-23, branch `own-identity`
from `ec290166`).** Three commits set the Apple team, the two Apple bundle
IDs, the keychain items, the pasteboard and temp names and the release
repository; a fourth renamed the app from Sill to Vyu across the Swift
package, the iOS project, the Android client, the scripts, the checks and the
docs, and deleted what served upstream alone (`site/`, `docs/superpowers/`,
`.github/FUNDING.yml`, and Sill's long dated history in this file).

What changed on the network, so both apps can share a device and a LAN: the
URL scheme is now `vyu://`, the Bonjour service `_vyu._tcp` and the test type
`_vyutest._tcp`, on the Mac, iOS and Android together. What did **not**
change, and must not: the ALPNs `sill/1` and `sill-pair/1`, the labels and
salts `sill-pair-v1`, `sill-pair-v2`, `sill-tag-v1`, `sill-cable-v1`,
`sill-require-pairing-off-v1` and `sill-password-verifier-v1`, and every
message kind. Each of those is marked where it is defined.

No migration: a Mac's identity, its paired devices, Require pairing and the
unattended password live under the new keychain names, macOS keys Screen
Recording and Accessibility to the bundle ID and designated requirement, and
the Android device key has a new Keystore alias, so permissions, settings and
pairings start over once, on every platform.

**Untested, for the owner:** everything that needs the owner's Apple account
— a Developer ID certificate and notary profile for XGUSCP933D, the App ID
and Developer ID provisioning profile for `io.github.cuongnq93.vyu.mac` (so
`make-app.sh --release` reaches the data-protection keychain), a real
notarized release, an App Store Connect record — and every device run: a Mac
and an iPhone, iPad or Android device pairing under the new Bonjour type and
scheme, the Android app installed under the renamed applicationId, and the
icon, which is still Sill's artwork.

## Layout

- `Package.swift` — SwiftPM. Products: `StreamProtocol` (the wire format,
  shared with iOS), the CLI `VyuHost` (target `VyuHostCLI`) and `VyuMenuBar`
  (Vyu.app's executable). `VyuHostCore` (folder `Sources/VyuHost`) is a
  library target with no product, so the iOS project never links it.
- `Sources/StreamProtocol/` — the wire. `StreamMessage.swift` (the 14-byte
  header, the message kinds both ways, HEVC parameter sets), `Switcher.swift`
  (the window catalog), `Viewport.swift`, `Input.swift`, `HostSettings.swift`,
  `Remote.swift`, `Pairing.swift` (the pairing codes, proofs, recognition tag
  and password generations), `RemoteTLS.swift` (the one TLS 1.3 builder),
  `Compatibility.swift` (`VyuProtocol`, `VyuVersion`, the device hello),
  `MacMenu.swift`, `Pointer.swift`, `Gesture.swift`, `Clipboard.swift`,
  `ClipboardFiles.swift`, `ClipboardPolicy.swift`, `Audio.swift`.
- `Sources/VyuHost/` — the Mac host as a library: `StreamCoordinator` (main
  actor, owns the pipeline), `WindowCatalog`, `WindowCapture`, `HEVCEncoder`
  and its mailbox, `StreamServer` (Network.framework, Bonjour `_vyu._tcp`),
  `InputInjector` and `KeyStrokes`, `VirtualStage` and `VirtualDisplay`,
  `RemoteAccess`, `Door` and `DoorPolicy`, `KeychainIdentityStore`,
  `PasswordAccess` and its pure rules, `HostClipboard`, `AudioPipeline`,
  `MenuMirror`, `LockPolicy` and `SessionLock`, `FirewallCheck`.
- `Sources/VyuHostCLI/main.swift` — the CLI: flags, the run loop, the
  Terminal permission hint.
- `Sources/VyuMenuBar/` — Vyu.app: `AppDelegate`, `AppModel`, `AppIdentity`
  (whether a launch is Vyu.app itself, the one gate on every TEST ONLY hook),
  `HostSettings` (UserDefaults), `MainWindow`, `StatusItemController`,
  `SettingsWindow` and its panes, `PairDeviceWindow`, `Permissions`,
  `LogWindow`, `DebugHooks`, and the update check: `UpdatePolicy` (pure, its
  rules and words) with `UpdateChecker` and `UpdateNotifier` (the asking, the
  timing and the one macOS notification per new version).
- `Sources/VyuClient/` — Vyu.app as a client of another Mac. `Mac/` is the
  AppKit side (the viewer window, its toolbar and chrome, the connect pane,
  Tailscale discovery); `Shared/` is symlinks to the iOS app's session code,
  compiled here as it is.
- `iOSClient/` — `Vyu.xcodeproj` and the iPhone and iPad app: `StreamClient`
  and its extensions, `DiscoveryPolicy`, `SessionLink`, `MessageReader`, the
  stream screens and layouts, `InputOverlay`, `TrackpadView`,
  `HEVCDisplayView`, `DeviceIdentity`, `SavedMacs`, `TourPolicy`, `VyuLinks`,
  `PrivacyInfo.xcprivacy`. A new file needs its four pbxproj entries by hand.
- `AndroidClient/` — the Android client: `protocol/` (pure Kotlin, the wire,
  the policies and layouts, with unit tests), `app/` (Compose), `cli/`
  (`vyu-cli`, for loopback runs). Package `io.github.cuongnq93.vyu.*`;
  `env.sh` sets JDK 17 and the Android SDK.
- `Packaging/` — Vyu.app's `Info.plist`, the debug and release entitlements
  (`VyuRelease.entitlements` holds the three profile-restricted entitlements
  and **no XML comments**: codesign feeds it to AMFI's parser, which rejects
  one), `ExportOptions-appstore.plist`, and `AppIcon.icon`, still Sill's
  artwork.
- `Scripts/` — `make-app.sh` (build, iconize, sign, `--install`),
  `make-dmg.sh`, `release.sh` (notarize and publish), `release-ios.sh`,
  `asc.swift` (App Store Connect), `nightly-notes.sh`, `vyuclient.py` (the
  wire-format test client), `vyurelay.py` (a shaping relay), `vyufeed.py` (a
  stand-in for GitHub's releases feed, for the update check's tests), and the
  harnesses `pacing/`, `audio/`, `encoder-check/`, `menu-check/`,
  `lock-check/`, `restore-probe/`, `mac-viewer/`.
- `Tests/checks/` — 77 pure checks, a folder each (`main.swift`, `run.sh`,
  usually `mutants.py`). `run-all.sh [--mutants] [name…]` runs them, as CI
  does on every pull request. A change to a checked file updates its check,
  and any stale mutant pattern, in the same commit.
- `Tests/duorig/`, `Tests/keyrig/`, `Tests/touchrig/` — TEST ONLY simulator
  rigs (a folded iPhone Duo, a hardware keyboard and mouse, synthesized
  touches). Private interfaces, simulator only.
- `.github/workflows/` — `ci.yml` (the build and the pure checks on every
  pull request), `release.yml` (a `v*` tag, in the environment `release`),
  `nightly.yml`, `testflight.yml`.

## Build and run

```
export DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer
swift build -c release
swift run -c release VyuHost                 # nothing streams until a device picks a window
swift run -c release VyuHost --synthetic     # a test pattern; no Screen Recording needed
swift run -c release VyuHost --pairing       # the home door speaks TLS and asks devices to pair
Scripts/make-app.sh                          # .build/Vyu.app, signed with Apple Development
Scripts/make-app.sh --install --open         # replace /Applications/Vyu.app and launch it
Tests/checks/run-all.sh                      # every pure check (~8 min); --mutants adds the mutants
Scripts/mac-viewer/loopback.sh               # the Mac viewer end to end, on loopback
cd AndroidClient && . ./env.sh && ./gradlew :protocol:test :app:testDebugUnitTest :app:assembleDebug
xcodebuild -project iOSClient/Vyu.xcodeproj -scheme Vyu -destination 'generic/platform=iOS Simulator' \
    ARCHS=arm64 CODE_SIGNING_ALLOWED=NO build
```

Vyu.app's log is `~/Library/Logs/Vyu/Vyu.log` (Show Log… in its menu), its
settings `defaults read io.github.cuongnq93.vyu.mac` (the update check keeps
`updateCheck` beside `updateLastCheck`, `updateETag`, `updateLatestTag`,
`updateLatestURL` and `updateNotifiedTag`), and a launch argument such as
`-maxFPS 60` or `-updateCheck 0` overrides one for a run. The update check,
in the bare binary (which has no version and never checks without these) and
in the app: `-VyuUpdateFeed http://127.0.0.1:P/latest` (a feed on this Mac
only; `Scripts/vyufeed.py P` serves one), `-VyuUpdateVersion 0.7.1`,
`-VyuUpdateNow 1` (one check at start, as Check Now) and
`-VyuUpdateInterval <s>`. Never run a test against GitHub; the macOS
notification is Vyu.app's alone. The bare
`.build/release/VyuMenuBar` binary (defaults domain `VyuMenuBar`) is the one
test host: it alone takes the `-Vyu…After` arguments, `-requirePairing` and
the `VYU_TEST_*` variables, and Vyu.app refuses each with a line.
`docs/DEVELOPMENT.md` lists every test hook and harness.

**Running a test host safely.** Always `VYU_TEST_LOOPBACK=1
VYU_TEST_SOFTWARE_ENCODER=1 VYU_TEST_NO_ROUTER=1 VYU_TEST_NO_SCREEN=1` with
`--synthetic`: loopback only, never the hardware encoder, no router probe and
no ScreenCaptureKit call. Use a test pasteboard
(`VYU_TEST_PASTEBOARD=io.github.cuongnq93.vyu.test.…`), never the real
clipboard, and delete the `VyuMenuBar` defaults domain afterwards.

## Conventions

- Swift and Apple frameworks only on the Mac and iOS; Kotlin and AndroidX on
  Android. No third-party dependency unless `docs/BRIEF.md` says so. Zero
  operating cost is a hard rule: no server, no account.
- Latency beats quality. Drop a frame rather than queue it.
- Threading is explicit: capture queue → VideoToolbox callback → network
  queue. Never `MainActor.assumeIsolated` in host code; under the CLI's
  `dispatchMain` the main queue drains on a worker thread and it traps.
- Never start a modal loop (`NSMenu.popUp`, a `runModal`, a `terminateLater`)
  from a Task or a main-queue block: only from AppKit target/action, a
  SwiftUI Button action or a run-loop Timer. Errors show inline, never in an
  alert.
- Every rule worth trusting is a pure type with a check in `Tests/checks`,
  and every check has mutants that must fail it.
- Don't build what the current step doesn't need.

## What must not change on the wire

Sill's first public builds set a compatibility floor, and Vyu still speaks
it, so a Vyu Mac and a Sill device, and the reverse, pair and stream. Changes
are additive only.

- The 14-byte header; message kinds 0–28, 32, 43, 44 and 46 and their
  payloads; the ping echo. A new field is optional, never renamed or
  retyped; a kind number is never reused; no new case in an enum an older
  peer decodes.
- TLS 1.3 at both doors with both keys pinned by SPKI SHA-256, ALPN `sill/1`
  for a session and `sill-pair/1` for a pairing connection. A host offers
  both for good; a later generation's `sill/2` only ever goes beside them.
- Pairing: the TXT keys `r` (the recognition tag), `p` (the door) and `w` (a
  password door); one kind 19 and one kind 20 per `sill-pair/1` connection;
  kind 19's `v` 1 and `v` 2 with their methods; kind 20's reasons.
- The crypto labels and salts the Current step lists, byte for byte.
- A device says hello first (kind 23) and a host's window list gives its
  version. A host that can no longer serve an older device refuses it with
  kind 22 "update" rather than serving it wrong.
- `VyuProtocol.current` (1) rises only with a change an older peer cannot
  skip, and the floor rises with it.

Vyu's own names — the bundle IDs, `vyu://`, `_vyu._tcp`, the keychain items,
the pasteboard types — are **not** on the wire, and were all renamed.

## Known, and not done here

- `docs/release-checklist.md` still describes Sill's website, Homebrew tap,
  App Store record and sponsors. Vyu has none of those: `site/` is gone, and
  the repository is both the download and the support page.
- `Packaging/AppIcon.icon` is Sill's artwork and its asset is named
  `sill.svg`; the icon is to be replaced.
- Nothing has run on a real device since the rename. Only the simulators, the
  loopback harnesses and the pure checks have seen it.
