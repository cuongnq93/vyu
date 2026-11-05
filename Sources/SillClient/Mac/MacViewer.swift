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
    private var connectWindow: NSWindow?
    private var viewer: ViewerWindowController?
    private var watching: [AnyCancellable] = []
    /// TEST ONLY: windows the launch arguments open never take this Mac's front (`becomeRegular`).
    var quiet = false

    /// Connect to Another Mac…: the connect window, the client made on its first opening.
    package func showConnectWindow() {
        let c = makeClientIfNeeded()
        let window = connectWindow ?? makeConnectWindow(c)
        connectWindow = window
        becomeRegular()
        window.makeKeyAndOrderFront(nil)
    }

    /// Show, from the status menu while a Mac is viewed: its window forward (the connect window when it has none).
    package func showViewer() {
        guard let viewer, viewer.window.isVisible || client?.connected == true else { showConnectWindow(); return }
        becomeRegular()
        viewer.show()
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
        becomeRegular()
        v.sessionStarted()
        state = .viewing(Self.name(of: c))
        ClientHost.log("Viewer: viewing \(Self.name(of: c)).")
    }

    /// A new line while no session runs: a reconnect that gave up closes the viewer (`sessionGone`).
    private func statusChanged() {
        guard let c = client, !c.connected else { return }
        sessionGone()
    }

    /// No session. While a reconnect runs the viewer window stays, its line over the black picture; once
    /// none does, it closes and the connect window says why.
    private func sessionGone() {
        guard let c = client else { return }
        if let v = viewer, v.window.isVisible, c.reconnect != nil {
            v.sessionGone(c.status)
            state = .viewing(Self.name(of: c))
            return
        }
        state = .idle
        if let v = viewer, v.window.isVisible {
            v.closeQuietly()
            showConnectWindow()
        }
    }

    private func pictureCame(_ size: CGSize) {
        ClientHost.log("Viewer: picture \(Int(size.width))×\(Int(size.height)) px.")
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

    private func makeConnectWindow(_ c: StreamClient) -> NSWindow {
        let view = ConnectView(client: c, ownName: { ClientHost.facts.serviceName() })
        let window = NSWindow(contentViewController: NSHostingController(rootView: view))
        window.title = "Connect to a Mac"
        window.styleMask = [.titled, .closable, .miniaturizable, .resizable]
        window.isReleasedWhenClosed = false
        window.center()
        window.setFrameAutosaveName("SillConnect")
        window.delegate = self
        return window
    }

    /// The viewer's windows, open or not.
    private var windows: [NSWindow] { [connectWindow, viewer?.window].compactMap { $0 } }

    /// A window of the viewer opens: Sill becomes a regular app, in front (the spec's §4.5). Only from a
    /// menu item's action, a window's delegate or the session's change: never from a modal loop's Task
    /// (AppDelegate's modal-loop rule; activation runs none).
    private func becomeRegular() {
        if NSApp.activationPolicy() != .regular { NSApp.setActivationPolicy(.regular) }
        if !quiet { NSApp.activate() }
    }

    /// After a window closed: with none of the viewer's open, the menu bar app again.
    private func becomeAccessoryIfDone() {
        guard !windows.contains(where: \.isVisible) else { return }
        if NSApp.activationPolicy() != .accessory { NSApp.setActivationPolicy(.accessory) }
    }

    package func windowWillClose(_ notification: Notification) {
        // The closing window still counts as visible during this call.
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
