import Foundation

/// Every word of password pairing on a device (docs/superpowers/specs/2026-11-06-password-access-and-connect-window-design.md
/// §7.1), which words a refused password gets, and which key a typed password's proof may go to
/// (`passwordPin`). Shared by Sill.app's connect window, and by the iPhone, iPad and Android screens of the
/// next two phases. Pure (Foundation only; English, as every word in the app), so it is checked on its own
/// (Tests/checks/password-copy).
enum PasswordCopy {
    static let sectionMine = "My Macs"
    static let sectionNetwork = "On This Network"
    static let tabPassword = "Password"
    static func tabCode(mac: String) -> String { "Code on \(mac)" }
    static func caption(mac: String) -> String {
        "The password set in Sill on \(mac), or the one-time password its menu shows."
    }
    static func olderMac(mac: String) -> String { "Update Sill on \(mac) to use a password." }
    static let checking = "Checking the password\u{2026}"
    static func askButton(mac: String) -> String { "Ask \(mac) for a Code" }
    static let away = "Away from home"
    static let notOnNetwork = "Not on this network"
    static let openDoor = "Open to any device"
    static let notPaired = "Not Paired"
    static let updateSill = "Update Sill"
    static let emptyTitle = "No Macs Yet"
    static let emptyText = "Open Sill on the other Mac, on this network, or add one by its address."
    static let addTitle = "Add a Mac"
    static let addText = "Type the other Mac’s address, and its password or the code it shows."
    static let guestSession = "Guest session"
    static func guestEnded(mac: String) -> String { "Your guest session on \(mac) ended." }
    /// A row whose Mac answered with a new key (`PasswordPin.codeOnly(.newKey)`): its Password tab's one line,
    /// and a password's refusal there.
    static func newKey(mac: String) -> String { "\(mac) has a new key. Pair with the code it shows." }
    /// A row under a saved Mac's name whose tag names no Mac this device paired with
    /// (`PasswordPin.codeOnly(.otherMac)`): another Mac that shares the name, or that Mac set up again; nothing
    /// says which, so the words claim neither.
    static func otherMac(mac: String, device: String) -> String {
        "This isn’t the \(mac) this \(device) paired with. Pair with the code it shows."
    }
    /// A saved Mac whose record keeps no key (`PasswordPin.codeOnly(.noKey)`).
    static func noKey(mac: String, device: String) -> String { "This \(device) keeps no key for \(mac). Pair with the code it shows." }
    /// The Password tab's line (and a password's refusal) for a row no password may go to.
    static func codeOnly(_ why: PasswordPin.CodeOnly, mac: String, device: String) -> String {
        switch why {
        case .newKey: return newKey(mac: mac)
        case .otherMac: return otherMac(mac: mac, device: device)
        case .noKey: return noKey(mac: mac, device: device)
        }
    }

    /// Where a password typed for a row may go (the security review of 2026-11-08). The spec's §11 accepts a
    /// password's proof sent to whatever key answers only at a first pairing, an unsaved Mac's row: the proofs
    /// bind both keys, and a guess offline is the price of pairing with nobody at the Mac. Never for a Mac this
    /// device knows, whose look-alike (replaying its tag, or under its name) would get a proof to guess from.
    enum PasswordPin: Equatable {
        /// An unsaved Mac's row: any key.
        case anyKey
        /// A Mac this device knows: this key alone.
        case key(Data)
        /// No key to pin: no password. The code, which the Mac shows and which proves it, pairs it.
        case codeOnly(CodeOnly)

        /// Why no password may go to a row: its words (PasswordCopy.codeOnly).
        enum CodeOnly: Equatable {
            /// A saved Mac that answered with a new key since (SavedMac.newKey).
            case newKey
            /// A tag that names no saved Mac, under a saved Mac's Bonjour name.
            case otherMac
            /// A saved record without a key.
            case noKey
        }

        /// The reason, for a row no password may go to; nil for the rest.
        var codeOnlyReason: CodeOnly? { if case .codeOnly(let why) = self { return why }; return nil }
    }

    /// - `saved`: the saved Mac the row names, by its tag or its Bonjour name (FoundMac.savedID), with its key
    ///   and whether it answered with a new key since (SavedMac.newKey). Its key, a Mac that removed this device
    ///   included, as the ask pins one (DiscoveryPolicy.homeDial); none for a new key, nor for a record without
    ///   a key.
    /// - `guestKey`: the guest's Mac (`guestMac`, in memory) when the row's tag names it: its key.
    /// - `otherTagUnderSavedName`: the row carries a tag that names no saved Mac under a saved Mac's Bonjour
    ///   name (DiscoveryPolicy.otherTagUnderSavedName): that Mac set up again with a new key, or a look-alike
    ///   that made up a tag; no key to pin, as for a new key.
    static func passwordPin(saved: (key: Data?, newKey: Bool)?, guestKey: Data?, otherTagUnderSavedName: Bool) -> PasswordPin {
        if let saved {
            if saved.newKey { return .codeOnly(.newKey) }
            guard let key = saved.key else { return .codeOnly(.noKey) }
            return .key(key)
        }
        if let guestKey { return .key(guestKey) }
        return otherTagUnderSavedName ? .codeOnly(.otherMac) : .anyKey
    }

    /// A saved Mac's second line: "Wi‑Fi · Connected 2 hours ago", or the route alone before its first
    /// session. In English whatever the Mac's language, as every word here.
    static func savedSubtitle(route: String?, lastConnected: Date?, now: Date) -> String {
        var parts: [String] = []
        if let route { parts.append(route) }
        if let lastConnected {
            let f = RelativeDateTimeFormatter()
            f.locale = Locale(identifier: "en_US")
            f.unitsStyle = .full
            f.dateTimeStyle = .named
            let when = now.timeIntervalSince(lastConnected) < 60 ? "just now" : f.localizedString(for: lastConnected, relativeTo: now)
            parts.append("Connected \(when)")
        }
        return parts.joined(separator: " · ")
    }

    /// The longest time a refusal names: a day.
    static let maxDuration = 86_400.0

    /// "1 minute", "15 minutes", "1 hour", "40 seconds": whole units, rounded up (the host's own words
    /// for its pause, PasswordAccess.duration, say the same). `seconds` is kind 20's `retryAfter`, a number
    /// whatever answered chose: held to 1 s…24 h before it becomes an Int (the security review of 2026-11-08:
    /// 1e300, or -1e300, trapped, and in Sill.app took this Mac's own host down with the client).
    static func duration(_ seconds: Double) -> String {
        let s = Int(min(max(seconds.isNaN ? 1 : seconds, 1), maxDuration).rounded(.up))
        if s < 60 { return "\(s) second\(s == 1 ? "" : "s")" }
        if s < 3600 { let m = (s + 59) / 60; return "\(m) minute\(m == 1 ? "" : "s")" }
        let h = (s + 3599) / 3600
        return "\(h) hour\(h == 1 ? "" : "s")"
    }

    /// The words for a refused password (kind 20 not ok, to a `password` or `oneTime` request): nil when
    /// `reason` is none of a password's, and the caller's own words then apply. A `closed` is an older
    /// Mac's answer to the second generation (or a method this one does not take).
    static func refusal(reason: String?, triesLeft: Int?, retryAfter: Double?, oneTime: Bool, mac: String) -> String? {
        switch reason {
        case "password":
            if oneTime, triesLeft == 0 { return "Wrong one-time password. \(mac) shows a new one now." }
            guard let left = triesLeft, left > 0 else { return "Wrong password." }
            return "Wrong password. \(left) tr\(left == 1 ? "y" : "ies") left."
        case "paused":
            return "Too many wrong passwords. Try again in \(duration(retryAfter ?? 60))."
        case "off":
            return oneTime ? "\(mac)’s one-time password is off." : "\(mac) has no password set."
        case "closed":
            return olderMac(mac: mac)
        case "busy":
            return "\(mac) is checking another password. Try again in a moment."
        default:
            return nil
        }
    }
}
