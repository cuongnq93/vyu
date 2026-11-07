// password-copy (docs/superpowers/specs/2026-11-06-password-access-and-connect-window-design.md §7.1): every word
// of password pairing on a device, and which a refused password gets. Compiled with PasswordCopy as one
// module (../module.py).
import Foundation
var fails = 0, passes = 0
func check(_ name: String, _ ok: Bool) { if ok { passes += 1; print("ok   \(name)") } else { fails += 1; print("FAIL \(name)") }; fflush(stdout) }
typealias C = PasswordCopy
let mac = "Studio-M2"
func refusal(_ r: String?, left: Int? = nil, after: Double? = nil, oneTime: Bool = false) -> String? {
    C.refusal(reason: r, triesLeft: left, retryAfter: after, oneTime: oneTime, mac: mac)
}

check("wrong, 4 left", refusal("password", left: 4) == "Wrong password. 4 tries left.")
check("wrong, 1 left", refusal("password", left: 1) == "Wrong password. 1 try left.")
check("wrong, no count", refusal("password") == "Wrong password." && refusal("password", left: 0) == "Wrong password.")
check("a one-time password's last", refusal("password", left: 0, oneTime: true) == "Wrong one-time password. Studio-M2 shows a new one now.")
check("a one-time password, 2 left", refusal("password", left: 2, oneTime: true) == "Wrong password. 2 tries left.")
check("paused", refusal("paused", after: 900) == "Too many wrong passwords. Try again in 15 minutes.")
check("paused without a time", refusal("paused") == "Too many wrong passwords. Try again in 1 minute.")
check("off, unattended", refusal("off") == "Studio-M2 has no password set.")
check("off, one-time", refusal("off", oneTime: true) == "Studio-M2’s one-time password is off.")
check("closed: an older Mac", refusal("closed") == "Update Sill on Studio-M2 to use a password.")
check("busy", refusal("busy") == "Studio-M2 is checking another password. Try again in a moment.")
check("anything else is the caller's", refusal("code") == nil && refusal("expired") == nil && refusal(nil) == nil && refusal("later") == nil)

check("durations", C.duration(0.2) == "1 second" && C.duration(40) == "40 seconds" && C.duration(59.5) == "1 minute"
      && C.duration(60) == "1 minute" && C.duration(61) == "2 minutes" && C.duration(300) == "5 minutes"
      && C.duration(3600) == "1 hour" && C.duration(3601) == "2 hours")

let now = Date(timeIntervalSince1970: 1_800_000_000)
check("a saved Mac's line", C.savedSubtitle(route: "Wi\u{2011}Fi", lastConnected: now.addingTimeInterval(-7200), now: now) == "Wi\u{2011}Fi · Connected 2 hours ago")
check("just now", C.savedSubtitle(route: "Wired", lastConnected: now.addingTimeInterval(-30), now: now) == "Wired · Connected just now")
check("never connected: the route alone", C.savedSubtitle(route: "Direct", lastConnected: nil, now: now) == "Direct")
check("no route: the time alone", C.savedSubtitle(route: nil, lastConnected: now.addingTimeInterval(-86_400), now: now) == "Connected yesterday")
check("nothing at all", C.savedSubtitle(route: nil, lastConnected: nil, now: now) == "")

check("the words", C.tabCode(mac: mac) == "Code on Studio-M2" && C.askButton(mac: mac) == "Ask Studio-M2 for a Code"
      && C.caption(mac: mac) == "The password set in Sill on Studio-M2, or the one-time password its menu shows."
      && C.guestEnded(mac: mac) == "Your guest session on Studio-M2 ended." && C.checking == "Checking the password…"
      && C.sectionMine == "My Macs" && C.sectionNetwork == "On This Network")

print("\(passes) passed, \(fails) failed")
exit(fails == 0 ? 0 : 1)
