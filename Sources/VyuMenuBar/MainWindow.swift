import AppKit
import SwiftUI
import VyuClient
import VyuHostCore
import StreamProtocol

/// Vyu's main window: the app's front door, opened at launch, by the Dock icon, by opening Vyu again
/// from the Finder or Spotlight, and by the status menu's Open Vyu. Two panes, as the owner decided on
/// 2026-12-22 (RustDesk's shape, in the system's own controls): a **sidebar** for this Mac — its name and
/// how devices reach it, the password a guest types, the devices connected now with their Disconnect, Pair
/// iPhone or iPad…, and at the foot what Vyu is doing or what needs the user, with a gear for Settings —
/// and a **pane** for connecting to another Mac, which is the client's own list of Macs (MacViewer.macList:
/// ConnectPaneView on ConnectView's model and actions), with Show and Disconnect while one is being viewed.
/// The status menu keeps only what needs the user and the way here; every setting lives in Settings.
///
/// Values in, actions out (as DevicesPane), so the previews draw every state without a host
/// (-VyuRenderPreviews). The rows and their words are MainWindowContent's, checked on their own.
struct MainWindowView: View {
    struct Actions {
        var pair: () -> Void = {}
        var settings: (SettingsTab?) -> Void = { _ in }
        var allowScreenRecording: () -> Void = {}
        var allowAccessibility: () -> Void = {}
        /// "‹device› Wants to Pair": its name and whether a window shows its code already.
        var pairingRequest: (String, Bool) -> Void = { _, _ in }
        var disconnectGuest: (String) -> Void = { _ in }
        /// The Mac's name for the clipboard (this Mac only, Vyu's own: OwnCopy).
        var copy: (String) -> Void = { _ in }
        var setOneTime: (Bool) -> Void = { _ in }
        var renewOneTime: () -> Void = {}
        /// The release page of the version the update check found, in the browser.
        var openUpdate: (URL) -> Void = { _ in }
    }

    let presentation: StatusPresentation
    let thisMac: MainWindowContent.ThisMac
    let devices: MainWindowContent.Group
    var password = PasswordStatus()
    /// A newer Vyu the update check found (UpdateChecker.offer); nil while there is none, which is
    /// almost always, and then the sidebar has no line for it.
    var update: UpdatePolicy.Offer?
    /// The Macs this Mac can connect to (MacViewer.macList); nil where the viewer is not offered, and the
    /// pane is then a line saying so.
    var macs: AnyView?
    var actions = Actions()

    var body: some View {
        HStack(spacing: 0) {
            sidebar
            Divider()
            macsPane
        }
        .frame(minWidth: 900, idealWidth: 1_000, minHeight: 600, idealHeight: 660)
    }

    // MARK: The sidebar

    private var sidebar: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 8) {
                IconMark(side: 24)
                Text(MainWindowContent.windowTitle).font(.title3).bold()
            }
            .padding(.horizontal, 18)
            // Clear of the traffic lights: the window has no title bar of its own
            // (fullSizeContentView), so the sidebar's material runs up behind them.
            .padding(.top, 30)
            .padding(.bottom, 14)
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    thisMacCard
                    devicesGroup
                }
                .padding(.horizontal, 18)
                .padding(.bottom, 18)
            }
            Divider()
            if let update { updateLine(update) }
            foot
        }
        .frame(width: 300)
        .background(.regularMaterial)
    }

    private var thisMacCard: some View {
        VStack(alignment: .leading, spacing: 0) {
            heading(MainWindowContent.thisMacHeading)
            card {
                HStack(alignment: .firstTextBaseline, spacing: 6) {
                    Text(thisMac.name)
                        .font(.title3).bold()
                        .lineLimit(1)
                        .truncationMode(.middle)
                    Spacer(minLength: 0)
                    if let copy = thisMac.copy {
                        iconButton("doc.on.doc", help: "Copy this Mac’s name") { actions.copy(copy) }
                    }
                }
                Text(thisMac.network)
                    .font(.caption).foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                if let remote = thisMac.remote {
                    Text(remote).font(.caption).foregroundStyle(.secondary)
                }
                Divider().padding(.vertical, 4)
                oneTimePassword
            }
        }
    }

    @ViewBuilder private var oneTimePassword: some View {
        Text(MainWindowContent.oneTimeHeading)
            .font(.caption).foregroundStyle(.secondary)
        if password.oneTimeOn, let code = password.oneTime {
            HStack(spacing: 6) {
                Text(PasswordPairing.display(code))
                    .font(.system(.title2, design: .monospaced).weight(.semibold))
                    .textSelection(.enabled)
                Spacer(minLength: 0)
                iconButton("doc.on.doc", help: "Copy the one-time password") { actions.copy(code) }
                iconButton("arrow.clockwise", help: "New one-time password", action: actions.renewOneTime)
            }
            Text("One guest, one session. It changes when it is used.")
                .font(.caption2).foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
        } else {
            Toggle(MainWindowContent.allowOneTime, isOn: Binding(get: { password.oneTimeOn }, set: actions.setOneTime))
                .toggleStyle(.switch)
                .controlSize(.mini)
                .font(.callout)
            Text(MainWindowContent.oneTimeOff)
                .font(.caption2).foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        if !PasswordAccessSection.isSet(password.unattended) {
            Button(MainWindowContent.setPasswordButton) { actions.settings(.devices) }
                .controlSize(.small)
                .padding(.top, 2)
        }
    }

    private var devicesGroup: some View {
        VStack(alignment: .leading, spacing: 0) {
            heading(MainWindowContent.devicesHeading)
            card {
                if let empty = devices.empty {
                    Text(empty).font(.callout).foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
                ForEach(Array(devices.rows.enumerated()), id: \.element.id) { i, row in
                    if i > 0 { Divider().padding(.vertical, 2) }
                    DeviceRowView(row: row) { actions.disconnectGuest($0) }
                }
                Button(MainWindowContent.pairButton, action: actions.pair)
                    .controlSize(.small)
                    .disabled(!presentation.canPair)
                    .padding(.top, 4)
            }
        }
    }

    /// A newer release, between the sidebar's groups and its foot: quiet (one small line in the accent
    /// colour, no badge and no dot), and never in the way of what the foot says. A click opens the
    /// release's page on GitHub, where the person downloads it; Vyu downloads and installs nothing.
    private func updateLine(_ offer: UpdatePolicy.Offer) -> some View {
        VStack(spacing: 0) {
            Button { actions.openUpdate(offer.url) } label: {
                HStack(spacing: 6) {
                    Image(systemName: "arrow.down.circle")
                    Text(UpdatePolicy.sidebarLine(offer)).lineLimit(1)
                    Spacer(minLength: 0)
                }
                .font(.callout)
                .foregroundStyle(Color.accentColor)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .help(UpdatePolicy.sidebarHelp(offer))
            .accessibilityLabel(UpdatePolicy.sidebarHelp(offer))
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            Divider()
        }
    }

    /// The foot: a green dot and what Vyu is doing, or an orange one and the first thing that needs the
    /// user, which a click takes you to; and the gear for Settings.
    private var foot: some View {
        let status = MainWindowContent.status(headline: presentation.header,
                                              attention: presentation.attention.map(\.title))
        let go = presentation.attention.first.flatMap { attentionAction($0.action) }
        return HStack(spacing: 8) {
            Circle()
                .fill(status.ok ? Color.green : Color.orange)
                .frame(width: 8, height: 8)
            if let go {
                Button(status.text, action: go)
                    .buttonStyle(.plain)
                    .font(.callout)
                    .foregroundStyle(.orange)
                    .lineLimit(2)
            } else {
                Text(status.text)
                    .font(.callout)
                    .foregroundStyle(status.ok ? AnyShapeStyle(.secondary) : AnyShapeStyle(Color.orange))
                    .lineLimit(2)
            }
            Spacer(minLength: 4)
            iconButton("gearshape", help: MainWindowContent.settingsButton) { actions.settings(nil) }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .help(presentation.attention.first?.subtitle ?? "")
    }

    private func attentionAction(_ action: StatusPresentation.Attention.Action) -> (() -> Void)? {
        switch action {
        case .allowScreenRecording: actions.allowScreenRecording
        case .allowAccessibility: actions.allowAccessibility
        case .showRemoteAccess: { actions.settings(.remoteAccess) }
        case .showDevices: { actions.settings(.devices) }
        case .showGeneral: { actions.settings(.general) }
        case .pairingRequest(let name, let showing): { actions.pairingRequest(name, showing) }
        case .none: nil
        }
    }

    // MARK: The Macs

    @ViewBuilder private var macsPane: some View {
        if let macs {
            macs.frame(maxWidth: .infinity, maxHeight: .infinity)
        } else {
            VStack(spacing: 8) {
                Image(systemName: "display.2").font(.system(size: 34)).foregroundStyle(.tertiary)
                Text(MainWindowContent.macsHeading).font(.headline)
                Text(MainWindowContent.noMacs)
                    .font(.callout).foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                    .frame(maxWidth: 320)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Color(nsColor: .textBackgroundColor))
        }
    }

    // MARK: Pieces

    private func heading(_ text: String) -> some View {
        Text(text.uppercased())
            .font(.caption2).bold()
            .foregroundStyle(.secondary)
            .padding(.leading, 2)
            .padding(.bottom, 6)
    }

    private func card<Content: View>(@ViewBuilder _ content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 4, content: content)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(12)
            .background(RoundedRectangle(cornerRadius: 12).fill(Color(nsColor: .controlBackgroundColor)))
            .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(Color.secondary.opacity(0.18)))
    }

    private func iconButton(_ symbol: String, help: String, action: @escaping () -> Void) -> some View {
        Button(action: action) { Image(systemName: symbol) }
            .buttonStyle(.borderless)
            .help(help)
            .accessibilityLabel(help)
    }
}

/// One line of the sidebar's Devices group: what streams, a connected device, or a guest, with its
/// Disconnect once the pointer is over the row.
private struct DeviceRowView: View {
    let row: MainWindowContent.Row
    let disconnectGuest: (String) -> Void

    @State private var hovering = false

    var body: some View {
        HStack(alignment: .top, spacing: 8) {
            Image(systemName: row.symbol)
                .foregroundStyle(.secondary)
                .frame(width: 18)
            VStack(alignment: .leading, spacing: 1) {
                Text(row.title)
                    .lineLimit(1)
                    .truncationMode(.middle)
                if let detail = row.detail {
                    Text(detail)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .monospacedDigit()
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
            Spacer(minLength: 4)
            // Only under the pointer, so a long name has the sidebar's whole width the rest of the
            // time; VoiceOver and Full Keyboard Access reach it whether or not a pointer is there.
            if let guest = row.guestID, hovering {
                Button(MainWindowContent.disconnectButton) { disconnectGuest(guest) }
                    .controlSize(.small)
                    .accessibilityLabel(MainWindowContent.disconnectGuest(row.title))
            }
        }
        .padding(.vertical, 3)
        .contentShape(Rectangle())
        .onHover { hovering = $0 }
    }
}

/// The main window on the live model: the host's presentation, its password access and the viewer's
/// state (MacViewer publishes it), with the model's actions.
struct LiveMainWindowView: View {
    let model: AppModel
    let macs: AnyView?

    var body: some View {
        MainWindowView(presentation: model.presentation, thisMac: MainWindowGroup.thisMac(model),
                       devices: MainWindowGroup.of(model), password: MainWindowGroup.password(model),
                       update: model.updates.offer, macs: macs,
                       actions: MainWindowView.Actions(
                        pair: { model.pairDevice() },
                        settings: { model.showSettings?($0) },
                        allowScreenRecording: { model.permissions.requestScreenRecording() },
                        allowAccessibility: { model.permissions.requestAccessibility() },
                        pairingRequest: { model.showPairingRequest(name: $0, showing: $1) },
                        disconnectGuest: { model.disconnectGuest($0) },
                        // For this Mac only and marked as Vyu's own, so it never goes to a device that
                        // shares the clipboard, a guest's included (OwnCopy).
                        copy: { OwnCopy.copyOnThisMacOnly($0) },
                        setOneTime: { model.settings.oneTimePassword = $0 },
                        renewOneTime: { model.renewOneTimePassword() },
                        openUpdate: { NSWorkspace.shared.open($0) }))
    }
}

/// What the main window reads of a live model: the Devices group through MainWindowContent's rule, the
/// card for this Mac, and its password access.
enum MainWindowGroup {
    @MainActor
    static func of(_ model: AppModel, now: Date = Date()) -> MainWindowContent.Group {
        of(model.presentation, guests: password(model).guests, now: now)
    }

    static func of(_ p: StatusPresentation, guests: [PasswordStatus.Guest], now: Date) -> MainWindowContent.Group {
        MainWindowContent.devices(source: p.source.map(row), devices: p.devices.map(row),
                                  guests: guests.map {
                                      MainWindowContent.Guest(id: $0.id, name: $0.name, joinedAt: $0.joinedAt,
                                                              inSession: $0.inSession)
                                  },
                                  now: now)
    }

    @MainActor
    static func password(_ model: AppModel) -> PasswordStatus {
        model.coordinator?.status.snapshot.remote?.password ?? PasswordStatus()
    }

    @MainActor
    static func thisMac(_ model: AppModel) -> MainWindowContent.ThisMac {
        MainWindowContent.thisMac(name: model.remote?.currentMacName, advertisedName: model.presentation.advertisedName,
                                  remoteAccess: model.presentation.remoteAccessNote, synthetic: model.synthetic)
    }

    private static func row(_ r: StatusPresentation.Row) -> MainWindowContent.Row {
        MainWindowContent.Row(id: r.id, symbol: r.symbol, title: r.title, detail: r.detail)
    }
}

/// The window itself: made once and hidden on close, as Settings is. While it is open Vyu is a regular
/// app with a Dock icon (MacViewer owns the activation policy for every window of Vyu's, so the main
/// window and the viewer never fight over it).
@MainActor
final class MainWindowController: NSWindowController, NSWindowDelegate {
    private let model: AppModel
    /// Open from `show` until the window closes: what MacViewer counts (never `isVisible`, which is false
    /// while the window is minimized or Vyu is hidden with ⌘H).
    private(set) var isOpen = false

    init(model: AppModel) {
        self.model = model
        let hosting = NSHostingController(rootView: LiveMainWindowView(model: model, macs: MacViewer.shared.macPane()))
        // One surface to the very top edge: with fullSizeContentView the content view spans the title
        // bar, and a hosting controller lays its view out below the title bar's safe area, which left
        // the window's own background showing as a band above both panes (measured 2026-12-22: 28 pt,
        // the title bar's height). Each pane's own top padding clears the traffic lights instead.
        hosting.safeAreaRegions = []
        let window = NSWindow(contentViewController: hosting)
        window.title = MainWindowContent.windowTitle
        window.styleMask = [.titled, .closable, .miniaturizable, .resizable, .fullSizeContentView]
        window.titlebarAppearsTransparent = true
        window.titleVisibility = .hidden
        window.isReleasedWhenClosed = false
        window.collectionBehavior.insert(.moveToActiveSpace)
        super.init(window: window)
        window.delegate = self
        if !window.setFrameUsingName("VyuMain") { window.center() }
        window.setFrameAutosaveName("VyuMain")
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("not from a nib") }

    /// The window forward. `activate`: the person asked for it (the Dock icon, Open Vyu, opening Vyu
    /// again), and Vyu comes in front; false when a session's end brings it up (MacViewer.sessionGone),
    /// which must never take the keyboard from whatever the person is doing.
    func show(activate: Bool) {
        guard let window else { return }
        isOpen = true
        if activate {
            WindowPlacement.bringForward(window)
        } else {
            window.makeKeyAndOrderFront(nil)
        }
    }

    func windowWillClose(_ notification: Notification) {
        isOpen = false
        // A turn later, once AppKit has finished closing it, as the viewer's windows do.
        DispatchQueue.main.async { MainActor.assumeIsolated { MacViewer.shared.windowDoneWithDock() } }
    }

    // MARK: TEST ONLY (-VyuMainWindowAfter, -VyuMainWindowShot)

    /// The window's groups as text: this Mac's card, the Devices group's rows, and whether the Macs pane
    /// shows.
    func report() -> String {
        let mac = MainWindowGroup.thisMac(model)
        var out = "\(mac.name) — \(mac.network)\(mac.remote.map { " — \($0)" } ?? "")\n"
        let status = MainWindowContent.status(headline: model.presentation.header,
                                              attention: model.presentation.attention.map(\.title))
        out += "\(status.ok ? "●" : "⚠") \(status.text)\n"
        out += MainWindowContent.dump(MainWindowGroup.of(model))
        if let offer = model.updates.offer { out += "↓ \(UpdatePolicy.sidebarLine(offer)) — \(offer.url.absoluteString)\n" }
        out += model.viewerOffered ? "[Macs]\n" : "[no Macs pane]\n"
        return out
    }

    /// Writes the window, its title bar and toolbar included, as cacheDisplay draws them (as Settings').
    func writeShot(to url: URL) -> Bool {
        guard let frameView = window?.contentView?.superview,
              let rep = frameView.bitmapImageRepForCachingDisplay(in: frameView.bounds) else { return false }
        frameView.cacheDisplay(in: frameView.bounds, to: rep)
        return (try? rep.representation(using: .png, properties: [:])?.write(to: url)) != nil
    }
}

/// The app icon drawn small beside its name, from the 1024 grid of design/AppIcon.svg. Drawn, not
/// loaded: the bare binary the previews run in has no icon of its own.
private struct IconMark: View {
    let side: CGFloat

    var body: some View {
        Canvas { ctx, size in
            ctx.scaleBy(x: size.width / 1024, y: size.height / 1024)
            func window(_ x: CGFloat, _ y: CGFloat) -> Path {
                Path(roundedRect: CGRect(x: x, y: y, width: 560, height: 430), cornerRadius: 84)
            }
            let coral = Color(red: 0xD9 / 255, green: 0x2E / 255, blue: 0x62 / 255)
            let top = Color(red: 0xFF / 255, green: 0x8A / 255, blue: 0x5C / 255)
            ctx.fill(Path(roundedRect: CGRect(x: 0, y: 0, width: 1024, height: 1024), cornerRadius: 229),
                     with: .linearGradient(Gradient(colors: [top, coral]), startPoint: .zero, endPoint: CGPoint(x: 0, y: 1024)))
            ctx.fill(window(150, 226), with: .color(.white.opacity(0.42)))
            ctx.fill(window(314, 368), with: .color(.white))
            var pointer = Path()
            pointer.addLines([CGPoint(x: 500, y: 478), CGPoint(x: 590, y: 712), CGPoint(x: 634, y: 612), CGPoint(x: 734, y: 568)])
            pointer.closeSubpath()
            ctx.fill(pointer, with: .color(coral))
            ctx.stroke(pointer, with: .color(coral), style: StrokeStyle(lineWidth: 34, lineJoin: .round))
        }
        .frame(width: side, height: side)
        .accessibilityHidden(true)
    }
}
