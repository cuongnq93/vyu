import Foundation

// Checks MainWindowContent (Sources/SillMenuBar), what Sill's main window lists in its Devices group:
// what streams first, then each device connected to this Mac, then each guest a one-time password let
// in; a guest whose name is a connected device's is that device's row, which gains its Disconnect and
// the word "Guest" before the live numbers, so one device is one row; a guest with no connection of its
// own says how long it has been connected instead, never under a minute, as the status menu's line did.
// And the words both groups use. Pure: Foundation only, no window and no host.

var failures = 0
var checks = 0
func check<T: Equatable>(_ desc: String, _ got: T, _ want: T) {
    checks += 1
    if got == want { print("ok: \(desc)"); return }
    failures += 1
    print("FAIL: \(desc): got \(got), want \(want)")
}

let now = Date(timeIntervalSince1970: 1_800_000_000)
func guest(_ name: String, id: String = "G1", minutesAgo: Double = 7, inSession: Bool = true) -> MainWindowContent.Guest {
    MainWindowContent.Guest(id: id, name: name, joinedAt: now.addingTimeInterval(-minutesAgo * 60), inSession: inSession)
}
/// A row that is missing, so a mutant that drops one gives a FAIL line rather than a crash.
let noRow = MainWindowContent.Row(id: "none", symbol: "none", title: "none")
func row(_ group: MainWindowContent.Group, _ i: Int) -> MainWindowContent.Row {
    group.rows.indices.contains(i) ? group.rows[i] : noRow
}

let source = MainWindowContent.Row(id: "source", symbol: "macwindow", title: "Safari — Apple Developer",
                                   detail: "3024×1898 · 118 of 120 fps · 30 Mbps · Wi-Fi")
let ipad = MainWindowContent.Row(id: "d1", symbol: "ipad", title: "iPad (iPad14,1)",
                                 detail: "118 fps · frame age 9 ms · RTT 7 ms · Wi-Fi")
let iphone = MainWindowContent.Row(id: "d2", symbol: "iphone", title: "iPhone (iPhone17,1)",
                                   detail: "60 fps · frame age 11 ms · RTT 8 ms · Direct")

// Nothing connected: no row of a device, and the one line that says so. A stream with no device left
// still shows what streams (the host stops capture a moment later), and the line beside it.
let empty = MainWindowContent.devices(source: nil, devices: [], guests: [], now: now)
check("nothing connected: no rows", empty.rows, [])
check("nothing connected: the line", empty.empty, MainWindowContent.emptyDevices)
let sourceOnly = MainWindowContent.devices(source: source, devices: [], guests: [], now: now)
check("a stream with no device: the stream's row", sourceOnly.rows.map(\.id), ["source"])
check("a stream with no device: the line stays", sourceOnly.empty, MainWindowContent.emptyDevices)

// What streams first, then the devices in the order the host gives them.
let two = MainWindowContent.devices(source: source, devices: [ipad, iphone], guests: [], now: now)
check("the stream, then each device", two.rows.map(\.id), ["source", "d1", "d2"])
check("…and no line", two.empty, nil)
check("a device's row is the host's", row(two, 1), ipad)
check("no device's row offers Disconnect", two.rows.compactMap(\.guestID), [])
let noSource = MainWindowContent.devices(source: nil, devices: [ipad], guests: [], now: now)
check("nothing streaming: the devices alone", noSource.rows.map(\.id), ["d1"])

// A guest whose name is a connected device's: that one row, with its Disconnect and "Guest" first.
let merged = MainWindowContent.devices(source: source, devices: [ipad], guests: [guest("iPad (iPad14,1)")], now: now)
check("a guest with a connection: one row", merged.rows.map(\.id), ["source", "d1"])
check("…the device's row disconnects it", row(merged, 1).guestID, "G1")
check("…and says Guest before the numbers", row(merged, 1).detail,
      "Guest · 118 fps · frame age 9 ms · RTT 7 ms · Wi-Fi")
check("…the stream's row is untouched", row(merged, 0), source)
// The host marks a guest's connection "‹name› (guest)" (RemoteAccess's trust snapshot), which is how a
// guest with a session is found; the row then says Guest once, in its detail.
let marked = MainWindowContent.Row(id: "d4", symbol: "iphone", title: "Lan’s iPhone (iPhone16,1) (guest)",
                                   detail: "60 fps · frame age 11 ms · RTT 8 ms · Wi-Fi")
let liveGuest = MainWindowContent.devices(source: nil, devices: [marked],
                                          guests: [guest("Lan’s iPhone (iPhone16,1)")], now: now)
check("a guest's own connection: one row", liveGuest.rows.map(\.id), ["d4"])
check("…its Disconnect", row(liveGuest, 0).guestID, "G1")
check("…the mark dropped from the name", row(liveGuest, 0).title, "Lan’s iPhone (iPhone16,1)")
check("…Guest said once, in the detail", row(liveGuest, 0).detail,
      "Guest · 60 fps · frame age 11 ms · RTT 8 ms · Wi-Fi")
check("the mark is the host's", MainWindowContent.guestMark, " (guest)")
check("a name that only starts the same is another device",
      MainWindowContent.matches(device: "iPad (iPad14,1) (guest) (2)", guest: "iPad (iPad14,1)"), false)

let bare = MainWindowContent.Row(id: "d3", symbol: "ipad", title: "iPad (iPad14,1)")
let mergedBare = MainWindowContent.devices(source: nil, devices: [bare], guests: [guest("iPad (iPad14,1)")], now: now)
check("a guest on a device with no numbers yet: Guest alone", row(mergedBare, 0).detail, "Guest")

// A guest with no connection of its own (its session has not registered, or it is in its 60 seconds):
// a row of its own, after the devices, with how long it has been connected.
let alone = MainWindowContent.devices(source: nil, devices: [ipad], guests: [guest("Lan’s iPhone (iPhone16,1)")], now: now)
check("a guest with no row of its own: after the devices", alone.rows.map(\.id), ["d1", "guest:G1"])
check("…its symbol", row(alone, 1).symbol, MainWindowContent.guestSymbol)
check("…its name", row(alone, 1).title, "Lan’s iPhone (iPhone16,1)")
check("…how long", row(alone, 1).detail, "Guest · connected 7 min")
check("…and its Disconnect", row(alone, 1).guestID, "G1")
check("…the device's row keeps its own", row(alone, 0), ipad)

// The minutes: whole minutes down, never under one, as the status menu's line read.
for (seconds, want) in [(0.0, 1), (1.0, 1), (59.0, 1), (60.0, 1), (119.0, 1), (120.0, 2), (3_600.0, 60)] {
    let g = MainWindowContent.devices(source: nil, devices: [], guests: [guest("G", minutesAgo: seconds / 60)], now: now)
    check("a guest \(Int(seconds)) s in reads \(want) min", row(g, 0).detail, "Guest · connected \(want) min")
}
// A clock set back, or a guest that joined in the same instant: still a minute, never zero or less.
let future = MainWindowContent.devices(source: nil, devices: [], guests: [guest("G", minutesAgo: -5)], now: now)
check("a guest that joined after now still reads 1 min", row(future, 0).detail, "Guest · connected 1 min")

// Out of its session (GuestPass keeps it 60 s): no count, since nothing is connected to count.
let gone = MainWindowContent.devices(source: nil, devices: [], guests: [guest("G", inSession: false)], now: now)
check("a guest out of its session", row(gone, 0).detail, "Guest · not connected")
check("…still disconnects", row(gone, 0).guestID, "G1")
check("…and is no empty group", gone.empty, nil)

// Several guests, one of them a connected device's.
let mixed = MainWindowContent.devices(source: nil, devices: [ipad, iphone],
                                      guests: [guest("iPhone (iPhone17,1)", id: "GA", minutesAgo: 2),
                                               guest("Lan’s iPhone (iPhone16,1)", id: "GB", minutesAgo: 9)], now: now)
check("two guests, one with a connection: three rows", mixed.rows.map(\.id), ["d1", "d2", "guest:GB"])
check("…the connected one merged", row(mixed, 1).guestID, "GA")
check("…the other is its own row", row(mixed, 2).guestID, "GB")
check("…in the order the host gives them", row(mixed, 2).detail, "Guest · connected 9 min")
// Two guests of the same name: each takes one row, never both the same.
let same = MainWindowContent.devices(source: nil, devices: [ipad],
                                     guests: [guest("iPad (iPad14,1)", id: "GA"), guest("iPad (iPad14,1)", id: "GB")], now: now)
check("two guests of one name: the first merges, the second is its own row", same.rows.map(\.guestID), ["GA", "GB"])
check("…and the second's id is its own", row(same, 1).id, "guest:GB")

// The group as text (the previews and the TEST ONLY report).
check("the text of a group", MainWindowContent.dump(alone),
      "· iPad (iPad14,1) — 118 fps · frame age 9 ms · RTT 7 ms · Wi-Fi\n· Lan’s iPhone (iPhone16,1) — Guest · connected 7 min  [Disconnect]\n")
check("the text of an empty group", MainWindowContent.dump(empty), MainWindowContent.emptyDevices + "\n")

// The sidebar's card for this Mac: its name, how devices reach it, and what Copy takes.
let listed = MainWindowContent.thisMac(name: "Noah’s MacBook Pro", advertisedName: "Noah’s MacBook Pro", remoteAccess: "Off")
check("the Mac's name", listed.name, "Noah’s MacBook Pro")
check("…how devices reach it", listed.network, "“Noah’s MacBook Pro” on this network")
check("…Remote Access off: no line", listed.remote, nil)
check("…Copy takes the name devices see", listed.copy, "Noah’s MacBook Pro")
let renamed = MainWindowContent.thisMac(name: "Mac mini", advertisedName: "Mac mini (2)", remoteAccess: "On · Tailscale")
check("the Mac's own name wins over Bonjour's", renamed.name, "Mac mini")
check("…Bonjour's is the line under it", renamed.network, "“Mac mini (2)” on this network")
check("…and Copy takes it", renamed.copy, "Mac mini (2)")
check("Remote Access on: its own line", renamed.remote, "Remote Access: On · Tailscale")
let notYet = MainWindowContent.thisMac(name: nil, advertisedName: nil, remoteAccess: nil)
check("nothing listed yet: the name", notYet.name, MainWindowContent.noName)
check("…and why", notYet.network, MainWindowContent.notOnNetwork)
check("…with nothing to copy", notYet.copy, nil)
check("…and no Remote Access line", notYet.remote, nil)
let test = MainWindowContent.thisMac(name: "Mac mini", advertisedName: nil, remoteAccess: "Off", synthetic: true)
check("a test host says so", test.network, MainWindowContent.testPattern)
let blank = MainWindowContent.thisMac(name: "", advertisedName: "Studio", remoteAccess: nil)
check("an empty name falls through to Bonjour's", blank.name, "Studio")

// The sidebar's foot: what Sill is doing, or the first thing that needs the user.
check("nothing needs the user: the headline, green",
      MainWindowContent.status(headline: "Streaming to iPad", attention: []),
      MainWindowContent.Status(ok: true, text: "Streaming to iPad"))
check("something does: the first of them, orange",
      MainWindowContent.status(headline: "Waiting for a Device", attention: ["Allow Screen Recording…", "Allow Accessibility…"]),
      MainWindowContent.Status(ok: false, text: "Allow Screen Recording…"))

// The words, as the window and the status menu use them.
check("the window's title", MainWindowContent.windowTitle, "Sill")
check("the first group", MainWindowContent.devicesHeading, "Devices")
check("the second group", MainWindowContent.macsHeading, "Macs")
check("nothing connected", MainWindowContent.emptyDevices, "No iPhone or iPad is connected.")
check("pairing", MainWindowContent.pairButton, "Pair iPhone or iPad…")
check("a Mac being viewed", MainWindowContent.viewing("MacBook Pro"), "Viewing MacBook Pro")
check("its two buttons", [MainWindowContent.showButton, MainWindowContent.disconnectButton], ["Show", "Disconnect"])
check("a guest's Disconnect, as VoiceOver hears it", MainWindowContent.disconnectGuest("Lan’s iPhone"),
      "Disconnect Lan’s iPhone")

print(failures == 0 ? "main-window: \(checks) checks passed" : "main-window: \(failures) of \(checks) FAILED")
exit(failures == 0 ? 0 : 1)
