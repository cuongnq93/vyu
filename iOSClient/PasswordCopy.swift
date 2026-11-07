import Foundation

/// Every word of password pairing on a device (docs/superpowers/specs/2026-11-06-password-access-and-connect-window-design.md
/// §7.1), and which words a refused password gets. Shared by Sill.app's connect window, and by the iPhone,
/// iPad and Android screens of the next two phases. Pure (Foundation only; English, as every word in the
/// app), so it is checked on its own (Tests/checks/password-copy).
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

    /// "1 minute", "15 minutes", "1 hour", "40 seconds": whole units, rounded up (the host's own words
    /// for its pause, PasswordAccess.duration, say the same).
    static func duration(_ seconds: Double) -> String {
        let s = max(1, Int(seconds.rounded(.up)))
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
