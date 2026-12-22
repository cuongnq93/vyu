import SwiftUI
import StreamProtocol

/// What the connect window shows, as values (ConnectView maps StreamClient into it; the previews make it
/// up), so ConnectListView draws every state without a client.
package struct ConnectListModel: Equatable {
    package var mine: [ConnectRows.Row] = []
    package var network: [ConnectRows.Row] = []
    /// StreamClient's status line.
    package var status = ""
    /// A dial or the automatic reconnect under way with no session: Stop ends it.
    package var dialing = false
    /// A pairing under way (a password checked, a code proved).
    package var working = false
    /// The last pairing's refusal, under the field it belongs to.
    package var error: String?
    /// The Code tab's line for the selected row's ask ("Asking … for a code…", "… is showing a code now.").
    package var askLine: String?
    /// The selected row's Mac shows its code: the code field shows.
    package var codeShown = false

    package init(mine: [ConnectRows.Row] = [], network: [ConnectRows.Row] = [], status: String = "", dialing: Bool = false,
                 working: Bool = false, error: String? = nil, askLine: String? = nil, codeShown: Bool = false) {
        self.mine = mine; self.network = network; self.status = status; self.dialing = dialing
        self.working = working; self.error = error; self.askLine = askLine; self.codeShown = codeShown
    }
}

/// The connect window's list (docs/superpowers/specs/2026-11-06-password-access-and-connect-window-design.md §6,
/// layout C, the approved mockup connect-c-native.html): "My Macs" and "On This Network", one row each, the
/// selected saved row with Connect, a selected row that pairs first opened in place on Password and Code.
/// Values in, actions out; every control the system's own.
package struct ConnectListView: View {
    package struct Actions {
        package var connect: (ConnectRows.Row) -> Void = { _ in }
        package var forget: (String) -> Void = { _ in }
        package var pairPassword: (ConnectRows.Row, String) -> Void = { _, _ in }
        /// The Code tab's Ask button: the ask a tap on the row sends today.
        package var askCode: (ConnectRows.Row) -> Void = { _ in }
        package var pairCode: (String) -> Void = { _ in }
        package var cancelPairing: () -> Void = {}
        package var stop: () -> Void = {}
        /// The selected row's id, as it changes: ConnectView judges by it whether an expanded row owns the
        /// ask the Mac answered, or its fallback code sheet takes it.
        package var selected: (String?) -> Void = { _ in }
        /// Add a Mac with this address typed (the pane's Connect box, §6.4's sheet with it filled in).
        package var addMac: (String) -> Void = { _ in }

        package init(connect: @escaping (ConnectRows.Row) -> Void = { _ in }, forget: @escaping (String) -> Void = { _ in },
                     pairPassword: @escaping (ConnectRows.Row, String) -> Void = { _, _ in },
                     askCode: @escaping (ConnectRows.Row) -> Void = { _ in }, pairCode: @escaping (String) -> Void = { _ in },
                     cancelPairing: @escaping () -> Void = {}, stop: @escaping () -> Void = {},
                     selected: @escaping (String?) -> Void = { _ in }, addMac: @escaping (String) -> Void = { _ in }) {
            self.connect = connect; self.forget = forget; self.pairPassword = pairPassword; self.askCode = askCode
            self.pairCode = pairCode; self.cancelPairing = cancelPairing; self.stop = stop; self.selected = selected
            self.addMac = addMac
        }
    }
    package enum Tab: Hashable { case password, code }

    let model: ConnectListModel
    let actions: Actions

    @State private var selection: String?
    @State private var tab: Tab = .password
    @State private var password = ""
    @State private var code = ""
    @FocusState private var passwordFocused: Bool

    package init(model: ConnectListModel, actions: Actions, selection: String? = nil, tab: Tab = .password, password: String = "") {
        self.model = model
        self.actions = actions
        _selection = State(initialValue: selection)
        _tab = State(initialValue: tab)
        _password = State(initialValue: password)
    }

    private var selected: ConnectRows.Row? {
        (model.mine + model.network).first { $0.id == selection }
    }

    package var body: some View {
        VStack(spacing: 0) {
            if model.mine.isEmpty && model.network.isEmpty {
                ContentUnavailableView(PasswordCopy.emptyTitle, systemImage: "desktopcomputer", description: Text(PasswordCopy.emptyText))
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                List(selection: $selection) {
                    if !model.mine.isEmpty {
                        Section(PasswordCopy.sectionMine) { ForEach(model.mine) { row($0) } }
                    }
                    if !model.network.isEmpty {
                        Section(PasswordCopy.sectionNetwork) { ForEach(model.network) { row($0) } }
                    }
                }
                .listStyle(.inset)
                // Ignored unless a row connected, so a Return meant for the expanded row's field or its
                // default button still reaches them.
                .onKeyPress(.return) { primary() ? .handled : .ignored }
                .onKeyPress(.escape) {
                    guard selected?.kind == .needsPairing else { return .ignored }
                    collapse(); return .handled
                }
            }
            Divider()
            HStack(spacing: 8) {
                Text(model.status)
                    .lineLimit(2)
                    .foregroundStyle(.secondary)
                Spacer()
                if model.dialing {
                    Button("Stop", action: actions.stop)
                } else if selected?.kind == .saved || selected?.kind == .connects {
                    Text("Double-click or press Return to connect").foregroundStyle(.tertiary)
                }
            }
            .font(.callout)
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
        }
        .onChange(of: selection) { _, new in
            // Another row: whatever was under way for the last one stops, and the new one starts on
            // Password when its Mac takes one and one may go to it, else on Code (Row.opensOnCode).
            actions.selected(new)
            actions.cancelPairing()
            password = ""; code = ""
            tab = selected?.opensOnCode == true ? .code : .password
        }
    }

    @ViewBuilder private func row(_ r: ConnectRows.Row) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 11) {
                Image(systemName: r.symbol)
                    .font(.system(size: 20))
                    .frame(width: 30)
                    .foregroundStyle(.primary)
                VStack(alignment: .leading, spacing: 1) {
                    Text(r.name)
                    if !r.subtitle.isEmpty {
                        Text(r.subtitle).font(.caption).foregroundStyle(.secondary)
                    }
                }
                Spacer(minLength: 8)
                trailing(r)
            }
            .padding(.vertical, 3)
            .contentShape(Rectangle())
            .opacity(r.kind == .absent ? 0.45 : 1)
            if r.id == selection && r.kind == .needsPairing {
                expansion(r).padding(.leading, 41).padding(.top, 6).padding(.bottom, 4)
            }
        }
        .tag(r.id)
        .onTapGesture(count: 2) { selection = r.id; primary() }
        .contextMenu {
            if let id = r.forgetID { Button("Forget \(r.name)") { actions.forget(id) } }
        }
        .accessibilityElement(children: .combine)
        .accessibilityLabel([r.name, r.subtitle, r.trailing].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: ", "))
    }

    @ViewBuilder private func trailing(_ r: ConnectRows.Row) -> some View {
        switch r.kind {
        case .saved, .connects:
            if r.id == selection {
                Button("Connect") { actions.connect(r) }
                    .buttonStyle(.borderedProminent)
                    .controlSize(.small)
            }
        case .needsPairing:
            Label(r.trailing ?? PasswordCopy.notPaired, systemImage: "lock.fill")
                .labelStyle(.titleAndIcon)
                .font(.callout)
                .foregroundStyle(.secondary)
        case .needsUpdate:
            Text(r.trailing ?? PasswordCopy.updateSill).font(.callout).foregroundStyle(.orange)
        case .absent:
            EmptyView()
        }
    }

    @ViewBuilder private func expansion(_ r: ConnectRows.Row) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Picker("", selection: $tab) {
                Text(PasswordCopy.tabPassword).tag(Tab.password)
                Text(PasswordCopy.tabCode(mac: r.name)).tag(Tab.code)
            }
            .pickerStyle(.segmented)
            .labelsHidden()
            switch tab {
            case .password:
                if let note = r.passwordNote {
                    // A Mac with a new key: no field, so no password goes to whatever key answers as it.
                    Text(note).font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
                } else if r.takesPassword {
                    SecureField(PasswordCopy.tabPassword, text: $password)
                        .textFieldStyle(.roundedBorder)
                        .focused($passwordFocused)
                        .onSubmit { if !password.isEmpty { actions.pairPassword(r, password) } }
                        .onAppear { passwordFocused = true }
                    if let error = model.error { Text(error).font(.caption).foregroundStyle(.red) }
                    Text(model.working ? PasswordCopy.checking : PasswordCopy.caption(mac: r.name))
                        .font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
                    buttons(disabled: password.isEmpty || model.working) { actions.pairPassword(r, password) }
                } else {
                    Text(PasswordCopy.olderMac(mac: r.name)).font(.caption).foregroundStyle(.secondary)
                }
            case .code:
                if model.codeShown {
                    TextField("12-digit code", text: $code)
                        .textFieldStyle(.roundedBorder)
                        .font(.body.monospacedDigit())
                        .onSubmit { actions.pairCode(code) }
                    if let error = model.error { Text(error).font(.caption).foregroundStyle(.red) }
                    if let line = model.askLine { Text(line).font(.caption).foregroundStyle(.secondary) }
                    buttons(disabled: code.isEmpty || model.working) { actions.pairCode(code) }
                } else {
                    if let line = model.askLine { Text(line).font(.caption).foregroundStyle(.secondary) }
                    HStack {
                        Spacer()
                        Button(PasswordCopy.askButton(mac: r.name)) { actions.askCode(r) }
                            .disabled(model.askLine != nil && !model.codeShown && model.working)
                    }
                }
            }
        }
    }

    private func buttons(disabled: Bool, pair: @escaping () -> Void) -> some View {
        HStack {
            Spacer()
            Button("Cancel") { collapse() }
            Button("Pair and Connect", action: pair)
                .buttonStyle(.borderedProminent)
                .keyboardShortcut(.defaultAction)
                .disabled(disabled)
        }
    }

    /// Return and a double-click: Connect a saved or open row; a row that pairs first is already open. True
    /// when a row connected.
    @discardableResult private func primary() -> Bool {
        guard let r = selected else { return false }
        switch r.kind {
        case .saved, .connects: actions.connect(r); return true
        case .needsPairing, .needsUpdate, .absent: return false
        }
    }

    private func collapse() {
        actions.cancelPairing()
        selection = nil
    }
}

/// Add a Mac (the toolbar's +, §6.4): an address, then a password or the code it shows; a sill://pair link
/// pasted as the address pairs by itself, as before.
struct AddMacSheet: View {
    let model: ConnectListModel
    let pairPassword: (String, String) -> Void
    let pairCode: (String, String) -> Void
    let cancel: () -> Void
    /// The address the pane's Connect box was typed with; empty from the toolbar's +.
    var typed = ""

    @State private var address = ""
    @State private var tab: ConnectListView.Tab = .password
    @State private var secret = ""

    private var isLink: Bool { address.trimmingCharacters(in: .whitespaces).lowercased().hasPrefix("sill://") }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(PasswordCopy.addTitle).font(.headline)
            Text(PasswordCopy.addText).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
            TextField("Address, or a sill://pair link", text: $address).textFieldStyle(.roundedBorder)
            if !isLink {
                Picker("", selection: $tab) {
                    Text(PasswordCopy.tabPassword).tag(ConnectListView.Tab.password)
                    Text("Code").tag(ConnectListView.Tab.code)
                }
                .pickerStyle(.segmented)
                .labelsHidden()
                if tab == .password {
                    SecureField(PasswordCopy.tabPassword, text: $secret).textFieldStyle(.roundedBorder)
                } else {
                    TextField("12-digit code", text: $secret).textFieldStyle(.roundedBorder).font(.body.monospacedDigit())
                }
            }
            if let error = model.error { Text(error).font(.caption).foregroundStyle(.red).fixedSize(horizontal: false, vertical: true) }
            if model.working { Text(PasswordCopy.checking).font(.caption).foregroundStyle(.secondary) }
            HStack {
                Spacer()
                Button("Cancel", role: .cancel, action: cancel).keyboardShortcut(.cancelAction)
                Button("Pair and Connect") {
                    if isLink || tab == .code { pairCode(secret, address) } else { pairPassword(secret, address) }
                }
                .buttonStyle(.borderedProminent)
                .keyboardShortcut(.defaultAction)
                .disabled(address.isEmpty || (!isLink && secret.isEmpty) || model.working)
            }
        }
        .padding(20)
        .frame(width: 420)
        .onAppear { if address.isEmpty { address = typed } }
    }
}

/// The connect window (the viewer spec's §5, layout C since the password spec): ConnectListView on the
/// client. ConnectView maps StreamClient's rows, saved Macs, status and pairing into the list's model, and
/// its actions back; the toolbar's + opens Add a Mac. An ask the Mac answered with its code that no expanded
/// row owns (one sent by Connect on a row that pairs by itself over the cable, or by `-SillConnect`) takes the
/// code in a sheet, as the window did before layout C (4796b20).
struct ConnectView: View {
    /// How the Macs are drawn: the connect window's list (a test run's window), or the main window's
    /// pane, an address box over a card for each Mac (ConnectPane.swift).
    enum Style { case list, pane }

    @ObservedObject var client: StreamClient
    /// The name this Mac's host is listed under now (ClientHostFacts.serviceName).
    let ownName: @MainActor () -> String?
    var style = Style.list
    /// The Mac being viewed, for the pane's card (MacViewer.State).
    var viewing: String?
    var showViewer: () -> Void = {}
    var disconnectViewer: () -> Void = {}
    /// The pane's Discovered tab: its two switches and the two things it asks of the scan. Its cards are
    /// filled in here (`list`), never by the caller.
    var discovery = ConnectPaneView.Discovery()
    /// The Macs this Mac's Tailscale network answered Sill's door with (TailnetScan.answered). The cards
    /// are made from these against the rows this view draws, so a Mac that Bonjour lists too has one card.
    var tailnetAnswered: [TailnetDiscovery.Peer] = []
    /// Which tab the pane opens on; Recent but in a loopback run of the Discovered tab (MacPane).
    var paneTab = ConnectPaneView.Tab.recent

    @State private var adding = false
    /// The address the pane's Connect box was typed with, handed to Add a Mac.
    @State private var typed = ""
    /// The list's selected row, as ConnectListView reports it.
    @State private var selectedRow: String?
    /// The Mac whose code the fallback sheet takes, from the ask's `shown`; nil while it is closed.
    @State private var homeShown: String?
    @State private var homeCode = ""

    var body: some View {
        list
            .sheet(isPresented: $adding) {
                AddMacSheet(model: model,
                            pairPassword: { text, address in client.pairPassword(text, address: address) },
                            pairCode: { code, address in client.pairTyped(code: code, address: address, overlay: false) },
                            cancel: { client.cancelPairing(); adding = false },
                            typed: typed)
            }
            .background {
                // A second sheet on a view of its own: two on one view can step on each other.
                Color.clear.sheet(isPresented: Binding(get: { homeShown != nil }, set: { if !$0 { homeShown = nil } })) { codeSheet }
            }
            // The Mac shows its code for an ask no expanded row owns: the sheet for it. The ask ending while
            // the sheet is up closes it unless a pairing is under way or done (its session follows).
            .onChange(of: client.homeAsk, initial: true) { _, ask in
                if let ask, ask.phase == .shown, !owns(ask) {
                    if homeShown != ask.name { homeShown = ask.name; homeCode = "" }
                } else if ask == nil, homeShown != nil {
                    switch client.pairing {
                    case .working, .paired: break
                    case .idle, .failed: homeShown = nil
                    }
                }
            }
            // Paired, but no session came within 10 s (StreamClient): the sheets close, and the Mac is a saved
            // row (the review's deferred #38: 4796b20 did so, layout C closed them only for a session).
            .onChange(of: client.pairing) { old, new in
                if case .paired = old, new == .idle { homeShown = nil; adding = false }
            }
            .onChange(of: client.connected) { _, up in
                if up { homeShown = nil; adding = false }
            }
    }

    @ViewBuilder private var list: some View {
        switch style {
        case .list:
            ConnectListView(model: model, actions: actions)
                .frame(minWidth: 400, idealWidth: 460, minHeight: 380, idealHeight: 520)
                .toolbar {
                    ToolbarItem(placement: .primaryAction) {
                        Button { client.cancelPairing(); adding = true } label: { Image(systemName: "plus") }
                            .help(PasswordCopy.addTitle)
                    }
                }
        case .pane:
            ConnectPaneView(model: model, actions: actions, viewing: viewing,
                            showViewer: showViewer, disconnectViewer: disconnectViewer, discovery: paneDiscovery,
                            tab: paneTab)
        }
    }

    /// The Discovered tab's own value, its cards made here against the rows drawn now.
    private var paneDiscovery: ConnectPaneView.Discovery {
        let g = groups
        var d = discovery
        d.found.cards = TailnetDiscovery.cards(answered: tailnetAnswered, rows: g.mine + g.network)
        return d
    }

    private var groups: (mine: [ConnectRows.Row], network: [ConnectRows.Row]) {
        let found = client.macs.map { m in
            ConnectRows.Found(id: m.id, name: m.name, remote: m.route == .remote, macID: m.macID, savedByName: m.savedByName,
                              word: Self.word(m.homeWord), route: m.method?.word, takesPassword: m.takesPassword,
                              codeOnly: client.passwordPin(for: m).codeOnlyReason.map(ConnectRows.CodeOnly.init))
        }
        let saved = client.savedMacs.map { s in
            ConnectRows.Saved(macID: s.macID, name: client.displayName(s.macID), form: s.form, lastConnected: s.lastConnectedAt)
        }
        return ConnectRows.rows(found: found, saved: saved, own: ownName(), now: Date())
    }

    /// The ask is the selected row's, opened on Password and Code (its Code tab sent it): the row takes its
    /// code, not the sheet.
    private func owns(_ ask: HomeAsk, in g: (mine: [ConnectRows.Row], network: [ConnectRows.Row])? = nil) -> Bool {
        let g = g ?? groups
        guard let id = selectedRow, let row = (g.mine + g.network).first(where: { $0.id == id }),
              row.kind == .needsPairing, let found = row.foundID else { return false }
        return ask.target.row == found
    }

    private var model: ConnectListModel {
        let g = groups
        var m = ConnectListModel(mine: g.mine, network: g.network, status: client.status, dialing: client.dialUnderWay)
        switch client.pairing {
        case .idle, .paired: break
        case .working: m.working = true
        case .failed(let problem): m.error = problem.text
        }
        if let ask = client.homeAsk, owns(ask, in: g) {
            m.codeShown = ask.phase == .shown
            m.askLine = ask.phase == .shown ? "\(ask.name) is showing a code now." : "Asking \(ask.name) for a code\u{2026}"
        }
        return m
    }

    private var actions: ConnectListView.Actions {
        ConnectListView.Actions(
            connect: { row in if let mac = found(row) { client.connect(to: mac) } },
            forget: { id in client.forget(id) },
            pairPassword: { row, text in if let mac = found(row) { client.pairPassword(text, row: mac) } },
            askCode: { row in if let mac = found(row) { client.connect(to: mac) } },
            pairCode: { code in client.pairHome(code: code) },
            cancelPairing: { client.cancelPairing() },
            stop: { client.disconnect() },
            selected: { selectedRow = $0 },
            addMac: { address in client.cancelPairing(); typed = address; adding = true })
    }

    private var working: Bool {
        if case .working = client.pairing { return true }
        return false
    }

    /// The fallback code sheet: the code the Mac shows, for an ask no expanded row owns.
    private var codeSheet: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(DiscoveryPolicy.HomeCopy.cardTitle(mac: homeShown ?? "")).font(.headline)
            Text(DiscoveryPolicy.HomeCopy.typeCode(mac: homeShown ?? "")).foregroundStyle(.secondary)
            TextField("12-digit code", text: $homeCode)
                .textFieldStyle(.roundedBorder)
                .font(.body.monospacedDigit())
                .onSubmit { if !homeCode.isEmpty { client.pairHome(code: homeCode) } }
            switch client.pairing {
            case .idle:
                EmptyView()
            case .working(let words):
                HStack { ProgressView().controlSize(.small); Text(words) }.font(.caption)
            case .failed(let problem):
                Text(problem.text).font(.caption).foregroundStyle(.red).fixedSize(horizontal: false, vertical: true)
            case .paired(let words):
                Text(words).font(.caption)
            }
            HStack {
                Spacer()
                Button("Cancel", role: .cancel) { client.cancelPairing(); homeShown = nil }
                    .keyboardShortcut(.cancelAction)
                Button("Pair and Connect") { client.pairHome(code: homeCode) }
                    .buttonStyle(.borderedProminent)
                    .keyboardShortcut(.defaultAction)
                    .disabled(homeCode.isEmpty || working)
            }
        }
        .padding(20)
        .frame(width: 380)
    }

    private func found(_ row: ConnectRows.Row) -> FoundMac? {
        client.macs.first { $0.id == row.foundID }
    }

    static func word(_ w: DiscoveryPolicy.RowWord) -> ConnectRows.Word {
        switch w {
        case .method: return .method
        case .notPaired: return .notPaired
        case .openDoor: return .openDoor
        case .pairsOverCable: return .pairsOverCable
        case .updateSill: return .updateSill
        }
    }
}
