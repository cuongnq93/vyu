import AppKit
import Combine
import SwiftUI
import StreamProtocol

/// The window a session shows in (docs/superpowers/specs/2026-11-04-mac-viewer-in-sill-app-design.md §5, §7):
/// - the picture, letterboxed, in a resizable window that can go full screen, titled "‹Mac› — ‹what streams›";
/// - its toolbar (ViewerToolbar): Windows, Apps, Desktop, Text Size, Settings, Disconnect, hidden with the menu
///   bar in full screen; their popovers;
/// - its style (ViewerChrome, `Sill.viewerFullWindow`): the title bar and toolbar above the picture, or, by
///   default, the picture filling the window, as FaceTime's, with the title bar and toolbar over its top only
///   while the pointer is at the window's top edge, a popover hangs from it or no session runs;
/// - a line over the picture while the session is gone and a reconnect runs, and the link's line while the
///   link cannot carry the quality (AwayCopy's LinkLine);
/// - while it is key, the other Mac's menus and the Viewer menu in the menu bar (MacMenusBar, ViewerMenu);
/// - its content's size, the text size (Aa) and the rate its screen shows are the viewport the other Mac sizes
///   and paces the stream to, sent again whenever one changes, as the iPad's stream screen does;
/// - closing it is the person's Disconnect.
/// Made once, with the first session, and kept. Main thread.
@MainActor
final class ViewerWindowController: NSObject, NSWindowDelegate, NSPopoverDelegate {
    let window: ViewerHostWindow
    let content: ViewerContentView
    private let client: StreamClient
    private var watching: [AnyCancellable] = []
    private var observations: [ClientPlatform.Observation] = []
    private var viewportWork: DispatchWorkItem?
    /// Set while Sill closes the window itself (the session over for good): not the person's Disconnect.
    private var closingQuietly = false
    private let capture = SystemShortcutCapture()
    private let menu = ViewerMenu()
    private let toolbar = ViewerToolbar()
    private let macMenus: MacMenusBar
    /// The popover open now, and which toolbar item it hangs from.
    private var popover: NSPopover?
    private var popoverItem: ViewerToolbar.Item?
    /// The item whose popover began to close, and when (`popoverWillClose`). A transient popover begins to close
    /// at the mouse's down outside it, and a toolbar button acts at the mouse's up: a press on the open popover's
    /// own button finds it closing, and closes it rather than opening it again (`showPopover`).
    private var closingPopover: (item: ViewerToolbar.Item, at: TimeInterval)?
    /// Menus of Sill's that track now (the menu bar's, the status item's, a context menu): the keyboard is theirs.
    private var menusTracking: Set<ObjectIdentifier> = []
    /// The full-window style's title bar and toolbar over the picture (ViewerChrome.Bar): whether they show,
    /// this Mac's pointer as the content view last reported it, whether the toolbar's own menu tracks, the
    /// rule's next look, and what the title bar's view was last told (`showTitleBar`).
    private var bar = ViewerChrome.Bar()
    private var barPointer = ViewerChrome.Pointer.away
    private var toolbarMenuOpen = false
    private var barCheck: DispatchWorkItem?
    private var titleBarShown = true
    /// Full screen, from the moment the window begins to enter it until it has left: the system hides the
    /// toolbar with the menu bar there, and Sill leaves it alone.
    private var fullScreen = false
    private var voiceOverWatch: NSKeyValueObservation?
    /// The link's line over the picture (AwayCopy.LinkLine) and its next look.
    private var linkLine = LinkLine()
    private var linkLineCheck: DispatchWorkItem?
    /// Aa: the scale the other Mac fits a streamed window to (TextScale); nil is Off, which leaves its window
    /// alone. Kept while the window is open, a reconnect or a move included (`sessionGone`, `sessionStarted`: the
    /// window stays open through them, its line over the picture), and forgotten when it closes (the person's
    /// Disconnect, or a session over for good: `windowWillClose`). The controller is made once and kept for every
    /// session, so without that a scale chosen for one Mac would go to the next one's first viewport; the next
    /// session starts at Off, as the iPad's does (its stream screen, and the screen's `@State textScale`, exist
    /// only while connected: iOSClient/ContentView.swift).
    private(set) var textScale: Double?
    /// Open from `show` until it closes, by the person or by Sill. Not `window.isVisible`, which is false
    /// while the window is minimized or Sill is hidden (⌘H): the viewer is still open then.
    private(set) var isOpen = false
    /// The person closed it (its close button, ⌘W from Sill's menu, the Viewer menu's or the toolbar's
    /// Disconnect).
    var onClosedByPerson: (() -> Void)?
    /// It closed, either way.
    var onClosed: (() -> Void)?

    /// A viewport this long after the last change: a live resize changes the size every frame, and each
    /// viewport can restart the other Mac's stream.
    private static let viewportSettle: TimeInterval = 0.2

    init(client: StreamClient) {
        self.client = client
        content = ViewerContentView(display: client.displayView)
        window = ViewerHostWindow(contentRect: NSRect(x: 0, y: 0, width: 960, height: 600),
                                  styleMask: [.titled, .closable, .miniaturizable, .resizable],
                                  backing: .buffered, defer: false)
        macMenus = MacMenusBar(client: client)
        super.init()
        window.isReleasedWhenClosed = false
        window.collectionBehavior.insert(.fullScreenPrimary)
        window.contentMinSize = NSSize(width: 320, height: 200)
        window.backgroundColor = .black
        window.contentView = content
        window.toolbar = toolbar.toolbar
        window.toolbarStyle = .unified
        window.center()
        window.setFrameAutosaveName("SillViewer")
        window.delegate = self
        ClientHost.log("Viewer: toolbar: \(ViewerToolbar.titles).")
        // After the saved frame: the style keeps the window's frame, and the picture takes what it frees.
        applyStyle(announce: true)
        content.onPointer = { [weak self] pointer in
            self?.barPointer = pointer
            self?.updateBar()
        }
        // VoiceOver turned on finds the toolbar (ViewerChrome.Bar): not at the pointer's next move.
        voiceOverWatch = NSWorkspace.shared.observe(\.isVoiceOverEnabled) { [weak self] _, _ in
            DispatchQueue.main.async { MainActor.assumeIsolated { self?.updateBar() } }
        }
        content.postsFrameChangedNotifications = true
        let center = NotificationCenter.default
        center.addObserver(self, selector: #selector(contentResized(_:)), name: NSView.frameDidChangeNotification, object: content)
        // The rate a viewport asks for follows Low Power Mode and the screen's modes (StreamClient.wantedFPS),
        // as on the iPad (StreamScreen).
        center.addObserver(self, selector: #selector(rateMayHaveChanged(_:)), name: .NSProcessInfoPowerStateDidChange, object: nil)
        center.addObserver(self, selector: #selector(rateMayHaveChanged(_:)), name: NSApplication.didChangeScreenParametersNotification, object: nil)
        // Sill's menus take the keyboard while they track (plan 3's ruling R1).
        center.addObserver(self, selector: #selector(menuBegan(_:)), name: NSMenu.didBeginTrackingNotification, object: nil)
        center.addObserver(self, selector: #selector(menuEnded(_:)), name: NSMenu.didEndTrackingNotification, object: nil)
        // This Mac going to sleep, and waking (ClientPlatform: NSWorkspace's willSleep and didWake).
        observations += ClientPlatform.observe(.wentToBackground) { [weak self] _ in
            MainActor.assumeIsolated { self?.macSleeps() }
        }
        observations += ClientPlatform.observe(.cameForward) { [weak self] _ in
            MainActor.assumeIsolated { self?.macWoke() }
        }
        // A viewport asks for the rate of this window's screen (ClientPlatform.screenMaximumFPS).
        ClientPlatform.pictureScreen = { [weak w = window] in w?.screen }
        // The other Mac's pointer while it moves it, in its cursor's shape (kind 26, kind 14).
        client.onPointerChange = { [weak content] p in content?.display.setPointer(p) }
        client.onCursorShapeChange = { [weak content] shape in content?.cursorShape = shape }
        content.cursorShape = client.cursorShape
        content.input.client = client
        content.input.keyboardLent = { [weak self] in self?.keyboardLent ?? false }
        // The title follows what streams; a turn later, since @Published says before it sets.
        Publishers.CombineLatest3(client.$macName, client.$active, client.$windows)
            .sink { [weak self] _, _, _ in DispatchQueue.main.async { MainActor.assumeIsolated { self?.updateTitle() } } }
            .store(in: &watching)
        // The viewport again for another source, whoever picked it (the Mac sizes a window as it picks it, from
        // the last viewport it has: this is for a host that restarted, or a window picked on the Mac), and for
        // a session that stops or starts being away from home (60 fps away): StreamScreen's onChange rules.
        client.$active.removeDuplicates().dropFirst()
            .sink { [weak self] _ in DispatchQueue.main.async { MainActor.assumeIsolated { self?.sendViewport() } } }
            .store(in: &watching)
        client.$remoteRoute.removeDuplicates().dropFirst()
            .sink { [weak self] _ in DispatchQueue.main.async { MainActor.assumeIsolated { self?.sendViewport() } } }
            .store(in: &watching)
        // The link's line follows the Mac's word on this connection (kind 16's `link`).
        let linkInputs: [AnyPublisher<Void, Never>] = [
            client.$settings.map { $0.host?.link }.removeDuplicates().map { _ in }.eraseToAnyPublisher(),
            client.$settings.map { $0.host?.away }.removeDuplicates().map { _ in }.eraseToAnyPublisher(),
            client.$macName.removeDuplicates().map { _ in }.eraseToAnyPublisher(),
        ]
        Publishers.MergeMany(linkInputs)
            .sink { [weak self] _ in DispatchQueue.main.async { MainActor.assumeIsolated { self?.updateLinkLine() } } }
            .store(in: &watching)
        // The other Mac's menus, built again whenever its top level changes (StreamClient's MacMenuHub calls).
        MacMenuHub.shared.onChange = { [weak self] _ in MainActor.assumeIsolated { self?.macMenus.rebuild() } }
        // The system shortcuts' tap hands its keys to the input view, as the key monitor does, but only while
        // the input view has the keyboard (`takesKeys`: not under a popover or a menu of Sill's). What it
        // leaves (an up whose down never went, a key while the keyboard is elsewhere) stays this Mac's.
        capture.onKey = { [weak content] code, down, flags, isRepeat in
            guard let input = content?.input, input.takesKeys else { return false }
            return input.key(code: code, down: down, flags: flags, isRepeat: isRepeat, tagged: false)
        }
        capture.onModifier = { [weak content] code, flags in
            guard let input = content?.input, input.takesKeys else { return false }
            return input.modifier(code: code, flags: flags, tagged: false)
        }
        capture.onLetGo = { [weak content] in content?.input.releaseAll() }
        toolbar.onPress = { [weak self] item, view in self?.toolbarPressed(item, from: view) }
        // Windows, Apps, Desktop and Settings wait for a session (ViewerToolbar.sessionRuns), from the moment it
        // comes or goes.
        toolbar.sessionRuns = client.connected
        client.$connected.removeDuplicates().dropFirst()
            .sink { [weak self] runs in
                DispatchQueue.main.async {
                    MainActor.assumeIsolated {
                        self?.toolbar.sessionRuns = runs
                        self?.updateBar()
                    }
                }
            }
            .store(in: &watching)
        toolbar.textSizeChoices = { [weak self] in self?.textSizeChoices ?? ([], 1, false) }
        toolbar.onTextScale = { [weak self] scale in self?.setTextScale(scale) }
        menu.onWindows = { [weak self] in self?.showPopover(.windows) }
        menu.onApps = { [weak self] in self?.showPopover(.apps) }
        menu.onDesktop = { [weak self] in self?.client.select(.desktop) }
        menu.textSizeChoices = { [weak self] in self?.textSizeChoices ?? ([], 1, false) }
        menu.onTextScale = { [weak self] scale in self?.setTextScale(scale) }
        menu.sessionRuns = { [weak self] in self?.client.connected ?? false }
        menu.gesturesAvailable = { [weak self] in
            guard let c = self?.client else { return false }
            return ViewerGestures.available(connected: c.connected, hostGestures: c.hostGestures)
        }
        menu.onGesture = { [weak self] item in _ = self?.client.sendGesture(ViewerGestures.gesture(for: item), fingers: 3) }
        menu.onCaptureChange = { [weak self] in self?.captureSwitched() }
        menu.onChromeChange = { [weak self] in self?.applyStyle() }
        menu.onDisconnect = { [weak self] in self?.closeAsDisconnect() }
    }

    /// The session is in (its first window list), and the window open (MacViewer opens it first, with `show`,
    /// or `showQuietly` in a test run; a minimized one stays in the Dock): no line over it, and its viewport goes.
    /// Capture System Shortcuts comes back if the window is key and the switch on (`sessionGone` stopped it).
    /// A session back from a reconnect with the window still key brings no key change, so the clipboard is
    /// looked at here: a copy made while it was gone goes now, not at the window's next key.
    func sessionStarted() {
        content.status = nil
        updateLinkLine()
        updateTitle()
        sendViewport()
        if window.isKeyWindow, SystemShortcutCapture.isOn { capture.resume() }
        if window.isKeyWindow { client.viewerBecameKey() }
    }

    /// The session is gone and a reconnect runs: the line says so over the black picture, the input view
    /// forgets what it held down, so the next session starts with nothing held, and Capture System Shortcuts
    /// stops: with nowhere to send them, ⌘Tab and the rest stay this Mac's while the reconnect runs, which can
    /// be minutes with the window still key.
    func sessionGone(_ status: String) {
        capture.stop()
        content.input.releaseAll()
        content.status = status
        updateLinkLine()
    }

    func show() {
        if isOpen {
            // Shown again while open (MacViewer.showViewer, the status menu's Show): a popover still open closes,
            // and its delegate gives the keyboard back (`popoverWillClose`). The menus that track keep their count.
            closePopover()
        } else {
            // Opening: nothing lent of an earlier opening is left (windowWillClose resets it too).
            popover = nil
            popoverItem = nil
            menusTracking.removeAll()
            opening()
        }
        isOpen = true
        window.makeKeyAndOrderFront(nil)
        window.makeFirstResponder(content.input)
        updateBar()
    }

    /// The window opens (not shown again while open): what is on this Mac's clipboard now never goes to the
    /// other Mac (StreamClient.viewerOpened). Before the window becomes key, so the look that follows comes after.
    private func opening() {
        client.viewerOpened()
        // Its title bar shows at first, whatever the rule made of a session's comings and goings while the
        // window was closed (ViewerChrome.Bar: a new one shows).
        bar = ViewerChrome.Bar()
        barPointer = .away
    }

    /// TEST ONLY (MacViewer.quiet): open, but where no one sees it: off every display, never key or in front
    /// (ViewerHostWindow.orderInOffScreen). Kept apart from `show`, whose body is Sill.app's, so a change there never
    /// brings a test run's window onto the screen. The input view is its first responder, as in `show`, but the
    /// window never becomes key, so the input view's key monitor never starts: this Mac's keys never reach a
    /// test run.
    func showQuietly() {
        if !isOpen { opening() }
        isOpen = true
        window.orderInOffScreen()
        window.makeFirstResponder(content.input)
        updateBar()
    }

    /// Closed by Sill (the session over for good), not by the person: no Disconnect.
    func closeQuietly() {
        closingQuietly = true
        window.close()
        closingQuietly = false
    }

    /// The person's Disconnect, from wherever they asked (MacViewer's, the Viewer menu's, the toolbar's): the
    /// window closes as its close button closes it, and that ends the session (`onClosedByPerson`).
    /// `performClose` would beep instead for a minimized window.
    func closeAsDisconnect() {
        guard isOpen else { return }
        window.close()
    }

    func windowDidBecomeKey(_ notification: Notification) {
        installMenuBar()
        capture.windowBecameKey(sessionRuns: client.connected)
        // This Mac's newest copy goes to the other Mac (StreamClient+MacClipboard).
        client.viewerBecameKey()
    }

    func windowDidResignKey(_ notification: Notification) {
        removeMenuBar()
        capture.stop()
    }

    /// The menu bar while the window is key (MacMenusBar, ViewerMenu): Sill | the other Mac's menus | Viewer |
    /// Window, Sill's Edit out meanwhile. Also the TEST ONLY input script's `menubar`, whose window is never key.
    func installMenuBar() {
        macMenus.install()
        menu.install()
    }

    /// The menu bar as it was, Sill's Edit back.
    func removeMenuBar() {
        menu.remove()
        macMenus.remove()
    }

    private func captureSwitched() {
        if SystemShortcutCapture.isOn, window.isKeyWindow { capture.windowBecameKey(sessionRuns: client.connected) } else { capture.stop() }
    }

    func windowWillClose(_ notification: Notification) {
        // First: what closing sets off below (a popover's close, which gives the keyboard back and looks at the
        // link's line while the window is open) finds it closed.
        isOpen = false
        viewportWork?.cancel()
        viewportWork = nil
        linkLineCheck?.cancel()
        linkLineCheck = nil
        linkLine = LinkLine()
        content.linkLine = nil
        textScale = nil
        capture.stop()
        removeMenuBar()
        closePopover()
        popover = nil
        popoverItem = nil
        menusTracking.removeAll()
        // The next opening starts with its title bar showing, as a new window does.
        toolbarMenuOpen = false
        barPointer = .away
        bar = ViewerChrome.Bar()
        barCheck?.cancel()
        barCheck = nil
        showTitleBar(true, animated: false)
        if !closingQuietly { onClosedByPerson?() }
        onClosed?()
    }

    /// In full screen the toolbar hides with the menu bar, and both come back at the screen's top edge.
    func window(_ window: NSWindow, willUseFullScreenPresentationOptions proposedOptions: NSApplication.PresentationOptions = [])
        -> NSApplication.PresentationOptions {
        proposedOptions.union([.fullScreen, .autoHideMenuBar, .autoHideToolbar])
    }

    func windowDidChangeScreen(_ notification: Notification) { scheduleViewport() }
    /// Into full screen with its title bar showing: there the system hides it with the menu bar (`fullScreen`).
    func windowWillEnterFullScreen(_ notification: Notification) {
        fullScreen = true
        updateBar()
    }
    func windowDidEnterFullScreen(_ notification: Notification) { scheduleViewport() }
    func windowDidFailToEnterFullScreen(_ window: NSWindow) { leftFullScreen() }
    func windowDidExitFullScreen(_ notification: Notification) {
        leftFullScreen()
        scheduleViewport()
    }

    /// Out of full screen the title bar is Sill's to hide again, from however the system left it.
    private func leftFullScreen() {
        fullScreen = false
        showTitleBar(true, animated: false)
        updateBar()
    }
    @objc private func contentResized(_ notification: Notification) { scheduleViewport() }
    /// Low Power Mode or a screen's mode changed (either can come off the main thread, so this is not
    /// isolated to it, and hops there).
    @objc nonisolated private func rateMayHaveChanged(_ notification: Notification) {
        DispatchQueue.main.async { [weak self] in MainActor.assumeIsolated { self?.scheduleViewport() } }
    }

    // MARK: The keyboard

    /// A popover of the viewer's is open, or a menu of Sill's tracks: the keyboard is theirs, and the input view's
    /// monitor and the system shortcuts' tap leave every key to AppKit (StreamInputView.takesKeys).
    private var keyboardLent: Bool { popover != nil || !menusTracking.isEmpty }

    @objc private func menuBegan(_ notification: Notification) {
        guard let menu = notification.object as? NSMenu else { return }
        menusTracking.insert(ObjectIdentifier(menu))
        content.input.releaseAll()
        if toolbar.owns(menu) {
            toolbarMenuOpen = true
            updateBar()
        }
    }

    @objc private func menuEnded(_ notification: Notification) {
        guard let menu = notification.object as? NSMenu else { return }
        menusTracking.remove(ObjectIdentifier(menu))
        if toolbar.owns(menu) {
            toolbarMenuOpen = false
            updateBar()
        }
    }

    // MARK: Sleep and wake

    /// This Mac goes to sleep: what the input view holds down on the other Mac comes up now (no key stays
    /// down there through the night), and the system shortcuts are this Mac's again. Nothing, and no line, with
    /// no viewer open: the controller lives on after its window closes, and nothing is held then.
    private func macSleeps() {
        guard isOpen else { return }
        capture.stop()
        content.input.releaseAll()
        ClientHost.log("Viewer: this Mac sleeps; nothing is held down on the other Mac.")
    }

    /// This Mac woke: the viewport again (its screens may have changed meanwhile), and the system shortcuts'
    /// tap if the window is key and a session runs. StreamClient makes its browser again and dials again on
    /// the same notification (its `cameForward`).
    private func macWoke() {
        scheduleViewport()
        if window.isKeyWindow, client.connected, SystemShortcutCapture.isOn { capture.resume() }
    }

    // MARK: The toolbar and its popovers

    private func toolbarPressed(_ item: ViewerToolbar.Item, from view: NSView) {
        switch item {
        case .windows, .apps, .settings: showPopover(item, from: view)
        case .desktop: client.select(.desktop)
        case .disconnect: closeAsDisconnect()
        case .textSize: break
        }
    }

    /// The popover of `item`, hung from its toolbar button, or from the top of the picture while the toolbar is
    /// hidden (full screen). The same item's popover open already closes instead. The toolbar's and the Viewer
    /// menu's way in, and the TEST ONLY input script's `menubar`.
    func showPopover(_ item: ViewerToolbar.Item, from view: NSView? = nil) {
        // Half a second at most: a press that came as this item's popover began to close is that close's.
        if popover == nil, let closing = closingPopover, closing.item == item,
           ProcessInfo.processInfo.systemUptime - closing.at < 0.5 {
            closingPopover = nil
            return
        }
        closingPopover = nil
        if popover != nil {
            let same = popoverItem == item
            closePopover()
            if same { return }
        }
        let rootView: AnyView
        switch item {
        case .windows: rootView = AnyView(ViewerWindowsView(client: client, done: { [weak self] in self?.closePopover() }))
        case .apps: rootView = AnyView(ViewerAppsView(client: client, done: { [weak self] in self?.closePopover() }))
        case .settings:
            rootView = AnyView(ViewerSettingsView(client: client, onCaptureChange: { [weak self] in self?.captureSwitched() },
                                                  onChromeChange: { [weak self] in self?.applyStyle() }))
        default: return
        }
        let p = NSPopover()
        p.behavior = .transient
        p.contentViewController = NSHostingController(rootView: rootView)
        p.delegate = self
        content.input.releaseAll()
        popover = p
        popoverItem = item
        updateLinkLine()
        // Before it is shown: in the full-window style the toolbar it hangs from comes back for it.
        updateBar()
        if let anchor = (view?.window != nil ? view : nil) ?? toolbar.view(of: item) {
            p.show(relativeTo: anchor.bounds, of: anchor, preferredEdge: .maxY)
        } else {
            p.show(relativeTo: NSRect(x: content.bounds.midX - 1, y: content.bounds.maxY - 2, width: 2, height: 2),
                   of: content, preferredEdge: .minY)
        }
    }

    /// The popover open now closes, as a choice in it closes it (its delegate gives the keyboard back). Sill's
    /// own close: no press that follows is taken for it (`closingPopover`).
    func closePopover() {
        popover?.close()
        closingPopover = nil
    }

    /// The popover begins to close (by a choice in it, a click outside, Esc, its button again, the window shown
    /// again): the input view has the keyboard again now (R1), not once the close's animation is over
    /// (`popoverDidClose`, about 0.2 s on), when a key typed meanwhile would have gone to Sill's own menus (⌘W
    /// closing the viewer, ⌘Q quitting Sill).
    func popoverWillClose(_ notification: Notification) {
        guard let closing = notification.object as? NSPopover, closing === popover else { return }
        closingPopover = popoverItem.map { ($0, ProcessInfo.processInfo.systemUptime) }
        popover = nil
        popoverItem = nil
        if isOpen { window.makeFirstResponder(content.input) }
        updateLinkLine()
        updateBar()
    }

    /// The popover is gone. What it lent went back as it began to close (`popoverWillClose`), so this finds
    /// nothing to do, unless AppKit closed one without saying it would.
    func popoverDidClose(_ notification: Notification) {
        guard let closed = notification.object as? NSPopover, closed === popover else { return }
        popover = nil
        popoverItem = nil
        if isOpen { window.makeFirstResponder(content.input) }
        updateLinkLine()
        updateBar()
    }

    // MARK: The window's style

    /// The style the setting says now (ViewerChrome.isFullWindow), at once, the window open or not: the picture
    /// reaches under the title bar or stops below it. The window keeps its frame (AppKit keeps the content's
    /// size instead, measured 2026-11-12: 52 pt taller or shorter at each change), so the picture takes what
    /// the title bar frees, and its viewport follows by the content view's frame change. One line at a change,
    /// and when the window is made (`announce`).
    func applyStyle(announce: Bool = false) {
        let full = ViewerChrome.isFullWindow
        let changes = full != window.styleMask.contains(.fullSizeContentView)
        if changes {
            let frame = window.frame
            if full { window.styleMask.insert(.fullSizeContentView) } else { window.styleMask.remove(.fullSizeContentView) }
            if !window.styleMask.contains(.fullScreen) { window.setFrame(frame, display: true) }
        }
        if changes || announce { ClientHost.log(ViewerChrome.logLine(fullWindow: full)) }
        updateBar()
    }

    /// The title bar's view with the toolbar in it: the close button's ancestor right under the window's
    /// frame view. Found by where it is, not by its class; nil if AppKit ever arranges them otherwise, and
    /// then the title bar stays as AppKit shows it.
    private var titleBar: NSView? {
        guard let frame = window.contentView?.superview else { return nil }
        var view = window.standardWindowButton(.closeButton)?.superview
        while let v = view, let parent = v.superview, parent !== frame { view = parent }
        return view?.superview === frame ? view : nil
    }

    /// The rule's look (ViewerChrome.Bar), at every change of what it follows and at the moment it would
    /// hide the title bar.
    private func updateBar() {
        let height = titleBar?.frame.height ?? 0
        bar.update(ViewerChrome.Inputs(fullWindow: window.styleMask.contains(.fullSizeContentView),
                                       fullScreen: fullScreen || window.styleMask.contains(.fullScreen),
                                       sessionRuns: client.connected, popoverOpen: popover != nil,
                                       menuOpen: toolbarMenuOpen, voiceOver: NSWorkspace.shared.isVoiceOverEnabled,
                                       pointer: barPointer, barHeight: height),
                   now: ProcessInfo.processInfo.systemUptime)
        showTitleBar(bar.shown, animated: isOpen)
        // The link's line clears a title bar that lies over the picture.
        content.topInset = bar.hides && bar.shown ? height : 0
        barCheck?.cancel()
        barCheck = nil
        guard let at = bar.recheckAt else { return }
        let work = DispatchWorkItem { [weak self] in MainActor.assumeIsolated { self?.updateBar() } }
        barCheck = work
        DispatchQueue.main.asyncAfter(deadline: .now() + max(0.01, at - ProcessInfo.processInfo.systemUptime), execute: work)
    }

    /// The title bar with its toolbar, there or gone. Gone is hidden, not only clear: a hidden view takes no
    /// click, so a press at the picture's top is the other Mac's (measured 2026-11-12: at alpha 0 the title bar
    /// still takes it, hidden the content view does).
    private func showTitleBar(_ shown: Bool, animated: Bool) {
        guard let titleBar else { return }
        guard shown != titleBarShown || !animated else { return }
        titleBarShown = shown
        if shown { titleBar.isHidden = false }
        guard animated else {
            titleBar.alphaValue = shown ? 1 : 0
            titleBar.isHidden = !shown
            return
        }
        NSAnimationContext.runAnimationGroup({ context in
            context.duration = shown ? 0.12 : 0.25
            titleBar.animator().alphaValue = shown ? 1 : 0
        }, completionHandler: { [weak self] in
            MainActor.assumeIsolated { self?.titleBarFaded() }
        })
    }

    /// The style as the window has it now, for the log (the TEST ONLY input script's `chrome`): "style: full
    /// window; window 960×652, content 960×652; title bar 52 pt, hidden; a press 10 pt under the top edge
    /// lands on the picture".
    var styleReport: String {
        let full = window.styleMask.contains(.fullSizeContentView)
        let size = { (s: NSSize) in "\(Int(s.width))×\(Int(s.height))" }
        var parts = ["style: \(full ? "full window" : "toolbar")", "window \(size(window.frame.size)), content \(size(content.frame.size))"]
        if let titleBar {
            parts.append("title bar \(Int(titleBar.frame.height)) pt, \(titleBar.isHidden ? "hidden" : "shown")")
        } else {
            parts.append("title bar not found")
        }
        if let frame = window.contentView?.superview {
            let hit = frame.hitTest(NSPoint(x: frame.bounds.midX, y: frame.bounds.maxY - 10))
            parts.append("a press 10 pt under the top edge lands on \(hit === content.input ? "the picture" : "the title bar")")
        }
        return parts.joined(separator: "; ")
    }

    /// A fade is over: a title bar that is still to be gone takes no click from here on.
    private func titleBarFaded() {
        guard !titleBarShown, let titleBar else { return }
        titleBar.isHidden = true
    }

    // MARK: Text Size

    /// Text Size's menus as they open: Off where TextScale offers it (not for a window on the other Mac's
    /// virtual display), the scale in use, and whether Aa works now (only while a window streams).
    var textSizeChoices: (detents: [Double], position: Double, selectable: Bool) {
        let offered = client.textScaleOffersOff
        return (TextScale.detents(offered: offered), TextScale.position(of: textScale, offered: offered), client.textScaleSelectable)
    }

    /// A Text Size picked (the toolbar's, the Viewer menu's): the viewport carries it now.
    func setTextScale(_ scale: Double?) {
        textScale = scale
        sendViewport()
    }

    // MARK: The viewport

    private func scheduleViewport() {
        viewportWork?.cancel()
        let work = DispatchWorkItem { [weak self] in MainActor.assumeIsolated { self?.sendViewport() } }
        viewportWork = work
        DispatchQueue.main.asyncAfter(deadline: .now() + Self.viewportSettle, execute: work)
    }

    /// The content's size in points, Aa's scale (nil: Off), and the rate this window's screen shows, 60 away
    /// from home or in Low Power Mode (StreamClient.wantedFPS).
    private func sendViewport() {
        viewportWork?.cancel()
        viewportWork = nil
        guard isOpen, client.connected else { return }
        let size = content.bounds.size
        guard size.width > 0, size.height > 0 else { return }
        let fps = StreamClient.wantedFPS(remote: client.awayCapsFrameRate)
        client.sendViewport(Viewport(width: Double(size.width), height: Double(size.height), scale: textScale, fps: fps))
        ClientHost.log("Viewer: viewport \(Int(size.width))×\(Int(size.height)) pt, scale \(textScale.map { TextScale.title(at: $0) } ?? "off"), \(fps) fps.")
    }

    // MARK: The link's line

    /// The link's line (AwayCopy.streamLine, LinkLine): over the picture while the Mac says the link cannot
    /// carry the quality, nothing open over the picture and no session line in its place; 2 s more once it
    /// clears; spoken once a spell. Nothing while the window is closed: windowWillClose cleared the line, its
    /// timer and its state, and the session's publishers and a popover's close still call here after.
    private func updateLinkLine() {
        guard isOpen else { return }
        let host = client.settings.host
        let report = AwayCopy.streamLine(link: host?.link, away: host?.away, mac: client.macName.isEmpty ? "the Mac" : client.macName)
        let allowed = popover == nil && content.status == nil
        if let words = linkLine.update(report: report, allowed: allowed, now: ProcessInfo.processInfo.systemUptime) {
            ClientPlatform.announce(words)
        }
        content.linkLine = linkLine.visible ? linkLine.text : nil
        linkLineCheck?.cancel()
        linkLineCheck = nil
        guard let at = linkLine.recheckAt else { return }
        let work = DispatchWorkItem { [weak self] in MainActor.assumeIsolated { self?.updateLinkLine() } }
        linkLineCheck = work
        DispatchQueue.main.asyncAfter(deadline: .now() + max(0.01, at - ProcessInfo.processInfo.systemUptime), execute: work)
    }

    /// "Mac mini — Safari", "Mac mini — Desktop", or the Mac's name alone while nothing streams.
    private func updateTitle() {
        let mac = client.macName.isEmpty ? client.hostName : client.macName
        switch client.active {
        case .none:
            window.title = mac
        case .desktop:
            window.title = "\(mac) — Desktop"
        case .window(let id):
            window.title = client.windows.first { $0.id == id }.map { "\(mac) — \($0.appName)" } ?? mac
        }
        // A guest's session (spec §6.5): said under the title, as the Mac's own words for it.
        window.subtitle = client.isGuestSession ? PasswordCopy.guestSession : ""
    }
}

/// The window's content: the display view (layer-hosting, so its siblings go over it, never in it), the input
/// view over it, the session's line in the middle and the link's line at the top.
final class ViewerContentView: NSView {
    let display: HEVCDisplayView
    let input = StreamInputView()
    private let label = ClickThroughLabel(wrappingLabelWithString: "")
    private let linkLabel = ClickThroughLabel(labelWithString: "")

    /// The line over the picture; nil hides it.
    var status: String? {
        didSet {
            label.stringValue = status ?? ""
            label.isHidden = status == nil
            needsLayout = true
        }
    }

    /// The link's line (LinkLine); nil hides it.
    var linkLine: String? {
        didSet {
            linkLabel.stringValue = linkLine ?? ""
            linkLabel.isHidden = linkLine == nil
            needsLayout = true
        }
    }

    /// The other Mac's cursor: the sprite's shape, and this Mac's own cursor's over the picture.
    var cursorShape: StreamClient.CursorShape? {
        didSet { display.setCursorShape(cursorShape); input.cursorShape = cursorShape }
    }

    /// How much of the top the window's title bar covers now (the full-window style, while it shows; else 0):
    /// the link's line goes under it.
    var topInset: CGFloat = 0 {
        didSet { if topInset != oldValue { needsLayout = true } }
    }

    /// This Mac's pointer over the window's content, and as it leaves (ViewerChrome.Pointer): what the
    /// full-window style's title bar follows. Whether Sill is active or not, as the window's own buttons.
    var onPointer: ((ViewerChrome.Pointer) -> Void)?
    private var pointerArea: NSTrackingArea?

    override func updateTrackingAreas() {
        super.updateTrackingAreas()
        if let pointerArea { removeTrackingArea(pointerArea) }
        let area = NSTrackingArea(rect: .zero, options: [.mouseMoved, .mouseEnteredAndExited, .activeAlways, .inVisibleRect], owner: self)
        addTrackingArea(area)
        pointerArea = area
    }

    override func mouseEntered(with event: NSEvent) { onPointer?(ViewerChrome.pointer(inside: convert(event.locationInWindow, from: nil), in: bounds)) }
    override func mouseMoved(with event: NSEvent) { onPointer?(ViewerChrome.pointer(inside: convert(event.locationInWindow, from: nil), in: bounds)) }
    override func mouseExited(with event: NSEvent) { onPointer?(ViewerChrome.pointer(exitedAt: convert(event.locationInWindow, from: nil), in: bounds)) }
    /// No press on the content drags the window (StreamInputView's rule, for the black around the picture too).
    override var mouseDownCanMoveWindow: Bool { false }

    init(display: HEVCDisplayView) {
        self.display = display
        super.init(frame: .zero)
        wantsLayer = true
        layer?.backgroundColor = NSColor.black.cgColor
        addSubview(display)
        input.display = display
        addSubview(input)
        label.textColor = .white
        label.alignment = .center
        label.font = .systemFont(ofSize: 15)
        label.drawsBackground = true
        label.backgroundColor = NSColor.black.withAlphaComponent(0.6)
        label.isHidden = true
        addSubview(label)
        linkLabel.textColor = .white
        linkLabel.alignment = .center
        linkLabel.font = .systemFont(ofSize: 12, weight: .medium)
        linkLabel.drawsBackground = true
        linkLabel.backgroundColor = NSColor.black.withAlphaComponent(0.6)
        linkLabel.isHidden = true
        addSubview(linkLabel)
    }

    required init?(coder: NSCoder) { fatalError() }

    override func layout() {
        super.layout()
        display.frame = bounds
        input.frame = bounds
        let width = max(min(bounds.width - 40, 520), 100)
        label.preferredMaxLayoutWidth = width
        let height = label.sizeThatFits(NSSize(width: width, height: .greatestFiniteMagnitude)).height
        label.frame = NSRect(x: bounds.midX - width / 2, y: bounds.midY - height / 2, width: width, height: height)
        let link = linkLabel.sizeThatFits(NSSize(width: bounds.width - 40, height: 40))
        let linkWidth = min(link.width + 16, bounds.width - 20)
        linkLabel.frame = NSRect(x: bounds.midX - linkWidth / 2, y: bounds.maxY - topInset - link.height - 12, width: linkWidth, height: link.height)
    }
}

/// A label over the picture that lets every click through to the input view under it (so to the other Mac).
final class ClickThroughLabel: NSTextField {
    override func hitTest(_ point: NSPoint) -> NSView? { nil }
}
