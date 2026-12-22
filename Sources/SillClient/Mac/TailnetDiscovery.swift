import Foundation

/// The two sources the main window's Discovered tab looks on, and where each switch is kept. Both are
/// on unless the person turns one off; neither is ever sent to a Mac.
package enum DiscoverySources {
    /// Bonjour on this Mac's own networks (StreamClient's two browsers). Off: nothing browses, so the
    /// Discovered tab is empty and Recent lists every saved Mac as not on this network.
    package static let localNetworkKey = "Sill.discoverLocalNetwork"
    /// The same Tailscale network: the tailnet's Macs that answer Sill's door (TailnetScan).
    package static let tailnetKey = "Sill.discoverTailnet"

    package static func register(_ defaults: UserDefaults) {
        defaults.register(defaults: [localNetworkKey: true, tailnetKey: true])
    }
}

/// Finding the Macs on this Mac's own Tailscale network, as rules: what `tailscale status --json` says,
/// which of its peers are worth asking, where to ask them, which of the ones that answered belong on the
/// Discovered tab beside the Bonjour ones, and the tab's one line. Pure (Foundation alone): the CLI, the
/// probe and the clock are TailnetScan's, so this is checked on its own (Tests/checks/tailnet-discovery).
///
/// Why a probe at all: the tailnet lists every machine the person owns, most of them not Macs and most of
/// the Macs without Sill. A peer runs Sill when its remote door answers Sill's own TLS application
/// protocol (RemoteTLS.serverALPNs), which TailnetScan reads in its verify block and then refuses, so
/// nothing is paired, nothing is sent and no certificate of this Mac's leaves.
package enum TailnetDiscovery {
    /// The remote door every Mac listens on unless its owner moved it (HostConfig.defaultRemotePort; this
    /// target never imports SillHostCore, and HostConfigDefaults is the shared client's own copy).
    package static let doorPort: UInt16 = 7455

    /// What `tailscale status --json` says, as this build reads it.
    package struct Status: Equatable, Sendable {
        /// "Running", "Stopped", "NeedsLogin", "NoState", or whatever a later Tailscale says.
        package var backend: String
        package var selfID: String?
        package var peers: [Peer]

        package init(backend: String, selfID: String? = nil, peers: [Peer] = []) {
            self.backend = backend; self.selfID = selfID; self.peers = peers
        }
    }

    package struct Peer: Equatable, Sendable {
        /// The node's ID.
        package var id: String
        /// Its HostName.
        package var name: String
        /// Its DNSName, the trailing dot dropped.
        package var dnsName: String
        /// "macOS", "iOS", "linux", "windows", "android".
        package var os: String
        package var online: Bool
        /// Its TailscaleIPs, in the order Tailscale gives them.
        package var addresses: [String]

        package init(id: String, name: String, dnsName: String = "", os: String = "macOS", online: Bool = true,
                     addresses: [String] = []) {
            self.id = id; self.name = name; self.dnsName = dnsName; self.os = os; self.online = online
            self.addresses = addresses
        }
    }

    /// Why the tailnet lists nothing.
    package enum Unready: Error, Equatable, Sendable {
        /// No Tailscale CLI where this build looks (`cliPaths`).
        case noTailscale
        /// The backend is not running.
        case stopped
        case needsLogin
        /// The CLI answered something this build cannot read; the text is the short why.
        case unreadable(String)
    }

    package enum State: Equatable, Sendable {
        /// The switch is off.
        case off
        case unready(Unready)
        case looking
        /// Macs that answered Sill's door, of the peers probed.
        case listed(macs: Int, of: Int)
    }

    /// One tailnet Mac in the Discovered grid.
    package struct Card: Identifiable, Equatable, Sendable {
        package var id: String
        package var name: String
        /// What Add a Mac is handed (AddressParser takes a bare IPv6 address, so no brackets).
        package var address: String
        package var subtitle: String

        package init(id: String, name: String, address: String, subtitle: String) {
            self.id = id; self.name = name; self.address = address; self.subtitle = subtitle
        }
    }

    /// What the Discovered tab draws of the tailnet: its state and its cards, as one value, so the
    /// previews and the check make every state without a scan.
    package struct Pane: Equatable, Sendable {
        package var state: State
        package var cards: [Card]

        package init(state: State = .off, cards: [Card] = []) {
            self.state = state; self.cards = cards
        }
    }

    /// Where the CLI may be, in the order this build tries them.
    package static let cliPaths = ["/Applications/Tailscale.app/Contents/MacOS/Tailscale",
                                   "/usr/local/bin/tailscale",
                                   "/opt/homebrew/bin/tailscale"]

    /// The peers to ask at once at most, and the whole scan's and one peer's bounds (TailnetScan).
    package static let probesAtOnce = 4
    package static let probeTimeout: TimeInterval = 3
    package static let scanTimeout: TimeInterval = 15
    /// A scan older than this, when the Discovered tab appears, is made again; Refresh never waits.
    package static let rescanAfter: TimeInterval = 30

    // MARK: Reading the CLI

    /// Reads the CLI's JSON. Never throws: a shape this build does not know is `.unreadable`.
    package static func status(json: Data) -> Result<Status, Unready> {
        guard let any = try? JSONSerialization.jsonObject(with: json), let top = any as? [String: Any] else {
            return .failure(.unreadable("it is not JSON this build can read"))
        }
        guard let backend = top["BackendState"] as? String else {
            return .failure(.unreadable("it has no BackendState"))
        }
        let me = (top["Self"] as? [String: Any]).flatMap { peer($0) }
        var peers: [Peer] = []
        if let listed = top["Peer"] as? [String: Any] {
            // Keyed by each node's public key, which nothing here reads: the node's own ID names it.
            for key in listed.keys.sorted() {
                if let p = (listed[key] as? [String: Any]).flatMap({ peer($0) }) { peers.append(p) }
            }
        }
        return .success(Status(backend: backend, selfID: me?.id, peers: peers))
    }

    /// Whether `s` says the tailnet lists nothing; nil while it is running.
    package static func unready(_ s: Status) -> Unready? {
        switch s.backend {
        case "Running": return nil
        case "Stopped": return .stopped
        case "NeedsLogin", "NoState": return .needsLogin
        default: return .unreadable("Tailscale says \(s.backend)")
        }
    }

    private static func peer(_ d: [String: Any]) -> Peer? {
        guard let id = d["ID"] as? String, !id.isEmpty else { return nil }
        let dns = (d["DNSName"] as? String ?? "")
        return Peer(id: id, name: d["HostName"] as? String ?? "",
                    dnsName: dns.hasSuffix(".") ? String(dns.dropLast()) : dns,
                    os: d["OS"] as? String ?? "", online: d["Online"] as? Bool ?? false,
                    addresses: (d["TailscaleIPs"] as? [Any])?.compactMap { $0 as? String } ?? [])
    }

    // MARK: Who to ask, and where

    /// The peers worth probing: online, a Mac, not this Mac (`selfID`), with an address; `limit` at most,
    /// by name so a scan asks the same peers in the same order each time.
    package static func toProbe(_ status: Status, limit: Int = 32) -> [Peer] {
        let worth = status.peers.filter { p in
            p.online && p.os.lowercased() == "macos" && p.id != status.selfID && address(p) != nil
        }
        let order: (Peer, Peer) -> Bool = { a, b in
            let c = a.name.localizedStandardCompare(b.name)
            return c == .orderedSame ? a.id < b.id : c == .orderedAscending
        }
        return Array(worth.sorted(by: order).prefix(max(0, limit)))
    }

    /// Where to dial a peer: its first IPv4 TailscaleIP, else its first IPv6, else its DNS name; nil for
    /// none. The same text is dialled and handed to Add a Mac, so nothing has to be unwrapped twice.
    package static func address(_ peer: Peer) -> String? {
        if let v4 = peer.addresses.first(where: { !$0.contains(":") && $0.contains(".") }) { return v4 }
        if let v6 = peer.addresses.first(where: { $0.contains(":") }) { return v6 }
        return peer.dnsName.isEmpty ? nil : peer.dnsName
    }

    // MARK: The cards

    /// The Discovered tab's tailnet cards: the peers that answered Sill's door, minus any the pane already
    /// shows. A peer is already shown when its name folds to the name of a row in `rows` whose kind is not
    /// `.absent` (a saved Mac listed nowhere keeps its tailnet card: that is the away-from-home case).
    /// Sorted by name, ties by id.
    package static func cards(answered: [Peer], rows: [ConnectRows.Row]) -> [Card] {
        let shown = Set(rows.filter { $0.kind != .absent }.map { fold($0.name) })
        var out: [Card] = []
        for p in answered {
            guard let address = address(p) else { continue }
            let name = p.name.isEmpty ? (p.dnsName.isEmpty ? address : label(p.dnsName)) : p.name
            // Its HostName, and its MagicDNS label, which Tailscale may have sanitized differently.
            guard !shown.contains(fold(name)), p.dnsName.isEmpty || !shown.contains(fold(label(p.dnsName))) else { continue }
            out.append(Card(id: "tailnet:\(p.id)", name: name, address: address, subtitle: subtitle(p)))
        }
        return out.sorted { a, b in
            let c = a.name.localizedStandardCompare(b.name)
            return c == .orderedSame ? a.id < b.id : c == .orderedAscending
        }
    }

    /// A card's second line: "Tailscale · ‹where it is dialled›", the address short enough for the card.
    private static func subtitle(_ p: Peer) -> String {
        guard let address = address(p) else { return tailscale }
        return "\(tailscale) · \(address)"
    }

    package static let tailscale = "Tailscale"

    /// Two names are one Mac's when they fold alike: lower case, and only letters and digits kept, so
    /// "Noah’s MacBook Pro" on Bonjour and "noahs-macbook-pro" on the tailnet are one Mac.
    package static func fold(_ name: String) -> String {
        name.lowercased().unicodeScalars.filter { CharacterSet.alphanumerics.contains($0) }
            .reduce(into: "") { $0.unicodeScalars.append($1) }
    }

    /// A MagicDNS name's first label ("mac-mini.tail1234.ts.net" → "mac-mini").
    private static func label(_ dnsName: String) -> String {
        String(dnsName.split(separator: ".").first ?? "")
    }

    // MARK: The words

    /// The Discovered tab's one line for a state.
    package static func line(_ state: State) -> String {
        switch state {
        case .off:
            return "Looking on your Tailscale network is off."
        case .unready(.noTailscale):
            return "Tailscale isn’t installed on this Mac."
        case .unready(.stopped):
            return "Tailscale isn’t running."
        case .unready(.needsLogin):
            return "Sign in to Tailscale to see the Macs on it."
        case .unready(.unreadable(let why)):
            return "Couldn’t read Tailscale’s status: \(why)."
        case .looking:
            return "Looking for Macs on your Tailscale network\u{2026}"
        case .listed(_, let of) where of == 0:
            return "No other Mac on your Tailscale network."
        case .listed(let macs, let of) where macs == 0:
            return "None of the \(count(of, "Mac")) on your Tailscale network answered Sill."
        case .listed(let macs, let of):
            return "\(macs) of \(count(of, "Mac")) on your Tailscale network \(macs == 1 ? "runs" : "run") Sill."
        }
    }

    private static func count(_ n: Int, _ thing: String) -> String { "\(n) \(thing)\(n == 1 ? "" : "s")" }

    /// What the Discovered tab says with no card on it, which follows the two switches: the tab looks
    /// nowhere at all when both are off, and never promises a source that is off.
    package static func emptyDiscovered(localNetwork: Bool, tailnet: Bool) -> (title: String, text: String) {
        switch (localNetwork, tailnet) {
        case (false, false):
            return ("Looking nowhere", "Turn on your local network or your Tailscale network above to look for Macs.")
        case (false, true):
            return ("Looking for Macs", "Macs running Sill on your Tailscale network show here.")
        case (true, false):
            return ("Looking for Macs", "Macs running Sill on this network show here. One away from home is reached by its address.")
        case (true, true):
            return ("Looking for Macs", "Macs running Sill on this network or your Tailscale network show here.")
        }
    }
}
