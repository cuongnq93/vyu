// connect-rows (docs/superpowers/specs/2026-11-06-password-access-and-connect-window-design.md §6.2): the
// connect window's two groups, each row's kind, second line, trailing word, symbol and Forget, this Mac's own
// row left out, a saved Mac that pairs again opened on Password and Code, and the order. Compiled with
// ConnectRows and PasswordCopy as one module (../module.py).
import Foundation
var fails = 0, passes = 0
func check(_ name: String, _ ok: Bool) { if ok { passes += 1; print("ok   \(name)") } else { fails += 1; print("FAIL \(name)") }; fflush(stdout) }
typealias R = ConnectRows
let now = Date(timeIntervalSince1970: 1_800_000_000)
let wifi = "Wi\u{2011}Fi"
func found(_ id: String, _ name: String, remote: Bool = false, macID: String? = nil, byName: String? = nil,
           word: R.Word = .method, route: String? = wifi, password: Bool = true) -> R.Found {
    R.Found(id: id, name: name, remote: remote, macID: macID, savedByName: byName, word: word, route: route, takesPassword: password)
}
let saved = [
    R.Saved(macID: "M1", name: "Mac mini (Office)", form: "mini", lastConnected: now.addingTimeInterval(-7200)),
    R.Saved(macID: "M2", name: "MacBook Pro", form: "laptop", lastConnected: nil),
    R.Saved(macID: "M3", name: "iMac (Home)", form: "imac", lastConnected: nil),
]
let rows = R.rows(found: [
    found("network:Mac mini (Office)", "Mac mini (Office)", macID: "M1"),
    found("remote:M2", "MacBook Pro", remote: true, macID: "M2", route: nil),
    found("network:Studio-M2", "Studio-M2", word: .notPaired),
    found("network:Old iMac", "Old iMac", word: .updateSill, route: "Wired"),
    found("network:Open Mac", "Open Mac", word: .openDoor),
    found("network:This Mac", "This Mac", word: .notPaired),
    found("network:Mac (2)", "Mac (2)", byName: "M3"),
], saved: saved, own: "This Mac", now: now)

check("My Macs: the saved ones, by name", rows.mine.map(\.name) == ["Mac (2)", "Mac mini (Office)", "MacBook Pro"])
check("On This Network: the others, by name", rows.network.map(\.name) == ["Old iMac", "Open Mac", "Studio-M2"])
check("this Mac's own row never shows", !(rows.mine + rows.network).contains { $0.name == "This Mac" })
let mini = rows.mine.first { $0.name == "Mac mini (Office)" }!
check("a saved row: Connect, its symbol, its line", mini.kind == .saved && mini.symbol == "macmini"
      && mini.subtitle == "\(wifi) · Connected 2 hours ago" && mini.forgetID == "M1" && mini.foundID == "network:Mac mini (Office)")
let away = rows.mine.first { $0.name == "MacBook Pro" }!
check("a Remote row: away from home", away.kind == .saved && away.subtitle == "Away from home" && away.symbol == "laptopcomputer" && away.forgetID == "M2")
let byName = rows.mine.first { $0.name == "Mac (2)" }!
check("a row taken by name alone: saved, but no Forget", byName.kind == .saved && byName.forgetID == nil && byName.symbol == "desktopcomputer")
check("a saved Mac listed by a row taken by name is not listed again", !rows.mine.contains { $0.name == "iMac (Home)" })
let rows2 = R.rows(found: [], saved: saved, own: nil, now: now)
check("listed nowhere: absent, dimmed, Forget only", rows2.mine.count == 3 && rows2.mine.allSatisfy {
    $0.kind == .absent && $0.subtitle == "Not on this network" && $0.foundID == nil && $0.forgetID != nil && $0.id.hasPrefix("saved:") })
let studio = rows.network.first { $0.name == "Studio-M2" }!
check("not paired: pairs first", studio.kind == .needsPairing && studio.trailing == "Not Paired" && studio.subtitle == wifi && studio.takesPassword)
let old = rows.network.first { $0.name == "Old iMac" }!
check("an older Sill: update, no password", old.kind == .needsUpdate && old.trailing == "Update Sill" && old.subtitle == "Wired" && !old.takesPassword)
let open = rows.network.first { $0.name == "Open Mac" }!
check("an open door: connects, says so", open.kind == .connects && open.subtitle == "\(wifi) · Open to any device" && open.trailing == nil)
let plain = R.rows(found: [found("network:Plain", "Plain", word: .method, route: nil), found("network:Cable", "Cable", word: .pairsOverCable, route: "Wired")],
                   saved: [], own: nil, now: now).network
check("a plain door and the cable connect", plain.map(\.kind) == [.connects, .connects] && plain.first { $0.name == "Plain" }?.subtitle == "")
check("an open door without a route", R.rows(found: [found("n:O", "O", word: .openDoor, route: nil)], saved: [], own: nil, now: now).network.first?.subtitle == "Open to any device")
check("a Remote row named as this Mac still shows", R.rows(found: [found("remote:M2", "This Mac", remote: true, macID: "M2", route: nil)],
                                                          saved: saved, own: "This Mac", now: now).mine.contains { $0.foundID == "remote:M2" })
// The final review: a saved Mac that removed this device (DiscoveryPolicy.rowWord's Not paired), or one on the
// cable that pairs again, opens on Password and Code like an unsaved one, and stays in My Macs with its Forget.
let again = R.rows(found: [
    found("network:Mac mini (Office)", "Mac mini (Office)", macID: "M1", word: .notPaired),
    found("network:MacBook Pro", "MacBook Pro", macID: "M2", word: .pairsOverCable, route: "Wired", password: false),
    found("network:Mac (2)", "Mac (2)", byName: "M3", word: .notPaired),
], saved: saved, own: nil, now: now)
let removed = again.mine.first { $0.name == "Mac mini (Office)" }
check("a saved Mac that removed this device pairs first, in My Macs with its Forget",
      again.network.isEmpty && removed?.kind == .needsPairing && removed?.trailing == "Not Paired" && removed?.forgetID == "M1"
      && removed?.foundID == "network:Mac mini (Office)" && removed?.symbol == "macmini" && removed?.subtitle == "\(wifi) · Connected 2 hours ago"
      && removed?.takesPassword == true)
let cabled = again.mine.first { $0.name == "MacBook Pro" }
check("a saved Mac pairing again over the cable pairs first too", cabled?.kind == .needsPairing && cabled?.trailing == "Not Paired"
      && cabled?.forgetID == "M2" && cabled?.takesPassword == false)
let byNameAgain = again.mine.first { $0.name == "Mac (2)" }
check("one taken by name alone that reads Not paired: pairs first, still no Forget", byNameAgain?.kind == .needsPairing && byNameAgain?.forgetID == nil)
check("a saved Mac's own row stays Connect", mini.trailing == nil && away.trailing == nil)
check("a tag naming no saved Mac is not saved", R.rows(found: [found("n:X", "X", macID: "GONE", word: .notPaired)], saved: [], own: nil, now: now).network.first?.kind == .needsPairing)
check("symbols", R.symbol(form: "laptop") == "laptopcomputer" && R.symbol(form: "mini") == "macmini" && R.symbol(form: "studio") == "macstudio"
      && R.symbol(form: "pro") == "macpro.gen3" && R.symbol(form: "imac") == "desktopcomputer" && R.symbol(form: "desktop") == "desktopcomputer"
      && R.symbol(form: nil) == "desktopcomputer" && R.symbol(form: "toaster") == "desktopcomputer")
let same = R.rows(found: [found("network:B", "Mac"), found("direct:A", "Mac")], saved: [], own: nil, now: now).network
check("one name twice: by id", same.map(\.id) == ["direct:A", "network:B"])
check("names sort as Finder does", R.rows(found: [found("a", "Mac 10"), found("b", "Mac 9")], saved: [], own: nil, now: now).network.map(\.name) == ["Mac 9", "Mac 10"])

print("\(passes) passed, \(fails) failed")
exit(fails == 0 ? 0 : 1)
