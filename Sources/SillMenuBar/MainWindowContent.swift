import Foundation

/// What Sill's main window lists (the window itself is MainWindow.swift): the Devices group, one line for
/// what streams, one for each device connected to this Mac, and one for each guest a one-time password let
/// in, with its Disconnect; and the words both groups use. Pure, Foundation only, so the order, the merge
/// and every word are checked on their own (Tests/checks/main-window); the window maps the host's
/// presentation (StatusText) and its password status into it.
enum MainWindowContent {
    /// A guest a one-time password let in (PasswordStatus.Guest, as values).
    struct Guest: Equatable {
        /// base64url of its key's fingerprint: what Disconnect names (RemoteAccess.disconnectGuest).
        var id: String
        var name: String
        var joinedAt: Date
        /// Its session runs now; false while it is in the 60 seconds Sill keeps it for (GuestPass).
        var inSession: Bool

        init(id: String, name: String, joinedAt: Date, inSession: Bool) {
            self.id = id; self.name = name; self.joinedAt = joinedAt; self.inSession = inSession
        }
    }

    /// One line of the Devices group: what streams, a connected device, or a guest.
    struct Row: Equatable, Identifiable {
        var id: String
        /// An SF Symbol's name.
        var symbol: String
        var title: String
        var detail: String?
        /// The guest this row's Disconnect ends (Guest.id); nil for the rest.
        var guestID: String?

        init(id: String, symbol: String, title: String, detail: String? = nil, guestID: String? = nil) {
            self.id = id; self.symbol = symbol; self.title = title; self.detail = detail; self.guestID = guestID
        }
    }

    struct Group: Equatable {
        var rows: [Row]
        /// One line in place of the rows when there are none; nil when there are.
        var empty: String?
    }

    /// The sidebar's card for this Mac: its name, how devices reach it, and what a Copy button beside
    /// the name puts on the clipboard.
    struct ThisMac: Equatable {
        var name: String
        var network: String
        /// "Remote Access: On · Tailscale"; nil while it is off or this host has none.
        var remote: String?
        var copy: String?
    }

    /// The sidebar's foot: a green dot and what the host is doing, or an orange one and the first
    /// thing that needs the user.
    struct Status: Equatable {
        var ok: Bool
        var text: String
    }

    // The words. Title case in buttons and headings, sentence case in explanations.
    static let windowTitle = "Sill"
    static let devicesHeading = "Devices"
    static let macsHeading = "Macs"
    static let emptyDevices = "No iPhone or iPad is connected."
    static let noMacs = "Sill.app streams this Mac only; it can’t connect to another Mac in this run."
    static let pairButton = "Pair iPhone or iPad…"
    static let settingsButton = "Settings"
    static let showButton = "Show"
    static let disconnectButton = "Disconnect"
    static let guestSymbol = "person.crop.circle"

    static let thisMacHeading = "This Mac"
    static let oneTimeHeading = "One-time password"
    static let oneTimeOff = "Off. A guest needs no account: turn it on and read them the password."
    static let setPasswordButton = "Set a Password…"
    static let allowOneTime = "Allow a one-time password"
    static let noName = "This Mac"
    static let notOnNetwork = "Not on this network yet"
    static let testPattern = "Test pattern mode: not advertised"

    static func viewing(_ mac: String) -> String { "Viewing \(mac)" }
    static func disconnectGuest(_ name: String) -> String { "Disconnect \(name)" }

    /// The sidebar's card for this Mac. `name`: the Mac's own name (the one it pairs under);
    /// `advertisedName`: what Bonjour lists it as now, nil while it lists nothing; `remoteAccess`:
    /// the Remote Access note ("Off", "On · Tailscale"…), nil on a host without it.
    static func thisMac(name: String?, advertisedName: String?, remoteAccess: String?, synthetic: Bool = false) -> ThisMac {
        let shown = [name, advertisedName].compactMap { $0 }.first { !$0.isEmpty } ?? noName
        let network = synthetic ? testPattern
            : advertisedName.map { "“\($0)” on this network" } ?? notOnNetwork
        let remote = (remoteAccess.map { $0 != "Off" } ?? false) ? "Remote Access: \(remoteAccess!)" : nil
        return ThisMac(name: shown, network: network, remote: remote,
                       copy: advertisedName.flatMap { $0.isEmpty ? nil : $0 })
    }

    /// The sidebar's foot: the first thing that needs the user, else what the host is doing.
    static func status(headline: String, attention: [String]) -> Status {
        if let first = attention.first { return Status(ok: false, text: first) }
        return Status(ok: true, text: headline)
    }

    /// The Devices group: what streams first, then each connected device, then each guest no device row
    /// took. A guest whose name is a connected device's is that device's row, which gains its Disconnect
    /// and the word "Guest" before the live numbers (the host names a guest's connection by the same
    /// paired name, so one device is one row); a guest with no row of its own says how long it has been
    /// connected instead, since it has no numbers.
    static func devices(source: Row?, devices: [Row], guests: [Guest], now: Date) -> Group {
        var rows: [Row] = []
        if let source { rows.append(source) }
        var left = guests
        for device in devices {
            var row = device
            if let i = left.firstIndex(where: { matches(device: device.title, guest: $0.name) }) {
                let guest = left.remove(at: i)
                row.guestID = guest.id
                // The host marks a guest's connection "‹name› (guest)" (RemoteAccess): the row says
                // Guest in its detail, so the mark would say it twice.
                row.title = guest.name
                row.detail = ["Guest", device.detail].compactMap { $0 }.joined(separator: " · ")
            }
            rows.append(row)
        }
        for guest in left {
            rows.append(Row(id: "guest:\(guest.id)", symbol: guestSymbol, title: guest.name,
                            detail: guestDetail(guest, now: now), guestID: guest.id))
        }
        return Group(rows: rows, empty: devices.isEmpty && guests.isEmpty ? emptyDevices : nil)
    }

    /// What the host adds to a guest's connection name (RemoteAccess: the trust snapshot names a guest's
    /// key "‹name› (guest)"), so a guest is found by the row it is connected on.
    static let guestMark = " (guest)"

    /// Whether this connection is that guest's: its name, as the host gives it with or without its mark.
    static func matches(device: String, guest: String) -> Bool {
        device == guest || device == guest + guestMark
    }

    /// A guest with no connection of its own: "Guest · connected 7 min" (never under a minute: a guest
    /// that just joined reads 1 min, as the status menu's line did), or the 60 seconds it is kept for.
    private static func guestDetail(_ guest: Guest, now: Date) -> String {
        guard guest.inSession else { return "Guest · not connected" }
        return "Guest · connected \(max(1, Int(now.timeIntervalSince(guest.joinedAt) / 60))) min"
    }

    /// The group as text, for the previews and the TEST ONLY report: one line a row.
    static func dump(_ group: Group) -> String {
        guard !group.rows.isEmpty else { return (group.empty ?? "") + "\n" }
        return group.rows.map { row in
            "· \(row.title)\(row.detail.map { " — \($0)" } ?? "")\(row.guestID != nil ? "  [Disconnect]" : "")\n"
        }.joined()
    }
}
