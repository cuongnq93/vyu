# Security

Vyu lets an iPhone or iPad see and control a Mac, so a flaw in it matters.
If you find one, please report it privately.

## Reporting a problem

Use **Report a vulnerability** on this repository's
[Security tab](https://github.com/cuongnq93/vyu/security/advisories/new)
(GitHub's private vulnerability reporting). Say what you found, how to
reproduce it, and which versions of Vyu for Mac and of the iPhone and iPad app
you tried (Vyu for Mac's is at the foot of its Settings › General). Please
don't open a public issue or pull request for it, and give a fix time to ship
before you publish anything.

Fixes ship in the newest
[release](https://github.com/cuongnq93/vyu/releases/latest), whose update
check tells everyone who has Vyu for Mac.

## What is in scope

- The connection on the Mac's own networks, over a USB cable and with Direct
  Wireless Connection: what Vyu for Mac accepts, and what a device can make
  it do.
- A locked Mac, or one switched to another user: a device should see none of
  it, and nothing a device sends should act on it, but a paired device's typing
  at its own lock screen.
- Remote Access's connection, and pairing, at home and away: the QR code, the
  typed code, `vyu://pair` links, a USB cable's automatic pairing, Require
  pairing, and the paired devices and keys Vyu for Mac keeps in the keychain.
- What another app on the Mac can make Vyu for Mac do by starting it, or a
  copy of it, with arguments and an environment of its own: it then runs with
  Vyu's Screen Recording and Accessibility permissions.
- The update check, which asks GitHub's releases feed about once a day,
  downloads nothing, and opens only a release page of this repository.

Known, and by design: with Require pairing off (Settings › Devices), any
device on the Mac's own networks, one nearby while Direct Wireless Connection
is on, and any app on the Mac itself connect without pairing, still
encrypted; only a paired device can turn Direct Wireless Connection on or off
from its settings panel. An iPhone or iPad that connects that way takes
whatever key answers when its row is tapped, so another Mac on the network
that takes the Mac's name could answer that tap; its automatic reconnect goes
back only to the key it connected to, and a paired device checks the Mac's key
every time. With Show the pairing window to screen sharing on (Settings ›
Devices, off by default), Screen Sharing and other remote desktop apps show the
pairing window, so anyone who can see the Mac's screen remotely can read its
code. `VyuHost`, the command-line host for development, keeps a plain home
door, with no pairing and no encryption, unless it runs with `--pairing`. Vyu
for Mac 0.3.1 and earlier had no pairing and no encryption at home: update to
the newest release.

Known, and not fixed yet:

- Vyu for Mac's list of the other Macs it connects to as a client, with the
  keys it checks them by, lives in its preferences
  (`io.github.cuongnq93.vyu.mac`). It no longer takes that list from a launch argument,
  but another app of the same user, unsandboxed, can rewrite it with
  `defaults write`, and so put a Mac with its own key under the name of one of
  yours. Keeping the list in the keychain would close this.
- In builds of Vyu for Mac signed without the Developer ID provisioning
  profile (development builds, and any release made without it), the Mac's
  identity, its paired devices and Require pairing live in the login keychain,
  where another process of the same user can create those items before Vyu
  first does. A release built with the profile uses the data-protection
  keychain instead, where no other app can create or read them.

The development builds made from source, `VyuHost` and the bare `VyuMenuBar`
binary that `swift build` makes, take test settings that change who gets in
and what pairing needs (`VYU_TEST_…` variables, and the bare binary's
`-Vyu…After` arguments, `-requirePairing` and `-oneTimePassword`). Vyu for
Mac takes none of them, whatever its folder is called and however it is
started (a renamed copy, a link to its executable): it knows itself by its code
signature and its bundle. Vyu for Mac 0.4.0 to 0.5.1, and the nightly builds before the 0.6.0
release, knew themselves by their folder's name and take them from a renamed
copy or a link: update to the newest release.
