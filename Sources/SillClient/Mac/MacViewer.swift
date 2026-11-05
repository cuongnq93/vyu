import AppKit
import Combine
import SwiftUI
import StreamProtocol

/// Sill.app's client (docs/superpowers/specs/2026-11-04-mac-viewer-in-sill-app-design.md §4.5): one
/// StreamClient, made the first time the person opens the connect window and kept until Sill quits (before
/// that nothing browses, dials or runs), and its windows. SillMenuBar's one handle on it: the status menu's
/// item, Quit, the TEST ONLY launch hooks. While a window of it is open Sill is a regular app (a Dock icon,
/// ⌘Tab, a menu bar); with all of them closed, the menu bar app again. Main thread.
@MainActor
package final class MacViewer: NSObject, NSWindowDelegate {
    package static let shared = MacViewer()

    /// What the status menu offers: Connect to Another Mac…, or the Mac being viewed.
    package enum State: Equatable {
        case idle
        case viewing(String)
    }

    package private(set) var state = State.idle
    /// The one client, from the first Connect to Another Mac… on.
    private(set) var client: StreamClient?
    private var connectWindow: ViewerHostWindow?
    /// The connect window is open: from `showConnectWindow` until it closes or steps aside for the viewer. Not
    /// `isVisible`, which is false while it is minimized or Sill is hidden (⌘H).
    private var connectWindowOpen = false
    private var viewer: ViewerWindowController?
    private var watching: [AnyCancellable] = []
    /// TEST ONLY (`startFromLaunchArguments`, the bare binary): a test run never reaches this Mac's screen,
    /// keyboard or front. Sill stays an accessory app (no Dock icon, no ⌘Tab entry: `becomeRegular`), and its
    /// windows are ordered in off every display, never key or in front (ViewerHostWindow.orderInOffScreen), still
    /// visible to AppKit, so the picture decodes and the viewport is the window's size.
    var quiet = false

    /// Connect to Another Mac…: the connect window, the client made on its first opening.
    package func showConnectWindow() {
        let c = makeClientIfNeeded()
        let window = connectWindow ?? makeConnectWindow(c)
        connectWindow = window
        connectWindowOpen = true
        becomeRegular()
        if quiet { window.orderInOffScreen() } else { window.makeKeyAndOrderFront(nil) }
    }

    /// Show, from the status menu while a Mac is viewed: its window forward (the connect window when it has none).
    package func showViewer() {
        guard let viewer, viewer.isOpen || client?.connected == true else { showConnectWindow(); return }
        becomeRegular()
        open(viewer)
    }

    /// Disconnect, from the status menu.
    package func disconnect() {
        client?.disconnect()
    }

    /// Quit (AppDelegate), before the host stops: the other Mac sees this Mac leave at once rather than when
    /// its connection times out.
    package func prepareForQuit() {
        guard let client, client.connected else { return }
        client.disconnect()
    }

    // MARK: The client

    private func makeClientIfNeeded() -> StreamClient {
        if let client { return client }
        // The connect window lists Macs, without tiles (ConnectionList.Style.list): no session's end keeps a
        // picture of the Mac (ConnectionList.takesPreview), and none is shown.
        UserDefaults.standard.register(defaults: [ConnectionList.styleKey: ConnectionList.Style.list.rawValue])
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
        if browse { c.startBrowsing() }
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
        c.$videoSize.removeDuplicates().sink { [weak self] size in
            guard size != .zero else { return }
            DispatchQueue.main.async { MainActor.assumeIsolated { self?.pictureCame(size) } }
        }.store(in: &watching)
    }

    /// The session came, or went. It came: the viewer window opens (the connect window steps aside). It went:
    /// `sessionGone`.
    private func connectedChanged() {
        guard let c = client else { return }
        guard c.connected else { sessionGone(); return }
        let v = viewer ?? makeViewer(c)
        viewer = v
        connectWindow?.orderOut(nil)
        connectWindowOpen = false
        becomeRegular()
        if !v.isOpen { open(v) }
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

    /// No session. While the reconnect still dials by itself (`reconnectDialsByItself`) the viewer window
    /// stays open, minimized or not, its line over the black picture; once it does not, the session is gone
    /// for good: the viewer closes and the connect window says why, in StreamClient's words. A later listing
    /// that restarts the reconnect and connects opens the viewer again (`connectedChanged`).
    private func sessionGone() {
        guard let c = client else { return }
        if let v = viewer, v.isOpen, c.reconnectDialsByItself {
            v.sessionGone(c.status)
            state = .viewing(Self.name(of: c))
            return
        }
        state = .idle
        if let v = viewer, v.isOpen {
            v.closeQuietly()
            showConnectWindow()
        }
    }

    private func pictureCame(_ size: CGSize) {
        ClientHost.log("Viewer: picture \(Int(size.width))×\(Int(size.height)) px.")
        #if DEBUG
        if let client, let input = viewer?.content.input { ViewerInputScript.pictureCame(client, input: input) }
        #endif
    }

    private func makeViewer(_ c: StreamClient) -> ViewerWindowController {
        let v = ViewerWindowController(client: c)
        v.onClosedByPerson = { [weak self] in
            self?.client?.disconnect()
            self?.state = .idle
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
        let window = ViewerHostWindow(contentViewController: NSHostingController(rootView: view))
        window.title = "Connect to a Mac"
        window.styleMask = [.titled, .closable, .miniaturizable, .resizable]
        window.isReleasedWhenClosed = false
        window.center()
        window.setFrameAutosaveName("SillConnect")
        window.delegate = self
        return window
    }

    /// A window of the viewer is open, minimized or hidden with Sill included.
    private var anyWindowOpen: Bool { connectWindowOpen || viewer?.isOpen == true }

    /// The viewer's window forward: `show`, or in a test run `showQuietly` (`quiet`).
    private func open(_ v: ViewerWindowController) {
        if quiet { v.showQuietly() } else { v.show() }
    }

    /// A window of the viewer opens: Sill becomes a regular app, in front (the spec's §4.5). Only from a
    /// menu item's action, a window's delegate or the session's change: never from a modal loop's Task
    /// (AppDelegate's modal-loop rule; activation runs none). A test run (`quiet`) stays the accessory app it
    /// started as.
    private func becomeRegular() {
        guard !quiet else { return }
        if NSApp.activationPolicy() != .regular { NSApp.setActivationPolicy(.regular) }
        NSApp.activate()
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
    /// `-SillHomeDoor paired` and `-SillHomeCode` an ask and the host's code), `-SillViewerSelfConnect 1`
    /// dials this Mac's own host at `ownPort` (the session must end "This is this Mac."). Its windows never
    /// take this Mac's front.
    package func startFromLaunchArguments(ownPort: Int?) {
        guard ClientHost.facts.testHooks else { return }
        let defaults = UserDefaults.standard
        if defaults.bool(forKey: "SillViewerSelfConnect") {
            guard let ownPort else { ClientHost.log("Viewer: -SillViewerSelfConnect: this Mac’s host never listened."); return }
            defaults.register(defaults: ["SillConnect": "127.0.0.1:\(ownPort)"])
        }
        guard defaults.string(forKey: "SillConnect") != nil else { return }
        quiet = true
        showConnectWindow()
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
    /// - a row lists the Mac (network or Direct, matched as `reconnectIfListed` matches it) and its dials of
    ///   that listing are not spent (`Reconnect.rowDials` under DiscoveryPolicy.reconnectDials; a listing seen
    ///   afresh, or the return from sleep, starts the count again, and so the reconnect);
    /// - no row lists it, and it is a saved Mac whose remote dials go on (`remoteAllowed`, which StreamClient
    ///   turns off at the end of DiscoveryPolicy.redialWindow, or when the Mac answers for good: removed,
    ///   another Mac, Remote Access off);
    /// - no row lists it and it is not a saved Mac: it has no remote path, and dials its row once the Mac is
    ///   listed again, with no end (StreamClient never says it stopped).
    var reconnectDialsByItself: Bool {
        guard let r = reconnect else { return false }
        if connection != nil || remoteDial != nil { return true }
        let listed = macs.contains { m in
            (m.route == .network || m.route == .direct) && !pinRefusedRows.contains(m.id)
                && DiscoveryPolicy.reconnectMatches(savedID: r.macID, bonjourName: r.bonjourName, rowMacID: m.macID,
                                                    rowName: m.name, rowCarriesTag: m.carriesTag)
        }
        if listed { return r.rowDials < DiscoveryPolicy.reconnectDials }
        guard let id = r.macID, savedMac(id) != nil else { return true }
        return r.remoteAllowed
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
