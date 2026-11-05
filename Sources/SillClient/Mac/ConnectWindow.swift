import SwiftUI
import StreamProtocol

/// The connect window (docs/superpowers/specs/2026-11-04-mac-viewer-in-sill-app-design.md §5), the iOS app's
/// ConnectScreen on the same StreamClient with one layout:
/// - the Macs on the network and the saved ones, each ending in how it is reached (FoundMac.word: Wired,
///   Wi-Fi, Direct, Not paired, Update Sill, Remote), never this Mac's own row (`ownName`);
/// - the status line;
/// - pairing: a Mac that asks for it shows its code, typed here (the home card), and Add a Mac… takes an
///   address and a code, or a sill://pair link pasted into the address (StreamClient.pairTyped reads it);
/// - Forget on a saved Mac's row.
struct ConnectView: View {
    @ObservedObject var client: StreamClient
    /// The name this Mac's host is listed under now (ClientHostFacts.serviceName).
    let ownName: @MainActor () -> String?

    @State private var adding = false
    @State private var address = ""
    @State private var code = ""
    /// The Mac whose code is being typed (the home card), from the ask's `shown`.
    @State private var homeShown: String?
    @State private var homeCode = ""

    private var rows: [FoundMac] {
        let own = ownName()
        return client.macs.filter { $0.route == .remote || own == nil || $0.name != own }
    }

    private var working: Bool {
        if case .working = client.pairing { return true }
        return false
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            if rows.isEmpty {
                Text("No Mac running Sill found yet.")
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                List(rows) { mac in row(mac) }
                    .listStyle(.inset)
            }
            Text(client.status)
                .font(.callout)
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
            HStack {
                Button("Add a Mac…") {
                    client.cancelPairing()
                    address = ""; code = ""
                    adding = true
                }
                Spacer()
                // A dial or the automatic reconnect under way with no session: the person can end it here, as
                // Disconnect ends a session (StreamClient.disconnect clears both).
                if client.dialUnderWay {
                    Button("Stop") { client.disconnect() }
                }
            }
        }
        .padding(16)
        .frame(minWidth: 360, idealWidth: 420, minHeight: 320, idealHeight: 460)
        .sheet(isPresented: $adding) { addSheet }
        .background {
            // A second sheet on a view of its own: two on one view can step on each other.
            Color.clear.sheet(isPresented: Binding(get: { homeShown != nil }, set: { if !$0 { homeShown = nil } })) { homeSheet }
        }
        // As the iOS app's ConnectScreen: the Mac shows its code, the home card for that row; the ask ending
        // while the card is up closes it unless a pairing is under way or done (its session follows).
        .onChange(of: client.homeAsk) { _, ask in
            if let ask, ask.phase == .shown {
                if homeShown != ask.name { homeShown = ask.name; homeCode = "" }
            } else if ask == nil, homeShown != nil {
                switch client.pairing {
                case .working, .paired: break
                case .idle, .failed: homeShown = nil
                }
            }
        }
        // Paired but no session came (10 s): the sheets close, and the Mac is a saved row.
        .onChange(of: client.pairing) { old, new in
            if case .paired = old, new == .idle { homeShown = nil; adding = false }
        }
        .onChange(of: client.connected) { _, up in
            if up { homeShown = nil; adding = false }
        }
    }

    private func row(_ mac: FoundMac) -> some View {
        Button { client.connect(to: mac) } label: {
            HStack {
                Text(mac.name)
                Spacer()
                if asking(mac) { ProgressView().controlSize(.small) }
                if let word = mac.word { Text(word).foregroundStyle(.secondary) }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .contextMenu {
            // By its tag or its record only: a row taken for a saved Mac by its name alone may be a
            // stranger's (FoundMac.savedByName), and gets no menu, as on iOS.
            if let id = mac.macID, client.savedMac(id) != nil {
                Button("Forget \(client.displayName(id))") { client.forget(id) }
            }
        }
        .accessibilityLabel(mac.word.map { "\(mac.name), \($0)" } ?? mac.name)
    }

    /// This row's ask is out, waiting for the Mac's answer.
    private func asking(_ mac: FoundMac) -> Bool {
        client.homeAsk.map { $0.phase == .asking && $0.target.row == mac.id } ?? false
    }

    @ViewBuilder private var pairingLine: some View {
        switch client.pairing {
        case .idle:
            EmptyView()
        case .working(let words):
            HStack { ProgressView().controlSize(.small); Text(words) }
        case .failed(let problem):
            Text(problem.text).foregroundStyle(.red).fixedSize(horizontal: false, vertical: true)
        case .paired(let words):
            Text(words)
        }
    }

    private var homeSheet: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(DiscoveryPolicy.HomeCopy.cardTitle(mac: homeShown ?? "")).font(.headline)
            Text("Type the 12-digit code \(homeShown ?? "the Mac") shows.")
                .foregroundStyle(.secondary)
            TextField("Code", text: $homeCode)
                .textFieldStyle(.roundedBorder)
                .font(.body.monospacedDigit())
                .onSubmit { client.pairHome(code: homeCode) }
            pairingLine
            HStack {
                Spacer()
                Button("Cancel", role: .cancel) { client.cancelPairing(); homeShown = nil }
                    .keyboardShortcut(.cancelAction)
                Button("Pair") { client.pairHome(code: homeCode) }
                    .keyboardShortcut(.defaultAction)
                    .disabled(working)
            }
        }
        .padding(20)
        .frame(width: 360)
    }

    private var addSheet: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Add a Mac").font(.headline)
            Text("On the other Mac, choose Pair iPhone or iPad… in Sill’s menu. Type its address and the code it shows, or paste its sill://pair link as the address.")
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
            TextField("Address, or a sill://pair link", text: $address)
                .textFieldStyle(.roundedBorder)
            TextField("Code", text: $code)
                .textFieldStyle(.roundedBorder)
                .font(.body.monospacedDigit())
            pairingLine
            HStack {
                Spacer()
                Button("Cancel", role: .cancel) { client.cancelPairing(); adding = false }
                    .keyboardShortcut(.cancelAction)
                Button("Pair") { client.pairTyped(code: code, address: address, overlay: false) }
                    .keyboardShortcut(.defaultAction)
                    .disabled(working || address.isEmpty)
            }
        }
        .padding(20)
        .frame(width: 400)
    }
}
