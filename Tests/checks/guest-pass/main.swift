// guest-pass (docs/superpowers/specs/2026-11-06-password-access-and-connect-window-design.md §5.5): a guest's
// sessions, the 60 s it keeps after its last, one that never connects, Disconnect, and that nothing of it
// is ever more than memory (the type has no store to write, and Quit is a new GuestPass). Compiled with
// GuestPass as one module (../module.py).
import Foundation
var fails = 0, passes = 0
func check(_ name: String, _ ok: Bool) { if ok { passes += 1; print("ok   \(name)") } else { fails += 1; print("FAIL \(name)") }; fflush(stdout) }
let a = Data([1, 2, 3]), b = Data([4, 5, 6])

var p = GuestPass()
check("nobody is a guest", !p.isGuest(a) && p.names.isEmpty && p.nextExpiry() == nil)
p.admit(fingerprint: a, name: "Lan’s iPhone", model: "iPhone16,1", now: 100)
check("admitted", p.isGuest(a) && p.names[a] == "Lan’s iPhone (iPhone16,1)")
check("a guest that never connects idles from its admission", p.nextExpiry() == 160)
check("not gone at 59 s", p.expire(now: 159).isEmpty && p.isGuest(a))
check("a session starts", p.sessionStarted(a) && p.guests[a]?.sessions == 1 && p.guests[a]?.idleSince == nil && p.nextExpiry() == nil)
check("not a guest's session", !p.sessionStarted(b) && !p.sessionEnded(b, now: 0))
check("a second session", p.sessionStarted(a) && p.guests[a]?.sessions == 2)
check("one ends: still in a session", p.sessionEnded(a, now: 200) && p.guests[a]?.idleSince == nil)
check("the last ends: idle", p.sessionEnded(a, now: 210) && p.guests[a]?.idleSince == 210 && p.nextExpiry() == 270)
check("back within the grace: kept", p.expire(now: 269).isEmpty && p.sessionStarted(a) && p.guests[a]?.idleSince == nil)
_ = p.sessionEnded(a, now: 300)
let gone = p.expire(now: 360)
check("60 s after its last session: gone", gone.map(\.fingerprint) == [a] && !p.isGuest(a))
check("a session after that is nobody's", !p.sessionStarted(a))

var q = GuestPass(grace: 5)
q.admit(fingerprint: a, name: "A", model: nil, now: 0)
q.admit(fingerprint: b, name: "B", model: nil, now: 1)
_ = q.sessionStarted(a)
check("SILL_TEST_GUEST_GRACE", q.expire(now: 6).map(\.fingerprint) == [b])
check("a name without a model", GuestPass.Guest(fingerprint: a, name: "A", model: nil, joinedAt: 0).displayName == "A")
check("Disconnect: gone at once, in a session or not", q.end(a)?.name == "A" && !q.isGuest(a) && q.end(a) == nil)
q.admit(fingerprint: a, name: "A", model: nil, now: 10)
_ = q.sessionStarted(a); _ = q.sessionStarted(a)
q.admit(fingerprint: a, name: "A again", model: nil, now: 20)
check("admitted again: afresh", q.guests[a]?.sessions == 0 && q.guests[a]?.name == "A again" && q.guests[a]?.idleSince == 20)
check("sessions never go below zero", q.sessionEnded(a, now: 21) && q.guests[a]?.sessions == 0)
check("expire returns them oldest first", {
    var r = GuestPass(grace: 1)
    r.admit(fingerprint: b, name: "B", model: nil, now: 5); r.admit(fingerprint: a, name: "A", model: nil, now: 3)
    return r.expire(now: 10).map(\.name) == ["A", "B"]
}())

// The security review of 2026-11-08, H3: a guest's answer carried the Mac's own recognition key, which resolves
// the Mac's Bonjour tag on any network, for good. A guest gets 32 random bytes of its own.
let macKey = Data(repeating: 7, count: 32)
var draws = 0
func drawn() -> Data? { draws += 1; return Data((0..<32).map { UInt8(truncatingIfNeeded: $0 &* 31 &+ draws) }) }
check("a device paired for good: the Mac's own key, nothing drawn", GuestPass.recognitionKey(guest: false, macKey: macKey, draw: drawn) == macKey && draws == 0)
let g1 = GuestPass.recognitionKey(guest: true, macKey: macKey, draw: drawn), g2 = GuestPass.recognitionKey(guest: true, macKey: macKey, draw: drawn)
check("a guest: 32 bytes of its own, never the Mac's (the bug before it)", g1?.count == 32 && g1 != macKey)
check("drawn again at each admission", g1 != nil && g1 != g2 && draws == 2)
check("a draw that failed, gave another length, or the Mac's own key: no key, so the guest is not let in",
      GuestPass.recognitionKey(guest: true, macKey: macKey, draw: { nil }) == nil
      && GuestPass.recognitionKey(guest: true, macKey: macKey, draw: { Data(count: 16) }) == nil
      && GuestPass.recognitionKey(guest: true, macKey: macKey, draw: { macKey }) == nil)

// The review's follow-up: the ok's key and `access` come from the one fact, so neither can fall back to the other's.
let paidOk = GuestPass.okFields(guest: false, guestAccess: "guest", macKey: macKey, draw: drawn)
check("a paired device's ok: the Mac's key and no access", paidOk?.recognitionKey == macKey && paidOk?.access == nil)
let guestOk = GuestPass.okFields(guest: true, guestAccess: "guest", macKey: macKey, draw: drawn)
check("a guest's ok: its own 32 bytes and access guest, never the Mac's key",
      guestOk?.access == "guest" && guestOk?.recognitionKey.count == 32 && guestOk?.recognitionKey != macKey)
check("a guest's ok whose draw failed: none at all (never the Mac's key)",
      GuestPass.okFields(guest: true, guestAccess: "guest", macKey: macKey, draw: { nil }) == nil
      && GuestPass.okFields(guest: true, guestAccess: "guest", macKey: macKey, draw: { macKey }) == nil)

print("\(passes) passed, \(fails) failed")
exit(fails == 0 ? 0 : 1)
