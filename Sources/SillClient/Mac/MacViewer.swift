import AppKit
import Combine
import SwiftUI
import StreamProtocol

/// Sill.app's client (docs/superpowers/specs/2026-11-04-mac-viewer-in-sill-app-design.md §4.5): one
/// StreamClient, made the first time the main window draws its pane of Macs and kept until Sill quits
/// (before that nothing browses, dials or runs), and its windows. SillMenuBar's one handle on it: the main
/// window, Quit, the TEST ONLY launch hooks. While a window of it is open Sill is a regular app (a Dock icon,
/// ⌘Tab, a menu bar); with all of them closed, the menu bar app again. Sill is made the active app only by the
/// person's own choice (the status menu's Open Sill, `showConnectWindow(activate: true)`, `showViewer`), never by the
/// session's events: a reconnect or the end of trying can come minutes or hours after the person left, and an
/// active viewer would take their keys (and with Capture System Shortcuts, ⌘Tab). Main thread.
@MainActor
package final class MacViewer: NSObject, NSWindowDelegate, ObservableObject {
    package static let shared = MacViewer()

    /// What the main window's pane shows on a card: nothing of its own, or the Mac being viewed, with
    /// Show and Disconnect.
    package enum State: Equatable {
        case idle
        case viewing(String)
    }

    @Published package private(set) var state = State.idle

    /// Sill's main window (SillMenuBar's MainWindowController), which lists the Macs this client finds in
    /// place of the connect window. While it is registered the viewer shows it instead of making a connect
    /// window of its own, and counts it among the windows that keep Sill a regular app. A test run
    /// (`quiet`) never uses it: its windows must stay off every display.
    package struct MainWindow {
        package var show: @MainActor (_ activate: Bool) -> Void
        /// Open, minimized and hidden included (never `isVisible`, as for the viewer's own windows).
        package var isOpen: @MainActor () -> Bool
        package var window: @MainActor () -> NSWindow?

        package init(show: @escaping @MainActor (Bool) -> Void, isOpen: @escaping @MainActor () -> Bool,
                     window: @escaping @MainActor () -> NSWindow?) {
            self.show = show; self.isOpen = isOpen; self.window = window
        }
    }

    package var mainWindow: MainWindow?
    /// The one client, from the first time the main window draws its pane on.
    private(set) var client: StreamClient?
    /// The Discovered tab's other source: the Macs on this Mac's own Tailscale network. It runs nothing
    /// until the pane asks it to, and nothing at all in a test run (`quiet`) or where the viewer is not
    /// offered (TailnetScan.allowed).
    let tailnet = TailnetScan()
    private var connectWindow: ViewerHostWindow?
    /// The connect window is open: from `showConnectWindow` until it closes or steps aside for the viewer. Not
    /// `isVisible`, which is false while it is minimized or Sill is hidden (⌘H).
    private var connectWindowOpen = false
    private var viewer: ViewerWindowController?
    private var watching: [AnyCancellable] = []
    /// Quit has begun (`prepareForQuit`): no session's change shows a window any more. While Quit waits for a
    /// streamed window to leave full screen (AppDelegate's `.terminateLater`, up to 2 s of run loop), the
    /// session's end would otherwise bring the connect window up for a moment.
    private var quitting = false
    /// TEST ONLY (`startFromLaunchArguments`, the bare binary): a test run never reaches this Mac's screen,
    /// keyboard or front. Sill stays an accessory app (no Dock icon, no ⌘Tab entry: `becomeRegular`), and its
    /// windows are ordered in off every display, never key or in front (ViewerHostWindow.orderInOffScreen), still
    /// visible to AppKit, so the picture decodes and the viewport is the window's size.
    var quiet = false

    /// The Macs this Mac can connect to, on this viewer's one client, made here on the first call: the
    /// main window's right pane (SillMenuBar's MainWindowView), ConnectView in its pane style, which
    /// follows the Mac being viewed. Nil where the viewer is not offered (ClientHostFacts.viewerOffered),
    /// and the pane then says so.
    package func macPane() -> AnyView? {
        guard let c = makeClientIfNeeded() else { return nil }
        return AnyView(MacPane(client: c, viewer: self, tailnet: tailnet))
    }

    /// The list of Macs forward: the main window where there is one, else the connect window, with the
    /// client made on its first opening. `activate`: the person asked for it (the status menu's Open Sill,
    /// Show), and Sill comes in front; false when the session's end shows it (`sessionGone`): forward among
    /// Sill's windows, Sill left where it is (and in a test run, which never activates: `quiet`).
    package func showConnectWindow(activate: Bool) {
        guard let c = makeClientIfNeeded() else { return }
        if !quiet, let main = mainWindow {
            windowNeedsDock(activate: activate)
            main.show(activate)
            return
        }
        let window = connectWindow ?? makeConnectWindow(c)
        connectWindow = window
        connectWindowOpen = true
        becomeRegular(activate: activate)
        if quiet { window.orderInOffScreen() } else { window.makeKeyAndOrderFront(nil) }
    }

    /// Show, from the viewed Mac's card: its window forward (the main window when it has none), Sill in
    /// front.
    package func showViewer() {
        guard let viewer, viewer.isOpen || client?.connected == true else { showConnectWindow(activate: true); return }
        becomeRegular(activate: true)
        open(viewer)
    }

    /// Disconnect, from the viewed Mac's card: the person's, as the viewer's close button, the Viewer menu's and the
    /// toolbar's are, one behaviour for all of them: the viewer closes, the session ends, and nothing else
    /// shows (the connect window comes up only for a session that ended by itself, to say why: `sessionGone`).
    /// With no viewer open (a reconnect or a dial from the connect window), it stops that.
    package func disconnect() {
        if let v = viewer, v.isOpen {
            v.closeAsDisconnect()     // onClosedByPerson ends the session
        } else {
            client?.disconnect()
            ClientHost.log("Viewer: disconnected (the main window).")
        }
    }

    /// Quit (AppDelegate), before the host stops: the other Mac sees this Mac leave at once rather than when
    /// its connection times out, and no window of the viewer shows again meanwhile (`quitting`).
    package func prepareForQuit() {
        quitting = true
        guard let client else { return }
        if let v = viewer, v.isOpen {
            v.closeAsDisconnect()
        } else if client.connected {
            client.disconnect()
        }
    }

    /// Quit, before AppKit's terminate (SillApplication): AppKit's terminate returns at once, asking the app
    /// delegate nothing, while a window has a sheet attached (plan 2's Results, "Còn mở": every Quit did
    /// nothing while the connect window showed its code sheet). The pairing is cancelled, as the sheet's
    /// Cancel cancels it, and the sheet ends; then the quit goes on.
    package func endSheetsForQuit() {
        guard let window = [connectWindow, mainWindow?.window()].compactMap({ $0 }).first(where: { $0.attachedSheet != nil })
        else { return }
        client?.cancelPairing()
        // AppKit's `attachedSheet` is the outermost only: walk down to the deepest and end them from the
        // innermost out, each on the window it is attached to.
        var chain: [NSWindow] = [window]
        while let next = chain.last?.attachedSheet { chain.append(next) }
        for (parent, sheet) in zip(chain, chain.dropFirst()).reversed() { parent.endSheet(sheet) }
        ClientHost.log("Viewer: Quit: the connect window's sheet ended; the pairing is cancelled.")
    }

    // MARK: The client

    /// The client, made once; nil where the viewer is not offered (ClientHostFacts.viewerOffered: Sill.app run
    /// with `--synthetic`, whose main window shows no pane of Macs), so its saved Macs are never cleared.
    private func makeClientIfNeeded() -> StreamClient? {
        if let client { return client }
        guard ClientHost.facts.viewerOffered else {
            ClientHost.log("Viewer: not offered in Sill.app run with --synthetic (its device key lives in memory, its saved Macs do not).")
            return nil
        }
        // The connect window lists Macs, without tiles (ConnectionList.Style.list): no session's end keeps a
        // picture of the Mac (ConnectionList.takesPreview), and none is shown.
        UserDefaults.standard.register(defaults: [ConnectionList.styleKey: ConnectionList.Style.list.rawValue])
        // The Discovered tab's two sources, both on unless the person turned one off.
        DiscoverySources.register(UserDefaults.standard)
        tailnet.quiet = { [weak self] in self?.quiet ?? false }
        let c = StreamClient()
        client = c
        ClientHost.log("Viewer: device key \(Self.keyPlace).")
        #if DEBUG
        // TEST ONLY: -SillViewerNoBrowse 1 keeps the bare binary off Bonjour (no Local Network prompt, no
        // real Mac listed); its tests dial by address.
        let browse = !(ClientHost.facts.testHooks && UserDefaults.standard.bool(forKey: "SillViewerNoBrowse"))
        #else
        let browse = true
        #endif
        // Looking on the local network is the Discovered tab's first switch; the pane turns it on and off
        // from here on (MacPane), and a Mac that left it off never browses at all.
        if browse && UserDefaults.standard.bool(forKey: DiscoverySources.localNetworkKey) {
            c.startBrowsing()
        } else {
            // Nothing browses: the idle line says so rather than "Looking for Macs on this network", which
            // `stopBrowsing` also does when the switch goes off later.
            c.discoveryChanged()
        }
        c.startRemote()          // saved Macs without this Mac's key are cleared
        watch(c)
        return c
    }

    private static var keyPlace: String {
        switch ClientHost.facts.deviceKeyStore {
        case .keychain(.none): return "in the login keychain"
        case .keychain(.some(let group)): return "in the data-protection keychain (access group \(group))"
        case .memory, .directory: return ClientHost.keyFile?.summary ?? "in memory for this run"
        }
    }

    private func watch(_ c: StreamClient) {
        // A turn later: a session's end publishes `connected` before it decides on a reconnect.
        c.$connected.removeDuplicates().sink { [weak self] _ in
            DispatchQueue.main.async { MainActor.assumeIsolated { self?.connectedChanged() } }
        }.store(in: &watching)
        c.$status.removeDuplicates().sink { [weak self] line in
            if !line.isEmpty { ClientHost.log("Viewer: \(line)") }
            DispatchQueue.main.async { MainActor.assumeIsolated { self?.statusChanged() } }
        }.store(in: &watching)
        // "Viewing ‹Mac›" follows the Mac's own name, which a plain door's session learns only from its first
        // window list (before it, the Bonjour name or the address).
        c.$macName.removeDuplicates().sink { [weak self] _ in
            DispatchQueue.main.async { MainActor.assumeIsolated { self?.nameChanged() } }
        }.store(in: &watching)
        c.$videoSize.removeDuplicates().sink { [weak self] size in
            guard size != .zero else { return }
            DispatchQueue.main.async { MainActor.assumeIsolated { self?.pictureCame(size) } }
        }.store(in: &watching)
    }

    /// The session came, or went. It went: `sessionGone`. It came, and Sill is never made active for it (the
    /// session's events never are: the class's note):
    /// - the viewer is open (minimized too: a reconnect while it shows its line): it stays as it is, neither
    ///   shown again nor brought forward;
    /// - the connect window is open (the person is connecting from it): the viewer opens in its place, Sill's
    ///   key window, but Sill stays in front only if it already was;
    /// - no window of the viewer is open: a reconnect StreamClient kept after it stopped trying (a fresh
    ///   listing, a wake), or after the person closed every window, which nobody is waiting for: it is
    ///   disconnected, with no window, and one line says so.
    private func connectedChanged() {
        guard let c = client, !quitting else { return }
        guard c.connected else { sessionGone(); return }
        guard anyWindowOpen else {
            ClientHost.log("Viewer: \(Self.name(of: c)) connected with no window of the viewer open; disconnecting.")
            c.disconnect()
            return
        }
        let v = viewer ?? makeViewer(c)
        viewer = v
        connectWindow?.orderOut(nil)
        connectWindowOpen = false
        if !v.isOpen {
            becomeRegular(activate: false)
            open(v)
        }
        v.sessionStarted()
        state = .viewing(Self.name(of: c))
        ClientHost.log("Viewer: viewing \(Self.name(of: c)).")
    }

    /// A new line while no session runs: a reconnect that stopped trying closes the viewer (`sessionGone`).
    /// Both of StreamClient's ends of trying set one ("Stopped trying to reach ‹Mac›…").
    private func statusChanged() {
        guard let c = client, !c.connected else { return }
        sessionGone()
    }

    private func nameChanged() {
        guard let c = client, case .viewing = state else { return }
        state = .viewing(Self.name(of: c))
    }

    /// No session. While the reconnect still dials by itself (`reconnectDialsByItself`) the viewer window
    /// stays open, minimized or not, its line over the black picture; once it does not, the session is gone
    /// for good: the viewer closes and the connect window says why, in StreamClient's words, forward among
    /// Sill's windows but with Sill left where it is (the person may have left minutes ago). A later listing
    /// that restarts the reconnect and connects opens the viewer again while that window is open, and is
    /// disconnected once it is closed (`connectedChanged`).
    private func sessionGone() {
        guard let c = client, !quitting else { return }
        if c.reconnectDialsByItself {
            if let v = viewer, v.isOpen {
                v.sessionGone(c.status)
                state = .viewing(Self.name(of: c))
            } else {
                state = .idle
            }
            return
        }
        // Over for good. The reconnect StreamClient keeps after it stops trying goes too, its words staying: a
        // later listing that restarted it would bring the session back hours later, with nobody asking for it
        // (plan 2's Results). A click on the row connects again.
        if c.reconnect != nil { c.reconnect = nil }
        state = .idle
        if let v = viewer, v.isOpen {
            v.closeQuietly()
            ClientHost.log("Viewer: the session is over; the connect window says why.")
            showConnectWindow(activate: false)
        }
    }

    private func pictureCame(_ size: CGSize) {
        ClientHost.log("Viewer: picture \(Int(size.width))×\(Int(size.height)) px.")
        #if DEBUG
        if let client, let viewer { ViewerInputScript.pictureCame(client, viewer: viewer) }
        #endif
    }

    private func makeViewer(_ c: StreamClient) -> ViewerWindowController {
        let v = ViewerWindowController(client: c)
        v.onClosedByPerson = { [weak self] in
            self?.client?.disconnect()
            self?.state = .idle
            ClientHost.log("Viewer: disconnected (the person closed the viewer).")
        }
        v.onClosed = { [weak self] in
            DispatchQueue.main.async { MainActor.assumeIsolated { self?.becomeAccessoryIfDone() } }
        }
        return v
    }

    private static func name(of c: StreamClient) -> String { c.macName.isEmpty ? c.hostName : c.macName }

    // MARK: Windows and the activation policy

    private func makeConnectWindow(_ c: StreamClient) -> ViewerHostWindow {
        let view = ConnectView(client: c, ownName: { ClientHost.facts.serviceName() })
        let hosting = NSHostingController(rootView: view)
        // The connect window's + (ConnectView's toolbar) lives in the window's own toolbar (macOS 14+).
        hosting.sceneBridgingOptions = [.toolbars]
        let window = ViewerHostWindow(contentViewController: hosting)
        window.title = "Connect to a Mac"
        window.styleMask = [.titled, .closable, .miniaturizable, .resizable]
        window.isReleasedWhenClosed = false
        window.center()
        window.setFrameAutosaveName("SillConnect")
        window.delegate = self
        return window
    }

    /// A window of the viewer is open, minimized or hidden with Sill included; the main window counts,
    /// since it lists the Macs in place of the connect window.
    private var anyWindowOpen: Bool { connectWindowOpen || viewer?.isOpen == true || mainWindow?.isOpen() == true }

    /// A window of Sill's that is not the viewer's opened (the main window): a regular app, in front only
    /// when the person asked for it. SillMenuBar calls it; the activation policy stays MacViewer's alone,
    /// so no two owners fight over it.
    package func windowNeedsDock(activate: Bool) { becomeRegular(activate: activate) }

    /// …and closed: the menu bar app again once no window of Sill's needs the Dock.
    package func windowDoneWithDock() { becomeAccessoryIfDone() }

    /// The viewer's window forward: `show`, or in a test run `showQuietly` (`quiet`).
    private func open(_ v: ViewerWindowController) {
        if quiet { v.showQuietly() } else { v.show() }
    }

    /// A window of the viewer opens: Sill becomes a regular app (the spec's §4.5), and comes in front only when
    /// `activate`, the person's own choice (Open Sill, Show); a session's change opens a window without it
    /// (the class's note). Only from a menu item's action, a window's delegate or the session's change: never
    /// from a modal loop's Task (AppDelegate's modal-loop rule; activation runs none). A test run (`quiet`)
    /// stays the accessory app it started as.
    private func becomeRegular(activate: Bool) {
        guard !quiet else { return }
        if NSApp.activationPolicy() != .regular { NSApp.setActivationPolicy(.regular) }
        if activate { NSApp.activate() }
    }

    /// After a window closed: with none of the viewer's open, the menu bar app again.
    private func becomeAccessoryIfDone() {
        guard !anyWindowOpen else { return }
        if NSApp.activationPolicy() != .accessory { NSApp.setActivationPolicy(.accessory) }
    }

    /// The connect window closed. The policy changes a turn later, as for the viewer (`makeViewer`), once
    /// AppKit has finished closing it.
    package func windowWillClose(_ notification: Notification) {
        connectWindowOpen = false
        DispatchQueue.main.async { MainActor.assumeIsolated { self.becomeAccessoryIfDone() } }
    }

    #if DEBUG
    // MARK: TEST ONLY

    /// The bare binary (ClientHost.facts.testHooks), once this Mac's host listens (AppModel):
    /// `-SillConnect host:port` dials as the iOS app's does (StreamClient.connectFromLaunchArgument; with
    /// `-SillHomeDoor paired` and `-SillHomeCode` an ask and the host's code, or with `-SillHomePassword` a
    /// password typed where it would ask), `-SillViewerSelfConnect 1` dials this Mac's own host at `ownPort`
    /// (the session must end "This is this Mac."). Its windows never take this Mac's front.
    package func startFromLaunchArguments(ownPort: Int?) {
        guard ClientHost.facts.testHooks else { return }
        let defaults = UserDefaults.standard
        if defaults.bool(forKey: "SillViewerSelfConnect") {
            guard let ownPort else { ClientHost.log("Viewer: -SillViewerSelfConnect: this Mac’s host never listened."); return }
            defaults.register(defaults: ["SillConnect": "127.0.0.1:\(ownPort)"])
        }
        guard defaults.string(forKey: "SillConnect") != nil else { return }
        quiet = true
        showConnectWindow(activate: false)
        client?.connectFromLaunchArgument()
    }
    #endif
}

extension StreamClient {
    /// Whether the automatic reconnect still dials its Mac by itself, read from StreamClient's own state: the
    /// viewer stays open while it does (MacViewer.sessionGone). StreamClient keeps `reconnect` after it stops
    /// trying, with "Stopped trying to reach ‹Mac›. Tap it to try again." as its line, so `reconnect != nil`
    /// alone would keep the viewer open over black for good. It dials by itself when:
    /// - a dial of its own is under way (a row's `connection`, a remote `remoteDial`);
    /// - a row lists the Mac (network or Direct, matched as `reconnectIfListed` matches it), the reconnect dials
    ///   that row (DiscoveryPolicy.reconnectTrust: not a Mac whose Sill is too old, `.updateSill`, nor a plain
    ///   door after a session over TLS), and its dials of that listing are not spent (`Reconnect.rowDials` under
    ///   DiscoveryPolicy.reconnectDials; a listing seen afresh, or the return from sleep, starts the count again,
    ///   and so the reconnect); a row it never dials ends it (no remote dial goes while a row lists the Mac);
    /// - no row lists it, and it is a saved Mac whose remote dials go on (`remoteAllowed`, which StreamClient
    ///   turns off at the end of DiscoveryPolicy.redialWindow, or when the Mac answers for good: removed,
    ///   another Mac, Remote Access off);
    /// - no row lists it and it is not a saved Mac: it has no remote path, and dials its row once the Mac is
    ///   listed again, with no end (StreamClient never says it stopped).
    var reconnectDialsByItself: Bool {
        guard let r = reconnect else { return false }
        if connection != nil || remoteDial != nil { return true }
        let listed = macs.filter { m in
            (m.route == .network || m.route == .direct) && !pinRefusedRows.contains(m.id) && reconnectMatches(m, r)
        }
        if !listed.isEmpty {
            // Only a row the reconnect dials counts (reconnectIfListed: DiscoveryPolicy.reconnectTrust): a Mac
            // whose Sill is too old for this build (`.updateSill`), or a plain door after a session over TLS
            // (a DEBUG build's), is listed and never dialed, and no remote dial goes while a row lists it.
            let dialable = listed.contains { m in
                guard m.endpoint != nil else { return false }
                let id = m.macID ?? r.macID
                return DiscoveryPolicy.reconnectTrust(homeDecision(m, macID: id, tap: false),
                                                      savedPin: id.flatMap { savedMac($0)?.fingerprintData }, seen: r.openKey) != nil
            }
            return dialable && r.rowDials < DiscoveryPolicy.reconnectDials
        }
        guard let id = r.macID, savedMac(id) != nil else { return true }
        return r.remoteAllowed
    }

    /// A dial, or a reconnect, runs with no session: the connect window offers Stop (`disconnect`, which ends
    /// both). Not published: the window is drawn again at each of their status lines.
    var dialUnderWay: Bool { !connected && (reconnect != nil || connection != nil || remoteDial != nil) }
}

/// The main window's right pane: the connect list in its pane style, following the Mac being viewed, with
/// Show and Disconnect on its card. It owns the Discovered tab's two switches, kept in Sill's own defaults
/// and never sent to a Mac: the local network one starts and stops the client's browsers, and the
/// Tailscale one the scan.
private struct MacPane: View {
    let client: StreamClient
    @ObservedObject var viewer: MacViewer
    @ObservedObject var tailnet: TailnetScan
    @AppStorage(DiscoverySources.localNetworkKey) private var onLocalNetwork = true
    @AppStorage(DiscoverySources.tailnetKey) private var onTailnet = true

    var body: some View {
        ConnectView(client: client, ownName: { ClientHost.facts.serviceName() }, style: .pane, viewing: viewing,
                    showViewer: { viewer.showViewer() }, disconnectViewer: { viewer.disconnect() },
                    discovery: ConnectPaneView.Discovery(
                        localNetwork: $onLocalNetwork, tailnet: $onTailnet,
                        found: TailnetDiscovery.Pane(state: tailnet.state),
                        appeared: { tailnet.look() }, refresh: { tailnet.refresh() }),
                    tailnetAnswered: tailnet.answered, paneTab: firstTab)
            // Off: both browsers stop and every row they listed goes, the saved Macs untouched (Recent
            // then lists each of them as not on this network). On: they start again.
            .onChange(of: onLocalNetwork) { _, on in
                if on { client.startBrowsing() } else { client.stopBrowsing() }
                ClientHost.log("Viewer: looking for Macs on the local network is \(on ? "on" : "off").")
            }
            .onChange(of: onTailnet, initial: true) { _, on in tailnet.set(on: on) }
    }

    private var viewing: String? {
        if case .viewing(let name) = viewer.state { return name }
        return nil
    }

    /// Recent, as the pane always opens. TEST ONLY: with `-SillTailnetStatus` it opens on Discovered,
    /// whose appearing is what asks for a scan, so a loopback run covers the live path.
    private var firstTab: ConnectPaneView.Tab {
        #if DEBUG
        if TailnetScan.cannedStatus { return .discovered }
        #endif
        return .recent
    }
}

/// The windows MacViewer shows (the connect window and the viewer's): NSWindow itself, but that a test run can
/// place off every display. AppKit keeps part of a titled window on a screen, both when it orders one in wholly
/// off the screens and when one is moved there (`constrainFrameRect`; measured, 2026-11-05: the first put it at the
/// bottom left of the main screen's visible frame, the second kept a 40×110 pt corner on it). `offScreen`, set
/// only by `orderInOffScreen` (MacViewer.quiet), turns that off; while it is off the window is exactly NSWindow,
/// so Sill.app's windows are placed as any app's.
final class ViewerHostWindow: NSWindow {
    private var offScreen = false

    override func constrainFrameRect(_ frameRect: NSRect, to screen: NSScreen?) -> NSRect {
        offScreen ? frameRect : super.constrainFrameRect(frameRect, to: screen)
    }

    /// Where a test run's windows go: 20,000 points left of and below every display, as the menu gates'
    /// fixture puts its one window (Scripts/menufixture.swift), measured once from the screens' union so it
    /// holds whatever the arrangement.
    private static let offScreenOrigin: NSPoint = {
        let all = NSScreen.screens.reduce(NSRect.null) { $0.union($1.frame) }
        let corner = all.isNull ? .zero : all.origin
        return NSPoint(x: corner.x - 20_000, y: corner.y - 20_000)
    }()

    /// TEST ONLY (MacViewer.quiet): ordered in at its own size and style off every display, behind every window,
    /// never key and never taking a click, as the fixture's: AppKit counts it visible, no one sees it, and no key
    /// reaches it.
    func orderInOffScreen() {
        offScreen = true
        ignoresMouseEvents = true
        setFrameOrigin(Self.offScreenOrigin)
        orderBack(nil)
    }
}
