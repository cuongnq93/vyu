import Foundation

/// Wrong passwords, spaced out and paused (spec §5.4), so nobody guesses either password over the network;
/// one for each door (PasswordGates).
/// One streak for each password. After a wrong one the next try is taken 1, 2, 4, then 8 s later, from
/// any source; a try sooner is `busy` and counts for nothing. The unattended password's fifth wrong one in a
/// streak pauses password pairing for 60 s, the next pause 300 s, then 900 s, then 3,600 s each; while
/// paused every try, the right password too, is `paused` and counts for nothing. The one-time password's
/// fifth makes PasswordAccess draw a new one instead. A right password ends its streak; 24 hours without a
/// wrong password of either kind bring the pauses back to the first. Pure: `now` is passed in (monotonic
/// seconds), and everything lives in memory.
struct PasswordGate: Sendable {
    enum Kind: Hashable, Sendable { case password, oneTime }

    enum Verdict: Equatable, Sendable {
        /// Judge the proof now.
        case judge
        /// Too soon after a wrong one; nothing counted.
        case busy(retryAfter: Double)
        /// The unattended password is paused; nothing counted.
        case paused(retryAfter: Double)
    }

    enum AfterWrong: Equatable, Sendable {
        /// The wrong ones still taken before the streak ends (4, 3, 2, 1).
        case triesLeft(Int)
        /// The unattended password's streak ended: paused this long.
        case pausedFor(Double)
        /// The one-time password's streak ended: draw a new one.
        case renewOneTime
    }

    static let maxWrong = 5
    static let spacing: [Double] = [1, 2, 4, 8]
    static let pauses: [Double] = [60, 300, 900, 3600]
    static let forgetAfter: Double = 24 * 3600

    /// `pauses` replaced by SILL_TEST_PASSWORD_PAUSE on a test host.
    let pauseLengths: [Double]

    private struct Streak: Sendable { var wrong = 0; var nextAt = 0.0 }
    private var streaks: [Kind: Streak] = [:]
    private(set) var pausedUntil = 0.0
    /// The pauses so far since the last 24 hours without a wrong password: the next one's index.
    private(set) var pauseLevel = 0
    private var lastWrongAt: Double?

    init(pauseLengths: [Double] = Self.pauses) {
        self.pauseLengths = pauseLengths.isEmpty ? Self.pauses : pauseLengths
    }

    /// Whether a try of `kind` is judged now.
    mutating func admit(_ kind: Kind, now: Double) -> Verdict {
        forgetIfQuiet(now: now)
        if kind == .password, now < pausedUntil { return .paused(retryAfter: pausedUntil - now) }
        let s = streaks[kind] ?? Streak()
        if now < s.nextAt { return .busy(retryAfter: s.nextAt - now) }
        return .judge
    }

    /// A judged try of `kind` was wrong.
    mutating func wrong(_ kind: Kind, now: Double) -> AfterWrong {
        forgetIfQuiet(now: now)
        lastWrongAt = now
        var s = streaks[kind] ?? Streak()
        s.wrong += 1
        if s.wrong >= Self.maxWrong {
            streaks[kind] = Streak()
            switch kind {
            case .password:
                let length = pauseLengths[min(pauseLevel, pauseLengths.count - 1)]
                pauseLevel += 1
                pausedUntil = now + length
                return .pausedFor(length)
            case .oneTime:
                return .renewOneTime
            }
        }
        s.nextAt = now + Self.spacing[min(s.wrong - 1, Self.spacing.count - 1)]
        streaks[kind] = s
        return .triesLeft(Self.maxWrong - s.wrong)
    }

    /// A judged try of `kind` was right, or (the one-time password) it was drawn again: its streak ends.
    mutating func reset(_ kind: Kind) {
        streaks[kind] = Streak()
    }

    /// The seconds left of a pause, or nil when none runs.
    func pauseLeft(now: Double) -> Double? {
        now < pausedUntil ? pausedUntil - now : nil
    }

    private mutating func forgetIfQuiet(now: Double) {
        guard let last = lastWrongAt, now - last >= Self.forgetAfter else { return }
        pauseLevel = 0
        streaks = [:]
        lastWrongAt = nil
    }
}

/// One PasswordGate for each door (the security review of 2026-11-08, H2): wrong passwords at the remote
/// door space and pause only the remote door, so someone on the internet cannot lock the person out at
/// home, and the other way round. Each door has its own spacing, streaks, pauses and 24 hours. The one-time
/// password is still one password for both doors: five wrong tries at either door draw a new one, counted
/// per door, and a new one starts both doors' one-time streaks afresh (`reset(.oneTime)`), as does a new
/// unattended password for its streaks. A right password ends its streak at its own door alone: the person
/// at home never hands someone guessing remotely a fresh streak. Pure, as PasswordGate.
struct PasswordGates: Sendable {
    enum Door: Hashable, Sendable, CaseIterable {
        case home, remote
        /// "at the home door", "at the remote door": the log's words.
        var words: String { self == .home ? "at the home door" : "at the remote door" }
    }

    private(set) var gates: [Door: PasswordGate]

    init(pauseLengths: [Double] = PasswordGate.pauses) {
        gates = [.home: PasswordGate(pauseLengths: pauseLengths), .remote: PasswordGate(pauseLengths: pauseLengths)]
    }

    mutating func admit(_ kind: PasswordGate.Kind, at door: Door, now: Double) -> PasswordGate.Verdict {
        gates[door, default: PasswordGate()].admit(kind, now: now)
    }

    mutating func wrong(_ kind: PasswordGate.Kind, at door: Door, now: Double) -> PasswordGate.AfterWrong {
        gates[door, default: PasswordGate()].wrong(kind, now: now)
    }

    /// A right password at `door`: its streak ends there.
    mutating func right(_ kind: PasswordGate.Kind, at door: Door) {
        gates[door, default: PasswordGate()].reset(kind)
    }

    /// A new secret (a one-time password drawn again, an unattended password set): its streaks end at both doors.
    mutating func reset(_ kind: PasswordGate.Kind) {
        for door in Door.allCases { gates[door, default: PasswordGate()].reset(kind) }
    }

    func pauseLeft(at door: Door, now: Double) -> Double? {
        gates[door]?.pauseLeft(now: now)
    }

    /// The doors paused now.
    func pausedDoors(now: Double) -> Set<Door> {
        Set(Door.allCases.filter { pauseLeft(at: $0, now: now) != nil })
    }

    /// The log's line for a pause: "Password: 5 wrong passwords at the remote door; password pairing paused
    /// there for 1 minute." `duration` is the pause in words.
    static func pausedLine(_ door: Door, duration: String) -> String {
        "Password: \(PasswordGate.maxWrong) wrong passwords \(door.words); password pairing paused there for \(duration)."
    }

    /// The pause the status names (its time, its count and its source together): the one still running that
    /// ends soonest, the home door's on a tie; nil when none runs. Each door's fields stay its own, so a status
    /// never shows one door's end with another's source.
    static func shownPause<P>(_ pauses: [Door: P], until: (P) -> Double, now: Double) -> (door: Door, pause: P)? {
        var shown: (door: Door, pause: P)?
        for door in Door.allCases {
            guard let p = pauses[door], until(p) > now else { continue }
            if let s = shown, until(s.pause) <= until(p) { continue }
            shown = (door, p)
        }
        return shown
    }

    /// The menu's line while a pause runs: the door it names when only one is paused.
    static func menuTitle(paused: Set<Door>) -> String? {
        switch paused {
        case []: return nil
        case [.home]: return "Password Pairing Paused on This Network"
        case [.remote]: return "Password Pairing Paused for Remote Access"
        default: return "Password Pairing Paused"
        }
    }
}
