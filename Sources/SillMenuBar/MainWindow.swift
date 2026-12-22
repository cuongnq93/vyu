import AppKit
import SwiftUI
import SillClient
import SillHostCore
import StreamProtocol

/// Sill's main window: the app's front door, opened at launch, by the Dock icon, by opening Sill again
/// from the Finder or Spotlight, and by the status menu's Open Sill. Two groups, as the owner decided on
/// 2026-12-22: **Devices**, what this Mac serves (what streams, each connected iPhone, iPad or Mac viewer,
/// each guest a one-time password let in, with its Disconnect) and Pair iPhone or iPad…; and **Macs**, the
/// ones this Mac can connect to as a client, which is the connect window's own list (MacViewer.macList:
/// ConnectView on the viewer's one client), with Show and Disconnect while a Mac is being viewed. The
/// status menu keeps only what needs the user and the way here; every setting lives in Settings.
///
/// Values in, actions out (as DevicesPane), so the previews draw every state without a host
/// (-SillRenderPreviews). The rows and their words are MainWindowContent's, checked on their own.
struct MainWindowView: View {
    struct Actions {
        var pair: () -> Void = {}
        var settings: (SettingsTab?) -> Void = { _ in }
        var allowScreenRecording: () -> Void = {}
        var allowAccessibility: () -> Void = {}
        /// "‹device› Wants to Pair": its name and whether a window shows its code already.
        var pairingRequest: (String, Bool) -> Void = { _, _ in }
        var disconnectGuest: (String) -> Void = { _ in }
        var showViewer: () -> Void = {}
        var disconnectViewer: () -> Void = {}
    }

    let presentation: StatusPresentation
    let devices: MainWindowContent.Group
    /// The Mac being viewed (MacViewer.State), with Show and Disconnect; nil while none is.
    var viewing: String?
    /// The Macs this Mac can connect to (MacViewer.macList); nil where the viewer is not offered, and the
    /// group is then left out whole.
    var macs: AnyView?
    var actions = Actions()

    var body: some View {
        VStack(spacing: 0) {
            Form {
                if !presentation.attention.isEmpty {
                    Section { ForEach(presentation.attention) { attentionRow($0) } }
                }
                Section {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(presentation.header).font(.headline)
                        if let subtitle = presentation.subtitle {
                            Text(subtitle)
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }
                    if let empty = devices.empty {
                        Text(empty).foregroundStyle(.secondary)
                    }
                    ForEach(devices.rows) { deviceRow($0) }
                    Button(MainWindowContent.pairButton, action: actions.pair)
                        .disabled(!presentation.canPair)
                } header: {
                    Text(MainWindowContent.devicesHeading)
                }
            }
            .formStyle(.grouped)
            .fixedSize(horizontal: false, vertical: true)
            if let macs {
                Divider()
                macsHeader
                macs
            } else {
                // Sill.app run with --synthetic offers no viewer: the Devices group alone, at the top.
                Spacer(minLength: 0)
            }
        }
        .background(Color(nsColor: .windowBackgroundColor))
        .frame(minWidth: 460, idealWidth: 520, minHeight: 380, idealHeight: 680)
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Button { actions.settings(nil) } label: { Image(systemName: "gearshape") }
                    .help(MainWindowContent.settingsButton)
                    .accessibilityLabel(MainWindowContent.settingsButton)
            }
        }
    }

    /// The Macs group's heading, and while a Mac is viewed its name with Show and Disconnect (what the
    /// status menu's "Viewing ‹Mac›" submenu offered).
    private var macsHeader: some View {
        HStack(spacing: 8) {
            Text(viewing.map(MainWindowContent.viewing) ?? MainWindowContent.macsHeading)
                .font(.headline)
            Spacer(minLength: 8)
            if viewing != nil {
                Button(MainWindowContent.showButton, action: actions.showViewer)
                Button(MainWindowContent.disconnectButton, action: actions.disconnectViewer)
            }
        }
        .controlSize(.small)
        .padding(.horizontal, 16)
        .padding(.vertical, 8)
    }

    /// Something that needs the user, as the status menu shows it: an orange sign, the line and what to do.
    @ViewBuilder private func attentionRow(_ a: StatusPresentation.Attention) -> some View {
        LabeledContent {
            if let button = attentionButton(a.action) {
                Button(button.title, action: button.action)
            }
        } label: {
            Label(a.title, systemImage: "exclamationmark.triangle.fill")
                .foregroundStyle(.orange)
            Text(a.subtitle)
        }
    }

    private func attentionButton(_ action: StatusPresentation.Attention.Action) -> (title: String, action: () -> Void)? {
        switch action {
        case .allowScreenRecording: ("Allow…", actions.allowScreenRecording)
        case .allowAccessibility: ("Allow…", actions.allowAccessibility)
        case .showRemoteAccess: ("Remote Access…", { actions.settings(.remoteAccess) })
        case .showDevices: ("Devices…", { actions.settings(.devices) })
        case .showGeneral: ("General…", { actions.settings(.general) })
        case .pairingRequest(let name, let showing): ("Show a Code…", { actions.pairingRequest(name, showing) })
        case .none: nil
        }
    }

    /// One line of the Devices group: what streams, a connected device, or a guest with its Disconnect.
    private func deviceRow(_ row: MainWindowContent.Row) -> some View {
        LabeledContent {
            if let guest = row.guestID {
                Button(MainWindowContent.disconnectButton) { actions.disconnectGuest(guest) }
                    .accessibilityLabel(MainWindowContent.disconnectGuest(row.title))
            }
        } label: {
            Label {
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
            } icon: {
                Image(systemName: row.symbol).foregroundStyle(.secondary)
            }
        }
    }
}

/// The main window on the live model: the host's presentation and password status, the viewer's state
/// (MacViewer publishes it), and the model's actions.
struct LiveMainWindowView: View {
    let model: AppModel
    let macs: AnyView?
    @ObservedObject private var viewer = MacViewer.shared

    var body: some View {
        MainWindowView(presentation: model.presentation, devices: MainWindowGroup.of(model), viewing: viewing,
                       macs: macs,
                       actions: MainWindowView.Actions(
                        pair: { model.pairDevice() },
                        settings: { model.showSettings?($0) },
                        allowScreenRecording: { model.permissions.requestScreenRecording() },
                        allowAccessibility: { model.permissions.requestAccessibility() },
                        pairingRequest: { model.showPairingRequest(name: $0, showing: $1) },
                        disconnectGuest: { model.disconnectGuest($0) },
                        showViewer: { MacViewer.shared.showViewer() },
                        disconnectViewer: { MacViewer.shared.disconnect() }))
    }

    private var viewing: String? {
        guard model.viewerOffered, case .viewing(let name) = viewer.state else { return nil }
        return name
    }
}

/// The Devices group for a live model: the host's presentation rows and the guests its password access let
/// in, through MainWindowContent's rule.
enum MainWindowGroup {
    @MainActor
    static func of(_ model: AppModel, now: Date = Date()) -> MainWindowContent.Group {
        let guests = model.coordinator?.status.snapshot.remote?.password.guests ?? []
        return of(model.presentation, guests: guests, now: now)
    }

    static func of(_ p: StatusPresentation, guests: [PasswordStatus.Guest], now: Date) -> MainWindowContent.Group {
        MainWindowContent.devices(source: p.source.map(row), devices: p.devices.map(row),
                                  guests: guests.map {
                                      MainWindowContent.Guest(id: $0.id, name: $0.name, joinedAt: $0.joinedAt,
                                                              inSession: $0.inSession)
                                  },
                                  now: now)
    }

    private static func row(_ r: StatusPresentation.Row) -> MainWindowContent.Row {
        MainWindowContent.Row(id: r.id, symbol: r.symbol, title: r.title, detail: r.detail)
    }
}

/// The window itself: made once and hidden on close, as Settings is. While it is open Sill is a regular
/// app with a Dock icon (MacViewer owns the activation policy for every window of Sill's, so the main
/// window and the viewer never fight over it).
@MainActor
final class MainWindowController: NSWindowController, NSWindowDelegate {
    private let model: AppModel
    /// Open from `show` until the window closes: what MacViewer counts (never `isVisible`, which is false
    /// while the window is minimized or Sill is hidden with ⌘H).
    private(set) var isOpen = false

    init(model: AppModel) {
        self.model = model
        let hosting = NSHostingController(rootView: LiveMainWindowView(model: model, macs: MacViewer.shared.macList()))
        // The Macs group's + (ConnectView's toolbar) and this window's gear live in the window's toolbar.
        hosting.sceneBridgingOptions = [.toolbars]
        let window = NSWindow(contentViewController: hosting)
        window.title = MainWindowContent.windowTitle
        window.styleMask = [.titled, .closable, .miniaturizable, .resizable]
        window.isReleasedWhenClosed = false
        window.collectionBehavior.insert(.moveToActiveSpace)
        super.init(window: window)
        window.delegate = self
        if !window.setFrameUsingName("SillMain") { window.center() }
        window.setFrameAutosaveName("SillMain")
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("not from a nib") }

    /// The window forward. `activate`: the person asked for it (the Dock icon, Open Sill, opening Sill
    /// again), and Sill comes in front; false when a session's end brings it up (MacViewer.sessionGone),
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

    // MARK: TEST ONLY (-SillMainWindowAfter, -SillMainWindowShot)

    /// The window's groups as text: the Devices group's rows, and whether the Macs group shows.
    func report() -> String {
        let group = MainWindowGroup.of(model)
        var out = "\(model.presentation.header)\(model.presentation.subtitle.map { " — \($0)" } ?? "")\n"
        for a in model.presentation.attention { out += "⚠ \(a.title) — \(a.subtitle)\n" }
        out += MainWindowContent.dump(group)
        out += model.viewerOffered ? "[Macs]\n" : "[no Macs group]\n"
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
