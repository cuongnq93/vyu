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

        package init(connect: @escaping (ConnectRows.Row) -> Void = { _ in }, forget: @escaping (String) -> Void = { _ in },
                     pairPassword: @escaping (ConnectRows.Row, String) -> Void = { _, _ in },
                     askCode: @escaping (ConnectRows.Row) -> Void = { _ in }, pairCode: @escaping (String) -> Void = { _ in },
                     cancelPairing: @escaping () -> Void = {}, stop: @escaping () -> Void = {}) {
            self.connect = connect; self.forget = forget; self.pairPassword = pairPassword; self.askCode = askCode
            self.pairCode = pairCode; self.cancelPairing = cancelPairing; self.stop = stop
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
                .onKeyPress(.return) { primary(); return .handled }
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
        .onChange(of: selection) { _, _ in
            // Another row: whatever was under way for the last one stops, and the new one starts on
            // Password when its Mac takes one, else on Code.
            actions.cancelPairing()
            password = ""; code = ""
            tab = selected?.takesPassword == false ? .code : .password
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
                if r.takesPassword {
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

    /// Return and a double-click: Connect a saved or open row; open a row that pairs first.
    private func primary() {
        guard let r = selected else { return }
        switch r.kind {
        case .saved, .connects: actions.connect(r)
        case .needsPairing, .needsUpdate, .absent: break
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
    }
}

/// The connect window (the viewer spec's §5, layout C since the password spec): ConnectListView on the
/// client. ConnectView maps StreamClient's rows, saved Macs, status and pairing into the list's model, and
/// its actions back; the toolbar's + opens Add a Mac.
struct ConnectView: View {
    @ObservedObject var client: StreamClient
    /// The name this Mac's host is listed under now (ClientHostFacts.serviceName).
    let ownName: @MainActor () -> String?

    @State private var adding = false

    var body: some View {
        ConnectListView(model: model, actions: actions)
            .frame(minWidth: 400, idealWidth: 460, minHeight: 380, idealHeight: 520)
            .toolbar {
                ToolbarItem(placement: .primaryAction) {
                    Button { client.cancelPairing(); adding = true } label: { Image(systemName: "plus") }
                        .help(PasswordCopy.addTitle)
                }
            }
            .sheet(isPresented: $adding) {
                AddMacSheet(model: model,
                            pairPassword: { text, address in client.pairPassword(text, address: address) },
                            pairCode: { code, address in client.pairTyped(code: code, address: address, overlay: false) },
                            cancel: { client.cancelPairing(); adding = false })
            }
            .onChange(of: client.connected) { _, up in if up { adding = false } }
    }

    private var model: ConnectListModel {
        let found = client.macs.map { m in
            ConnectRows.Found(id: m.id, name: m.name, remote: m.route == .remote, macID: m.macID, savedByName: m.savedByName,
                              word: Self.word(m.homeWord), route: m.method?.word, takesPassword: m.takesPassword)
        }
        let saved = client.savedMacs.map { s in
            ConnectRows.Saved(macID: s.macID, name: client.displayName(s.macID), form: s.form, lastConnected: s.lastConnectedAt)
        }
        let groups = ConnectRows.rows(found: found, saved: saved, own: ownName(), now: Date())
        var m = ConnectListModel(mine: groups.mine, network: groups.network, status: client.status, dialing: client.dialUnderWay)
        switch client.pairing {
        case .idle, .paired: break
        case .working: m.working = true
        case .failed(let problem): m.error = problem.text
        }
        if let ask = client.homeAsk {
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
            stop: { client.disconnect() })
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
