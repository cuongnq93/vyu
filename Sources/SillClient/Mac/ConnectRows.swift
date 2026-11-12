import Foundation

/// The connect window's rows (docs/superpowers/specs/2026-11-06-password-access-and-connect-window-design.md §6.2,
/// layout C): the Macs this one has saved ("My Macs": listed on this network, nearby or away, and those
/// listed nowhere, which keep their Forget), then the others it finds ("On This Network": pairs first,
/// connects without pairing, or needs its Sill updated), each with its symbol, second line and trailing
/// word. Pure: StreamClient's rows and saved Macs come in as values (ConnectView maps them), so it is
/// checked on its own (Tests/checks/connect-rows).
package enum ConnectRows {
    package enum Kind: Equatable, Sendable {
        /// A saved Mac that is listed: Connect.
        case saved
        /// Not saved, and connects without pairing: an open door (Require pairing off on it), a plain
        /// door, or the USB cable's own pairing.
        case connects
        /// Pairs first: the row opens on Password and Code. Not saved, or saved by a Mac that removed this
        /// device or has a new key (still in My Macs, with its Forget).
        case needsPairing
        /// Its Sill is too old for this one.
        case needsUpdate
        /// Saved, listed nowhere: shown dimmed, with Forget alone.
        case absent
    }

    /// A row's home word (DiscoveryPolicy.RowWord, without its method).
    package enum Word: Equatable, Sendable { case method, notPaired, openDoor, pairsOverCable, updateSill }

    /// One of StreamClient's rows (FoundMac), as a value.
    package struct Found: Equatable, Sendable {
        package var id: String
        package var name: String
        package var remote: Bool
        /// The saved Mac its TXT tag named, or a Remote row's (FoundMac.macID).
        package var macID: String?
        /// The saved Mac taken by its Bonjour name alone (FoundMac.savedByName): no Forget.
        package var savedByName: String?
        package var word: Word
        /// "Wired", "Wi‑Fi", "Direct" (FoundMac.method's word); nil when the interfaces do not say.
        package var route: String?
        /// Its TXT record says `w` (PasswordTXT): it takes a password.
        package var takesPassword: Bool
        /// Why no password may go to it (StreamClient.passwordPin, PasswordCopy.PasswordPin.codeOnly): a saved
        /// Mac that answered with a new key, another tag under a saved Mac's name, a saved record without a key;
        /// nil when one may. Its code pairs it.
        package var codeOnly: CodeOnly?

        package init(id: String, name: String, remote: Bool, macID: String?, savedByName: String?, word: Word, route: String?,
                     takesPassword: Bool, codeOnly: CodeOnly? = nil) {
            self.id = id; self.name = name; self.remote = remote; self.macID = macID; self.savedByName = savedByName
            self.word = word; self.route = route; self.takesPassword = takesPassword; self.codeOnly = codeOnly
        }
    }

    /// Why no password may go to a row: PasswordCopy.PasswordPin.CodeOnly, for this module's callers (Sill.app's
    /// previews) to name.
    package enum CodeOnly: Equatable, Sendable {
        case newKey, otherMac, noKey

        init(_ why: PasswordCopy.PasswordPin.CodeOnly) {
            switch why {
            case .newKey: self = .newKey
            case .otherMac: self = .otherMac
            case .noKey: self = .noKey
            }
        }

        var reason: PasswordCopy.PasswordPin.CodeOnly {
            switch self {
            case .newKey: return .newKey
            case .otherMac: return .otherMac
            case .noKey: return .noKey
            }
        }
    }

    /// One of StreamClient's saved Macs (SavedMac), as a value.
    package struct Saved: Equatable, Sendable {
        package var macID: String
        package var name: String
        /// Kind 18's `form`.
        package var form: String?
        package var lastConnected: Date?

        package init(macID: String, name: String, form: String?, lastConnected: Date?) {
            self.macID = macID; self.name = name; self.form = form; self.lastConnected = lastConnected
        }
    }

    package struct Row: Identifiable, Equatable, Sendable {
        package let id: String
        package let name: String
        package let kind: Kind
        package let subtitle: String
        /// "Not Paired" or "Update Sill"; nil for none.
        package let trailing: String?
        /// An SF Symbol's name.
        package let symbol: String
        /// The StreamClient row Connect and pairing use; nil for an absent Mac.
        package let foundID: String?
        /// The saved Mac its Forget removes; nil for none.
        package let forgetID: String?
        package let takesPassword: Bool
        /// The Password tab's one line in place of its field, for a row no password may go to (Found.codeOnly:
        /// "‹Mac› has a new key. Pair with the code it shows.", or "This isn’t the ‹Mac› this Mac paired with.
        /// …"); nil where the field shows.
        package let passwordNote: String?

        package init(id: String, name: String, kind: Kind, subtitle: String, trailing: String?, symbol: String,
                     foundID: String?, forgetID: String?, takesPassword: Bool, passwordNote: String? = nil) {
            self.id = id; self.name = name; self.kind = kind; self.subtitle = subtitle; self.trailing = trailing
            self.symbol = symbol; self.foundID = foundID; self.forgetID = forgetID; self.takesPassword = takesPassword
            self.passwordNote = passwordNote
        }

        /// A row that pairs first opens on Code, not Password, when its Mac takes no password (an older Sill) or
        /// no password may go to it (`passwordNote`).
        package var opensOnCode: Bool { !takesPassword || passwordNote != nil }
    }

    /// The two groups, each by name. `own`: the name this Mac's own host is listed under, whose network
    /// and Direct rows never show (a Remote row of a saved Mac by that name does).
    package static func rows(found: [Found], saved: [Saved], own: String?, now: Date) -> (mine: [Row], network: [Row]) {
        var mine: [Row] = [], network: [Row] = []
        var listed: Set<String> = []
        for f in found where f.remote || own == nil || f.name != own {
            let savedID = f.macID ?? f.savedByName
            if let savedID, let s = saved.first(where: { $0.macID == savedID }) {
                listed.insert(savedID)
                let subtitle = f.remote ? PasswordCopy.away : PasswordCopy.savedSubtitle(route: f.route, lastConnected: s.lastConnected, now: now)
                // A saved Mac that removed this device, or answered with a new key, reads "Not paired" (or the
                // cable's pairing) as DiscoveryPolicy.rowWord says: Connect would only ask for its code, which
                // nothing here could type (the final review). It pairs first, as an unsaved Mac does, its row
                // opened on Password and Code, and stays in My Macs with its Forget.
                // One that answered with a new key opens on Code, its Password tab a line saying why (the security
                // review of 2026-11-08: a look-alike replaying its tag gets it marked so, and a password typed there
                // would go to the look-alike's key).
                let pairsAgain = f.word == .notPaired || f.word == .pairsOverCable
                mine.append(Row(id: f.id, name: f.name, kind: pairsAgain ? .needsPairing : .saved, subtitle: subtitle,
                                trailing: pairsAgain ? PasswordCopy.notPaired : nil, symbol: symbol(form: s.form),
                                foundID: f.id, forgetID: f.macID == savedID ? savedID : nil, takesPassword: f.takesPassword,
                                passwordNote: pairsAgain ? note(f) : nil))
                continue
            }
            let generic = symbol(form: nil)
            switch f.word {
            case .notPaired:
                network.append(Row(id: f.id, name: f.name, kind: .needsPairing, subtitle: f.route ?? "", trailing: PasswordCopy.notPaired,
                                   symbol: generic, foundID: f.id, forgetID: nil, takesPassword: f.takesPassword, passwordNote: note(f)))
            case .updateSill:
                network.append(Row(id: f.id, name: f.name, kind: .needsUpdate, subtitle: f.route ?? "", trailing: PasswordCopy.updateSill,
                                   symbol: generic, foundID: f.id, forgetID: nil, takesPassword: false))
            case .openDoor:
                let subtitle = [f.route, PasswordCopy.openDoor].compactMap { $0 }.joined(separator: " · ")
                network.append(Row(id: f.id, name: f.name, kind: .connects, subtitle: subtitle, trailing: nil,
                                   symbol: generic, foundID: f.id, forgetID: nil, takesPassword: f.takesPassword))
            case .method, .pairsOverCable:
                network.append(Row(id: f.id, name: f.name, kind: .connects, subtitle: f.route ?? "", trailing: nil,
                                   symbol: generic, foundID: f.id, forgetID: nil, takesPassword: f.takesPassword))
            }
        }
        for s in saved where !listed.contains(s.macID) {
            mine.append(Row(id: "saved:\(s.macID)", name: s.name, kind: .absent, subtitle: PasswordCopy.notOnNetwork, trailing: nil,
                            symbol: symbol(form: s.form), foundID: nil, forgetID: s.macID, takesPassword: false))
        }
        let order: (Row, Row) -> Bool = { a, b in
            let c = a.name.localizedStandardCompare(b.name)
            return c == .orderedSame ? a.id < b.id : c == .orderedAscending
        }
        return (mine.sorted(by: order), network.sorted(by: order))
    }

    /// The Password tab's line for a row no password may go to; nil for the rest.
    private static func note(_ f: Found) -> String? {
        f.codeOnly.map { PasswordCopy.codeOnly($0.reason, mac: f.name, device: "Mac") }
    }

    /// The row's symbol for kind 18's `form` (MacForm, on the host).
    package static func symbol(form: String?) -> String {
        switch form {
        case "laptop": return "laptopcomputer"
        case "mini": return "macmini"
        case "studio": return "macstudio"
        case "pro": return "macpro.gen3"
        default: return "desktopcomputer"   // "imac", "desktop", none, or a form this build does not know
        }
    }
}
