import SwiftUI
import StreamProtocol

/// The main window's right pane: connect to another Mac. An address box over a card for each Mac,
/// in two tabs (Recent, the Macs this one saved, and Discovered, the ones it finds), the same
/// `ConnectListModel` and actions the connect window's list takes (ConnectWindow.swift), so
/// discovery, pairing and the password flow are one rule drawn two ways. Values in, actions out:
/// the previews draw every state without a client.
package struct ConnectPaneView: View {
    package enum Tab: Hashable, CaseIterable { case recent, discovered }

    let model: ConnectListModel
    let actions: ConnectListView.Actions
    /// The Mac being viewed (MacViewer.State), matched to its card by name; nil while none is.
    var viewing: String?
    var showViewer: () -> Void = {}
    var disconnectViewer: () -> Void = {}

    @State private var tab: Tab = .recent
    @State private var address = ""
    /// The Mac whose card opened the pairing sheet (its row id), nil while it is closed.
    @State private var pairing: String?
    @FocusState private var addressFocused: Bool

    package init(model: ConnectListModel, actions: ConnectListView.Actions, viewing: String? = nil,
                 showViewer: @escaping () -> Void = {}, disconnectViewer: @escaping () -> Void = {},
                 tab: Tab = .recent, address: String = "", pairing: String? = nil) {
        self.model = model; self.actions = actions; self.viewing = viewing
        self.showViewer = showViewer; self.disconnectViewer = disconnectViewer
        _tab = State(initialValue: tab)
        _address = State(initialValue: address)
        _pairing = State(initialValue: pairing)
    }

    private var rows: [ConnectRows.Row] { tab == .recent ? model.mine : model.network }
    private var pairingRow: ConnectRows.Row? { (model.mine + model.network).first { $0.id == pairing } }

    package var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            addressBox
            Divider()
            picker
            cards
            Divider()
            foot
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(Color(nsColor: .textBackgroundColor))
        .sheet(isPresented: Binding(get: { pairing != nil }, set: { if !$0 { pairing = nil } })) {
            if let row = pairingRow {
                PairSheet(row: row, model: model, actions: actions) { actions.cancelPairing(); pairing = nil }
            }
        }
        // The Mac paired (its card is a saved one now, and a session may already be opening the viewer),
        // or its row went: the sheet has nothing left to ask.
        .onChange(of: pairingRow?.kind) { _, kind in
            if kind != .needsPairing { pairing = nil }
        }
    }

    // MARK: Connect to another Mac

    private var addressBox: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Connect to another Mac").font(.title2).bold()
            HStack(spacing: 10) {
                TextField("Address, name, or a sill://pair link", text: $address)
                    .textFieldStyle(.plain)
                    .font(.title3)
                    .focused($addressFocused)
                    .onSubmit(add)
                    .padding(.horizontal, 12)
                    .frame(height: 38)
                    .background(RoundedRectangle(cornerRadius: 9).fill(Color(nsColor: .unemphasizedSelectedContentBackgroundColor)))
                    .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(Color.secondary.opacity(0.25)))
                Button("Connect", action: add)
                    .buttonStyle(.borderedProminent)
                    .controlSize(.large)
                    .disabled(address.trimmingCharacters(in: .whitespaces).isEmpty)
            }
            Text("Type where the other Mac is, or pick one below. A Mac you have not paired with asks for its password or the code it shows.")
                .font(.caption)
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(.horizontal, 20)
        .padding(.top, 30)
        .padding(.bottom, 18)
    }

    private func add() {
        let text = address.trimmingCharacters(in: .whitespaces)
        guard !text.isEmpty else { return }
        actions.addMac(text)
        address = ""
    }

    // MARK: The Macs

    private var picker: some View {
        HStack {
            Picker("", selection: $tab) {
                Text("Recent").tag(Tab.recent)
                Text("Discovered").tag(Tab.discovered)
            }
            .pickerStyle(.segmented)
            .labelsHidden()
            .frame(width: 220)
            Spacer()
            Text(tab == .recent ? count(model.mine.count, "Mac") : count(model.network.count, "Mac"))
                .font(.caption)
                .foregroundStyle(.secondary)
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 12)
    }

    private func count(_ n: Int, _ thing: String) -> String { "\(n) \(thing)\(n == 1 ? "" : "s")" }

    @ViewBuilder private var cards: some View {
        if rows.isEmpty {
            emptyState
        } else {
            ScrollView {
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 168, maximum: 240), spacing: 14)], spacing: 14) {
                    ForEach(rows) { MacCard(row: $0, viewing: isViewed($0), actions: actions,
                                            open: { open($0) }, showViewer: showViewer, disconnectViewer: disconnectViewer) }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 20)
            }
        }
    }

    private func isViewed(_ row: ConnectRows.Row) -> Bool { viewing != nil && row.name == viewing }

    /// A card clicked: a saved or open Mac connects, one that pairs first opens the sheet, one whose
    /// Sill is too old or that is listed nowhere does nothing.
    private func open(_ row: ConnectRows.Row) {
        actions.selected(row.id)
        switch row.kind {
        case .saved, .connects: actions.connect(row)
        case .needsPairing: actions.cancelPairing(); pairing = row.id
        case .needsUpdate, .absent: break
        }
    }

    private var emptyState: some View {
        VStack(spacing: 8) {
            Image(systemName: tab == .recent ? "desktopcomputer" : "antenna.radiowaves.left.and.right")
                .font(.system(size: 34))
                .foregroundStyle(.tertiary)
            Text(tab == .recent ? "No Macs yet" : "Looking for Macs")
                .font(.headline)
            Text(tab == .recent
                 ? "A Mac you connect to shows here. Pick one under Discovered, or type its address above."
                 : "Macs running Sill on this network show here. One away from home is reached by its address.")
                .font(.callout)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
                .frame(maxWidth: 320)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .padding(20)
    }

    // MARK: The foot

    private var foot: some View {
        HStack(spacing: 8) {
            if model.working { ProgressView().controlSize(.small) }
            Text(model.error ?? model.status)
                .font(.callout)
                .foregroundStyle(model.error != nil ? AnyShapeStyle(.red) : AnyShapeStyle(.secondary))
                .lineLimit(2)
            Spacer(minLength: 8)
            if model.dialing { Button("Stop", action: actions.stop).controlSize(.small) }
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 10)
    }
}

/// One Mac, as a card: its kind of Mac, its name, where it is, and what it needs. A click is its
/// primary action (connect, or pair first); the ⋯ menu holds Connect and Forget. The Mac being
/// viewed shows Show and Disconnect instead.
private struct MacCard: View {
    let row: ConnectRows.Row
    let viewing: Bool
    let actions: ConnectListView.Actions
    let open: (ConnectRows.Row) -> Void
    let showViewer: () -> Void
    let disconnectViewer: () -> Void

    @State private var hovering = false

    private var dim: Bool { row.kind == .absent }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .top) {
                Image(systemName: row.symbol)
                    .font(.system(size: 30, weight: .light))
                    .foregroundStyle(viewing ? AnyShapeStyle(Color.accentColor) : AnyShapeStyle(.primary))
                Spacer(minLength: 0)
                menu.opacity(hovering ? 1 : 0)
            }
            Spacer(minLength: 6)
            Text(row.name)
                .font(.headline)
                .lineLimit(1)
                .truncationMode(.middle)
            Text(row.subtitle.isEmpty ? " " : row.subtitle)
                .font(.caption)
                .foregroundStyle(.secondary)
                .lineLimit(1)
            Spacer(minLength: 6)
            footer.frame(height: 22, alignment: .leading)
        }
        .padding(12)
        .frame(height: 142, alignment: .topLeading)
        .frame(maxWidth: .infinity)
        .background(RoundedRectangle(cornerRadius: 12).fill(Color(nsColor: .controlBackgroundColor)))
        .overlay(RoundedRectangle(cornerRadius: 12)
            .strokeBorder(viewing ? Color.accentColor : Color.secondary.opacity(hovering ? 0.45 : 0.2),
                          lineWidth: viewing ? 2 : 1))
        .opacity(dim ? 0.55 : 1)
        .contentShape(RoundedRectangle(cornerRadius: 12))
        .onTapGesture { open(row) }
        .onHover { hovering = $0 }
        .help(row.kind == .needsPairing ? "Pair with \(row.name)" : "Connect to \(row.name)")
        .accessibilityElement(children: .combine)
        .accessibilityLabel([row.name, row.subtitle, row.trailing].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: ", "))
        .accessibilityAddTraits(.isButton)
    }

    @ViewBuilder private var footer: some View {
        if viewing {
            HStack(spacing: 6) {
                Button("Show", action: showViewer)
                Button("Disconnect", action: disconnectViewer)
            }
            .controlSize(.small)
        } else {
            switch row.kind {
            case .needsPairing:
                chip(row.trailing ?? PasswordCopy.notPaired, symbol: "lock.fill", tint: .secondary)
            case .needsUpdate:
                chip(row.trailing ?? PasswordCopy.updateSill, symbol: "exclamationmark.triangle.fill", tint: .orange)
            case .saved, .connects:
                Button("Connect") { open(row) }
                    .buttonStyle(.borderedProminent)
                    .controlSize(.small)
                    .opacity(hovering ? 1 : 0)
            case .absent:
                chip("Not on this network", symbol: "wifi.slash", tint: .secondary)
            }
        }
    }

    private func chip(_ text: String, symbol: String, tint: Color) -> some View {
        Label(text, systemImage: symbol)
            .font(.caption)
            .foregroundStyle(tint)
            .lineLimit(1)
            .padding(.horizontal, 7)
            .padding(.vertical, 3)
            .background(Capsule().fill(tint.opacity(0.12)))
    }

    @ViewBuilder private var menu: some View {
        if row.forgetID != nil || row.kind == .saved || row.kind == .connects {
            Menu {
                if row.kind == .saved || row.kind == .connects { Button("Connect") { open(row) } }
                if let id = row.forgetID { Button("Forget \(row.name)") { actions.forget(id) } }
            } label: {
                Image(systemName: "ellipsis")
            }
            .menuStyle(.borderlessButton)
            .menuIndicator(.hidden)
            .frame(width: 20)
            .accessibilityLabel("More for \(row.name)")
        }
    }
}

/// Pairing with a Mac picked in the pane: the connect window's two tabs (Password, and the code the
/// Mac shows) in a sheet, on the same model and actions.
private struct PairSheet: View {
    let row: ConnectRows.Row
    let model: ConnectListModel
    let actions: ConnectListView.Actions
    let close: () -> Void

    @State private var tab: ConnectListView.Tab = .password
    @State private var password = ""
    @State private var code = ""
    @FocusState private var passwordFocused: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 10) {
                Image(systemName: row.symbol).font(.system(size: 26, weight: .light))
                VStack(alignment: .leading, spacing: 1) {
                    Text(row.name).font(.headline)
                    if !row.subtitle.isEmpty { Text(row.subtitle).font(.caption).foregroundStyle(.secondary) }
                }
            }
            Picker("", selection: $tab) {
                Text(PasswordCopy.tabPassword).tag(ConnectListView.Tab.password)
                Text(PasswordCopy.tabCode(mac: row.name)).tag(ConnectListView.Tab.code)
            }
            .pickerStyle(.segmented)
            .labelsHidden()
            switch tab {
            case .password:
                if let note = row.passwordNote {
                    Text(note).font(.callout).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
                } else if row.takesPassword {
                    SecureField(PasswordCopy.tabPassword, text: $password)
                        .textFieldStyle(.roundedBorder)
                        .focused($passwordFocused)
                        .onSubmit { if !password.isEmpty { actions.pairPassword(row, password) } }
                        .onAppear { passwordFocused = true }
                    if let error = model.error { Text(error).font(.caption).foregroundStyle(.red) }
                    Text(model.working ? PasswordCopy.checking : PasswordCopy.caption(mac: row.name))
                        .font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
                    buttons(disabled: password.isEmpty || model.working) { actions.pairPassword(row, password) }
                } else {
                    Text(PasswordCopy.olderMac(mac: row.name)).font(.caption).foregroundStyle(.secondary)
                    buttons(disabled: true) {}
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
                        Button("Cancel", role: .cancel, action: close).keyboardShortcut(.cancelAction)
                        Spacer()
                        Button(PasswordCopy.askButton(mac: row.name)) { actions.askCode(row) }
                            .buttonStyle(.borderedProminent)
                            .disabled(model.askLine != nil && !model.codeShown && model.working)
                    }
                }
            }
        }
        .padding(20)
        .frame(width: 420)
        .onChange(of: tab) { _, _ in actions.cancelPairing(); password = ""; code = "" }
        .onAppear { if row.opensOnCode { tab = .code } }
    }

    private func buttons(disabled: Bool, pair: @escaping () -> Void) -> some View {
        HStack {
            Button("Cancel", role: .cancel, action: close).keyboardShortcut(.cancelAction)
            Spacer()
            Button("Pair and Connect", action: pair)
                .buttonStyle(.borderedProminent)
                .keyboardShortcut(.defaultAction)
                .disabled(disabled)
        }
    }
}
