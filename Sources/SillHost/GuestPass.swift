import Foundation

/// The guests the one-time password let in (spec §5.5): a key, its device's name and model, when it joined
/// and how many sessions it runs. Memory only: never the identity store, never the trust list a store
/// keeps, so a guest is gone at Quit. A guest with no session for `grace` seconds is gone too (its device
/// may come back within it after a dropped connection); one that never opens a session goes the same way.
/// Pure: `now` is passed in (monotonic seconds).
struct GuestPass: Sendable {
    struct Guest: Equatable, Sendable {
        let fingerprint: Data
        var name: String
        var model: String?
        let joinedAt: Double
        var sessions = 0
        /// When its last session ended (or when it joined, before its first): nil while one runs.
        var idleSince: Double?

        /// "Lan’s iPhone (iPhone16,1)", as the paired devices are named in lines and on the card.
        var displayName: String { model.map { "\(name) (\($0))" } ?? name }
    }

    static let grace: Double = 60

    /// The recognition key a right password's answer carries (the security review of 2026-11-08, H3). A device
    /// paired for good gets the Mac's own (`macKey`), which resolves the Mac's Bonjour tag `r` on any network,
    /// for good. A guest, let in for one session, gets 32 random bytes of its own (`draw`, drawn at each
    /// admission, kept nowhere), which resolve no tag: its device finds the Mac's rows by the Bonjour name it
    /// paired on. Nil when the draw gave no 32 bytes: the guest is then not let in.
    static func recognitionKey(guest: Bool, macKey: Data, draw: () -> Data?) -> Data? {
        guard guest else { return macKey }
        guard let bytes = draw(), bytes.count == 32, bytes != macKey else { return nil }
        return bytes
    }

    /// A right password's ok (kind 20): its recognition key and its `access`, both from the one fact of whether
    /// it is a guest's (the security review's follow-up), so a guest's answer never carries the Mac's own key
    /// and a paired device's never says guest. `guestAccess` is PairResult.guest. Nil when a guest's key could
    /// not be drawn: no answer, and the guest is not let in.
    static func okFields(guest: Bool, guestAccess: String, macKey: Data, draw: () -> Data?) -> (recognitionKey: Data, access: String?)? {
        guard let key = recognitionKey(guest: guest, macKey: macKey, draw: draw) else { return nil }
        return (key, guest ? guestAccess : nil)
    }
    /// `grace`, or SILL_TEST_GUEST_GRACE on a test host.
    let graceLength: Double
    private(set) var guests: [Data: Guest] = [:]

    init(grace: Double = Self.grace) { graceLength = grace }

    func isGuest(_ fingerprint: Data) -> Bool { guests[fingerprint] != nil }

    /// Fingerprint → display name, for the TrustSnapshot both doors read.
    var names: [Data: String] { guests.mapValues(\.displayName) }

    /// A guest let in now (again, if its key was one: it starts afresh).
    mutating func admit(fingerprint: Data, name: String, model: String?, now: Double) {
        guests[fingerprint] = Guest(fingerprint: fingerprint, name: name, model: model, joinedAt: now, idleSince: now)
    }

    /// A session of `fingerprint` started. Whether it is a guest's.
    @discardableResult
    mutating func sessionStarted(_ fingerprint: Data) -> Bool {
        guard var g = guests[fingerprint] else { return false }
        g.sessions += 1
        g.idleSince = nil
        guests[fingerprint] = g
        return true
    }

    /// A session of `fingerprint` ended. Whether it was a guest's.
    @discardableResult
    mutating func sessionEnded(_ fingerprint: Data, now: Double) -> Bool {
        guard var g = guests[fingerprint] else { return false }
        g.sessions = max(0, g.sessions - 1)
        if g.sessions == 0 { g.idleSince = now }
        guests[fingerprint] = g
        return true
    }

    /// The guests idle for `graceLength` seconds or more: gone now, and returned for their lines.
    mutating func expire(now: Double) -> [Guest] {
        let gone = guests.values.filter { g in g.idleSince.map { now - $0 >= graceLength } ?? false }
        for g in gone { guests[g.fingerprint] = nil }
        return gone.sorted { $0.joinedAt < $1.joinedAt }
    }

    /// The Mac's user disconnected this guest: gone at once.
    mutating func end(_ fingerprint: Data) -> Guest? {
        guests.removeValue(forKey: fingerprint)
    }

    /// The soonest a guest idles out, for PasswordAccess's timer; nil when none is idle.
    func nextExpiry() -> Double? {
        guests.values.compactMap { $0.idleSince.map { $0 + graceLength } }.min()
    }
}
