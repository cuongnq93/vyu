// password-copy (docs/superpowers/specs/2026-11-06-password-access-and-connect-window-design.md §7.1): every word
// of password pairing on a device, which a refused password gets, and which key a typed password may go to
// (passwordPin, the security review of 2026-11-08). Compiled with PasswordCopy as one module (../module.py).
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

// The security review of 2026-11-08: retryAfter is whatever answered chose; 1e300 trapped in Int().
check("a pause of 1e300 s: a day at most, no trap", C.duration(1e300) == "24 hours" && refusal("paused", after: 1e300) == "Too many wrong passwords. Try again in 24 hours.")
check("a pause of -1e300 s, 0 and 60: a second, a second, a minute", C.duration(-1e300) == "1 second" && C.duration(0) == "1 second" && C.duration(60) == "1 minute")
check("past a day, infinity and NaN held too", C.duration(86_401) == "24 hours" && C.duration(.infinity) == "24 hours"
      && C.duration(-.infinity) == "1 second" && C.duration(.nan) == "1 second" && C.duration(.greatestFiniteMagnitude) == "24 hours")
check("a day itself", C.duration(86_400) == "24 hours" && C.duration(86_399.5) == "24 hours" && C.duration(82_800) == "23 hours")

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

// The security review of 2026-11-08: a password's proof goes to any key only at a first pairing, an unsaved
// Mac's row; a Mac this device knows gets it pinned to its key, and one with no key to pin gets none.
let k1 = Data(repeating: 1, count: 32), k2 = Data(repeating: 2, count: 32)
typealias Pin = C.PasswordPin
func pin(saved: (key: Data?, newKey: Bool)? = nil, guest: Data? = nil, other: Bool = false) -> Pin {
    C.passwordPin(saved: saved, guestKey: guest, otherTagUnderSavedName: other)
}
check("an unsaved Mac's row: any key (a first pairing)", pin() == .anyKey)
check("a saved Mac's row (by its tag or its Bonjour name): its key alone", pin(saved: (k1, false)) == .key(k1))
check("a saved Mac that removed this device: its key, as the ask pins it", pin(saved: (k1, false), other: true) == .key(k1))
check("a saved Mac with a new key: no password (the look-alike that replays its tag)", pin(saved: (k1, true)) == .codeOnly(.newKey))
check("a saved Mac with a new key and no key at all: none either", pin(saved: (nil, true)) == .codeOnly(.newKey))
check("a saved record without a key: none (never any key)", pin(saved: (nil, false)) == .codeOnly(.noKey))
check("the guest's Mac: its key", pin(guest: k2) == .key(k2))
check("a saved Mac's key wins over a guest's", pin(saved: (k1, false), guest: k2) == .key(k1))
check("the guest's Mac under a saved Mac's name: its own key still", pin(guest: k2, other: true) == .key(k2))
check("another tag under a saved Mac's name: no key to pin, no password", pin(other: true) == .codeOnly(.otherMac))
check("the new key's words", C.newKey(mac: mac) == "Studio-M2 has a new key. Pair with the code it shows."
      && C.codeOnly(.newKey, mac: mac, device: "iPad") == C.newKey(mac: mac))
check("another tag under the name: not this Mac, no claim of a new key",
      C.codeOnly(.otherMac, mac: mac, device: "iPad") == "This isn’t the Studio-M2 this iPad paired with. Pair with the code it shows.")
check("a record without a key: its own words",
      C.codeOnly(.noKey, mac: mac, device: "Mac") == "This Mac keeps no key for Studio-M2. Pair with the code it shows.")
check("each reason its own words", Set([C.PasswordPin.CodeOnly.newKey, .otherMac, .noKey].map { C.codeOnly($0, mac: mac, device: "iPad") }).count == 3)
check("codeOnlyReason", Pin.codeOnly(.otherMac).codeOnlyReason == .otherMac && Pin.anyKey.codeOnlyReason == nil && Pin.key(k1).codeOnlyReason == nil)
var pinGrid = 0
for savedCase in 0..<4 {        // none, a key, a key that changed, no key
    for guest in [nil, k2] as [Data?] {
        for other in [false, true] {
            let saved: (key: Data?, newKey: Bool)? = savedCase == 0 ? nil : savedCase == 1 ? (k1, false) : savedCase == 2 ? (k1, true) : (nil, false)
            let got = pin(saved: saved, guest: guest, other: other)
            // The oracle: any key only when nothing about the row is known; a key only ever a known Mac's own.
            let known = saved != nil || guest != nil || other
            let ok: Bool
            switch got {
            case .anyKey: ok = !known
            case .key(let k): ok = (savedCase == 1 && k == k1) || (saved == nil && guest == k)
            case .codeOnly(let why):
                ok = known && savedCase != 1 && !(saved == nil && guest != nil)
                    && why == (savedCase == 2 ? .newKey : savedCase == 3 ? .noKey : .otherMac)
            }
            if !ok { print("FAIL pin grid: saved \(savedCase) guest \(guest != nil) other \(other): \(got)") }
            pinGrid += ok ? 0 : 1
        }
    }
}
check("every combination: any key only for a row nothing is known of, a key only a known Mac's", pinGrid == 0)

print("\(passes) passed, \(fails) failed")
exit(fails == 0 ? 0 : 1)
