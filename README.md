<p align="center">
  <img src="design/icons/mac/mac_icon_legacy_1024.png" width="128" alt="Vyu’s icon: a window behind, the window you are viewing in front of it, and that Mac’s pointer in it, on a coral gradient.">
</p>

# Vyu

Any window from your Mac, on your iPhone and iPad.

Vyu shows a window from your Mac, or the whole desktop, on your iPhone or
iPad. You use it there with touch, a trackpad, a keyboard or Apple Pencil.
Vyu for Mac captures the window, encodes it as HEVC video and sends it to the
Vyu app on your device. Your taps, clicks, scrolls and keys go back to your
Mac. Your Mac and your device connect on the same network, over a USB cable,
with Direct Wireless Connection when they share no network, or through your
own VPN, such as Tailscale, with Remote Access. There is no account and no
server in between.

[![CI](https://github.com/cuongnq93/vyu/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/cuongnq93/vyu/actions/workflows/ci.yml)

Vyu for Mac is a free download from
[Releases](https://github.com/cuongnq93/vyu/releases/latest). Vyu for iPhone
and iPad is not in the App Store: build it from source (below).

Vyu is a fork of [Sill](https://github.com/Saffsanity/sill) by Noah Saffer,
Apache-2.0; its files have been modified. See NOTICE.

## Screenshots

Vyu for Mac. Every Mac, device and window in these is made up.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="design/screenshots/vyu-main-window-dark.jpg">
  <img src="design/screenshots/vyu-main-window-light.jpg" width="820" alt="Vyu for Mac’s window. On the left, this Mac: its name, a one-time password that is off, and the devices it serves, a streamed Safari window and an iPad at 118 fps. On the right, Connect to another Mac, with three Macs as tiles: iMac (Home), not on this network; Mac mini (Office) on Wi-Fi; MacBook Pro, away from home.">
</picture>

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="design/screenshots/vyu-viewer-dark.jpg">
  <img src="design/screenshots/vyu-viewer-light.jpg" width="820" alt="Vyu for Mac viewing another Mac, called Studio Mac. Its desktop fills the window, with the pointer in a window on it, and the viewer’s toolbar above: Windows, Apps, Desktop, Text Size, Settings and Disconnect.">
</picture>

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="design/screenshots/vyu-pairing-dark.jpg">
  <img src="design/screenshots/vyu-pairing-light.jpg" width="440" alt="Vyu’s pairing window on the Mac: a QR code to scan from the iPhone or iPad, the Mac’s address, the twelve-digit code to type instead, and how long the code lasts.">
</picture>

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="design/screenshots/vyu-settings-dark.jpg">
  <img src="design/screenshots/vyu-settings-light.jpg" width="520" alt="Vyu’s Settings on the Mac, the Streaming tab: a frame rate limit of 120 fps, Balanced quality at Retina resolution, a separate quality for away from home, Prioritize encoding speed off and Send audio on.">
</picture>

## Requirements

- A Mac with Apple silicon or an Intel processor, on macOS 14 or later.
- An iPhone or iPad with iOS 17 or iPadOS 17 or later.
- On your Mac, Vyu asks for Screen Recording, to show your windows, and
  Accessibility, to click, scroll and type for you and to move and size the
  window it shows. On macOS 15 or later, also allow Local Network. On your
  iPhone or iPad, Vyu asks for Local Network, to find your Mac, and for the
  camera when you scan your Mac's pairing code (you can type the code
  instead).
- Your Mac and your device on the same network, joined by a USB cable, or near
  each other with Direct Wireless Connection on. Away from home, your own VPN,
  such as Tailscale, with Remote Access on.

## How it works

- **Vyu for Mac** opens a window that lists the devices it serves and the Macs
  it can connect to, and keeps a menu bar item. When your device picks a window, or
  the whole desktop, Vyu captures it with ScreenCaptureKit and encodes it as
  HEVC with VideoToolbox, on the hardware video encoder in your Mac (or, while
  that is busy, in software). It captures nothing while no device is connected.
- **The picture** goes over an encrypted connection (TLS 1.3) straight to the
  Vyu app on your iPhone or iPad, which decodes and shows it. When the
  encoder or the link falls behind, Vyu drops frames rather than queue them,
  so the picture stays current.
- **Your input** goes back the same way: taps and clicks, scrolls with
  momentum, the on-screen trackpad, keys and typed text, and Apple Pencil as
  the pointer. Vyu for Mac turns it into mouse and keyboard events, which
  needs Accessibility. A keyboard attached to your device types on your Mac as
  soon as the picture shows, Esc included, and a trackpad or a mouse scrolls
  the window under its pointer. Chinese, Japanese, Korean and other languages
  whose input methods compose text are typed with the keyboards you set up on
  your device: you compose and choose there, and what you choose is typed on
  your Mac. Dictation types on your Mac too. Reverse Scrolling, in the settings
  panel, turns a finger's scroll and the on-screen trackpad's the other way.
  Three fingers swipe and pinch as on a Mac's trackpad: Mission Control, App
  Exposé, the Spaces, Apps and Show Desktop, through the keyboard shortcuts
  your Mac has for them.
  Pinch the picture to zoom it, up to 5×, around the point between your
  fingers; two fingers move a zoomed picture, and a pinch all the way out
  shows the whole picture again.
- **On iPhone**, held upright, the picture is on top with buttons, keys and a
  trackpad below. Larger Picture, in the settings panel, gives a window's
  picture the room of the window thumbnails, down to where the keyboard comes
  up; the Desktop keeps the usual layout. With the virtual display (on unless
  you turn it off in Vyu for Mac), your Mac makes a window fill the taller
  picture; with it off, once you set the window's text size with Aa.
- **The clipboard** goes both ways while Share Clipboard is on, in both apps:
  text you copy on your Mac is ready to paste on your device, and Paste in
  Vyu pastes what you copied on your device where your Mac's cursor is (with
  Paste on … Right Away off, it only goes to your Mac's clipboard, where you
  press ⌘V). Vyu never reads your device's clipboard by itself.
- **Sound from your Mac** is a beta, on by default; Send audio in
  Vyu's Settings on your Mac, or in the settings panel of Vyu on
  your iPhone or iPad, turns it off and on. Vyu for Mac captures the sound of
  the window's app, or of every app for the Desktop, and every connected device
  plays it a moment behind the picture, never ahead of it. Your Mac keeps
  playing it too, and Mute in a device's settings panel silences it on that
  device alone.
- **On iPhone Duo**, Vyu follows the hinge: open it flat and your Mac fills
  the inner display; half open, the picture is above the fold with a trackpad
  and keys below; closed, Vyu runs on the cover display. Nothing you touch
  sits on the fold.
- **The menus** of the app you use reach your device too: in the iPad's own
  menu bar on iPadOS 26 or later, and behind the Menus button in Vyu's bar.
  Vyu for Mac reads each menu from the app as you open it and chooses the
  item you pick, through Accessibility. When someone moves the mouse at your
  Mac, your device shows the pointer where it is.
- **The connect screen** on your device shows each Mac as a tile, a paired Mac
  with its screen as your last session with it ended. The picture stays on
  your device until you remove it or forget the Mac. The button beside
  "Connect to a Mac" lists them instead, and Vyu remembers which you chose.
- **A short tour** shows Vyu's controls the first time your device shows a
  Mac's picture, and once more after an update that adds controls, with
  what's new marked New; Take the Tour, in the settings panel, shows it again.
- **Nearby**, your device finds your Mac with Bonjour on your local network.
  Over a USB cable, your Mac shows as Wired and the connection uses the cable.
  With no shared network, Direct Wireless Connection (off by default) connects
  over peer-to-peer Wi-Fi, the way AirDrop does.
- **Pairing**: you pair each iPhone or iPad with your Mac once. Tap your Mac on
  the device, and your Mac shows a code: scan it, or type its 12 digits. Over
  a USB cable the device pairs by itself. From then on each end knows the
  other's key, and every connection, nearby or away, is pinned to those keys.
  In Vyu's Settings on your Mac, Devices lists the devices you paired, and
  you can remove any of them there. If you use your Mac through Screen Sharing
  or another remote desktop app, as you would a Mac without a display, Vyu's
  pairing window doesn't show there until you turn on Show the pairing window
  to screen sharing in the same place. It is off by default: while it is on,
  anyone who can see your Mac's screen remotely can read the code.
- **Away from home**, Remote Access (off by default) lets the devices you
  paired reach your Mac through your own VPN or a port you forward on your
  router; a device learns how the next time it connects at home with Remote
  Access on. A device away from home gets a quality of its own, Low at Standard
  resolution until you pick another there or in Vyu's settings, so a slow
  connection never starts at your home quality; your home quality comes back
  as soon as a device at home connects. When your device comes home and your
  network lists your Mac, the session moves to your network by itself.
- **When the link can't keep up**, Vyu for Mac notices that it is holding
  frames back and tells your device, which says so over the picture and, in
  its Settings, offers a quality the link can carry.
- **Text size**: Aa on your device resizes the window you stream, through
  Accessibility, so its text shows at the size you pick, and keeps it at that
  size while it streams, on the virtual display or, with that off, on your
  Mac's screen. The window goes back to its own size and place when Vyu stops
  showing it: you pick another window or the Desktop, your last device
  disconnects, or you quit Vyu. With the virtual display off, a window you
  moved on your Mac meanwhile keeps its new place, and Aa starts at Off, which
  leaves the window as it is: slide Aa back to Off and a window Vyu resized
  goes back at once. Aa sizes a window, so it's dimmed while the Desktop shows.
- **The virtual display**, on unless you turn it off in
  Vyu's Settings on your Mac, or in the settings panel of Vyu on your iPhone
  or iPad, moves the window you stream onto a display of
  its own on your Mac, sized for your device, so it keeps updating when other
  windows cover it. The window leaves your Mac's screen while it streams and
  comes back where it was. The display uses a private macOS API, which is one
  reason Vyu for Mac is a direct download and not a Mac App Store app; if
  a macOS update breaks it, Vyu streams the window where it is.

Good to know: Vyu shows one window, or the whole desktop, at a time, and it
plays your Mac's sound on your device as a beta, on by default. While the
virtual display is on, the window your device shows isn't on your Mac's screen
until you stop. The clipboard carries text only, up to 256 KB at a time, and
only between apps that both have it. Your Mac needs to be awake, with Vyu
open. Vyu may not be able to wake it. After a restart Vyu opens only once
someone logs in, with Launch at Login on.
Only the iPhones and iPads you paired can connect, unless you turn off Require
pairing in Settings › Devices; then any device on your network can, still
encrypted. Pairing at home came with Vyu for Mac 0.4.0 and Vyu for iPhone and
iPad 0.5 (2), and each needs the other: the iPhone and iPad app shows an older
Vyu for Mac as "Update Vyu", and an older iPhone and iPad app can't connect
to Vyu for Mac 0.4.0 or later at home. Since 0.5.1 the two apps share one
version number for each release. With Vyu for Mac 0.3.1 or earlier,
connections on your local network, over the cable and over Direct Wireless
Connection are not encrypted, and anything that reaches your Mac there can
connect without pairing: update it.
Once a day Vyu for Mac asks GitHub whether a newer version has been released,
and tells you in its menu, in its window and with one notification; it sends
only its own version, and opens the release's page for you to download. Turn
it off in Settings › General.
Nightly builds: every night main changes, a notarized Vyu for Mac built from it
goes to the [nightly pre-release](https://github.com/cuongnq93/vyu/releases/tag/nightly).
A nightly is tested less than a release and can break; Vyu's update check never
offers one, and going back from a nightly Vyu for Mac to the release keeps its
settings and paired devices.

## Building from source

You need a Mac with Xcode (Vyu is built with Xcode 27; the iPhone and iPad
app needs Xcode 27.1 or later, for the iPhone Duo's hinge and fold), selected
as the active developer directory, with its license accepted.

Vyu for Mac, from the repository's folder:

```
Scripts/make-app.sh --install --open
```

This builds Vyu.app with SwiftPM, signs it with your Apple Development
identity, replaces /Applications/Vyu.app and opens it. If that was the Vyu
for Mac you downloaded, grant Screen Recording and Accessibility again and
pair each device again: the download keeps its key and paired devices in the
data-protection keychain, which only a Developer ID build with the project's
provisioning profile reads, and a build of your own keeps them in your login
keychain. Without `--install` it only builds `.build/Vyu.app`. With no Apple
Development identity it signs ad hoc, and then Screen Recording and
Accessibility have to be granted again after every build.

For work on the host itself, `swift run -c release VyuHost` runs the same
host on the command line, with one difference: unless you add `--pairing`, its
home door is plain and open, with no pairing and no encryption, and any device
on your network can connect to it, so run it only while developing. The App
Store's Vyu for iPhone and iPad never dials such a door ("Update Vyu"); a
Debug build from this repository can ([docs/DEVELOPMENT.md](docs/DEVELOPMENT.md),
Pairing at home). With `--synthetic` it streams a test pattern with no Screen
Recording needed.

The iPhone and iPad app:

1. Open `iOSClient/Vyu.xcodeproj`.
2. In the Vyu target's Signing & Capabilities, pick your team, and change the
   bundle identifier `io.github.cuongnq93.vyu` to one of your own.
3. Run it on an iPhone or iPad on the same network as your Mac, and tap your
   Mac. The first time, a Vyu for Mac built from this repository asks you to
   pair: scan the code it shows, or connect the device with a USB cable.

[docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) has the rest: every command-line
flag, the test tools and the simulator harness, permissions and how to reset
them, Remote Access, troubleshooting and releases.

## Contributing

Issues are welcome: bug reports, questions and ideas. For a pull request, keep
to the conventions and decisions in [CLAUDE.md](CLAUDE.md): Swift and Apple
frameworks only, no third-party dependencies, nothing that needs a server, and
latency before picture quality. Open an issue before starting anything large.
Before a pull request, `Tests/checks/run-all.sh` runs the same pure checks as
CI, in about five minutes and with no device.
Contributions are accepted under the project's license. Please report a
security problem privately, as [SECURITY.md](SECURITY.md) says, not in a
public issue.

## License

Vyu is licensed under the [Apache License 2.0](LICENSE). It is a fork of
[Sill](https://github.com/Saffsanity/sill), Copyright 2026 Noah Saffer, whose
files have been modified; see [NOTICE](NOTICE).
