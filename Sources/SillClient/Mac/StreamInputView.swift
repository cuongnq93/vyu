import AppKit
import StreamProtocol

/// This Mac's mouse, trackpad and keys on the picture, to the other Mac (kind 8; docs/superpowers/specs/
/// 2026-11-04-mac-viewer-in-sill-app-design.md §6): a transparent view over the display view, in y-down
/// coordinates as MacInputMapping reads them.
/// - The pointer counts only on the picture; a drag, a release and a scroll are held to its edge.
/// - Keys go through a local monitor while this view has the key window's keyboard, so ⌘Q, ⌘W, ⌘H, ⌘M and the
///   rest reach the other Mac before Sill's menus see them, and so do their ups, which AppKit never hands a
///   view while ⌘ is down. A key pressed with ⌃⌥⌘ stays Sill's (KeyForwarding.isSillChord). A key's up goes
///   where its down went, whatever the flags when it is let go, so no key sticks on the other Mac and none
///   comes up there that never went down (`sendKey`).
/// - What this Mac's own host posted here for one of its devices (its tag) is never sent on.
/// - Everything held comes up when the window or Sill loses the keyboard, and when the session ends.
/// The entry points with plain numbers (`pointer`, `key`, `modifier`, `scroll`) are also the system
/// shortcuts' tap's (SystemShortcutCapture) and the TEST ONLY input script's. Main thread.
final class StreamInputView: NSView {
    weak var client: StreamClient?
    weak var display: HEVCDisplayView?
    /// The other Mac's cursor: this Mac's own takes its shape over the picture (kind 14).
    var cursorShape: StreamClient.CursorShape? {
        didSet {
            cursor = cursorShape.map { ViewerCursor.make(image: $0.image, hotspot: $0.hotspot, size: $0.size) }
            cursorChanged()
        }
    }
    /// Whether the keyboard is lent to something of Sill's over the picture (a popover of the viewer's, a menu
    /// that tracks; ViewerWindowController): no key is taken then (`takesKeys`).
    var keyboardLent: () -> Bool = { false }
    private var cursor: NSCursor?
    private var held = HeldInput()
    private var scroller = ScrollMapper()
    /// The pointer's last place on the picture, a fraction: where whatever is let go lands.
    private var last = CGPoint(x: 0.5, y: 0.5)
    private var keyMonitor: Any?

    override var isFlipped: Bool { true }
    override var acceptsFirstResponder: Bool { true }
    /// The click that brings the window forward is this Mac's, not the other one's.
    override func acceptsFirstMouse(for event: NSEvent?) -> Bool { false }
    /// A press on the picture is the other Mac's wherever it lands, never a drag of this window: in the
    /// full-window style (ViewerChrome) the picture reaches under the title bar.
    override var mouseDownCanMoveWindow: Bool { false }

    // MARK: The keyboard's comings and goings

    override func viewWillMove(toWindow newWindow: NSWindow?) {
        super.viewWillMove(toWindow: newWindow)
        NotificationCenter.default.removeObserver(self)
        stopKeys()
        guard let newWindow else { return }
        let center = NotificationCenter.default
        center.addObserver(self, selector: #selector(windowBecameKey(_:)), name: NSWindow.didBecomeKeyNotification, object: newWindow)
        center.addObserver(self, selector: #selector(lostKeyboard(_:)), name: NSWindow.didResignKeyNotification, object: newWindow)
        center.addObserver(self, selector: #selector(lostKeyboard(_:)), name: NSWindow.willCloseNotification, object: newWindow)
        center.addObserver(self, selector: #selector(lostKeyboard(_:)), name: NSApplication.didResignActiveNotification, object: nil)
    }

    override func becomeFirstResponder() -> Bool {
        if window?.isKeyWindow == true { startKeys() }
        return true
    }

    override func resignFirstResponder() -> Bool {
        stopKeys()
        releaseAll()
        return true
    }

    @objc private func windowBecameKey(_ notification: Notification) {
        if window?.firstResponder === self { startKeys() }
    }

    @objc private func lostKeyboard(_ notification: Notification) {
        stopKeys()
        releaseAll()
    }

    // MARK: Keys

    private func startKeys() {
        guard keyMonitor == nil else { return }
        keyMonitor = NSEvent.addLocalMonitorForEvents(matching: [.keyDown, .keyUp, .flagsChanged]) { [weak self] event in
            let taken = MainActor.assumeIsolated { self?.take(event) ?? false }
            return taken ? nil : event
        }
    }

    private func stopKeys() {
        if let keyMonitor { NSEvent.removeMonitor(keyMonitor) }
        keyMonitor = nil
    }

    /// Whether this view has the keyboard now (plan 3's ruling R1): the key window's first responder, with
    /// no popover of the viewer's open and no menu of Sill's tracking, while a session runs. The key monitor and
    /// the system shortcuts' tap take keys only then. During a reconnect there is nowhere to send a key, so ⌘W,
    /// ⌘Q, ⌘M and ⌘H are this Mac's again (what was held came up at `sessionGone`).
    var takesKeys: Bool {
        guard let window, window.isKeyWindow else { return false }
        return takesKeysWhenKey
    }

    /// `takesKeys` but for the window being key: what the input view would take were it. The TEST ONLY input
    /// script's `menubar` reads it, a test's window never being key.
    var takesKeysWhenKey: Bool {
        guard window?.firstResponder === self, client?.connected == true else { return false }
        return !keyboardLent()
    }

    /// Whether a key event goes to the other Mac, and AppKit never sees it. A press with ⌃⌥⌘ is AppKit's
    /// (Sill's menus), a repeat goes where its press went (KeyForwarding.downGoes), and an up where its
    /// down went (`key`), whatever the flags then.
    private func take(_ event: NSEvent) -> Bool {
        guard event.window === window, takesKeys else { return false }
        let flags = event.modifierFlags.rawValue
        let tagged = isTagged(event)
        switch event.type {
        case .keyDown:
            guard KeyForwarding.downGoes(isRepeat: event.isARepeat, sillChord: KeyForwarding.isSillChord(flags),
                                         pressWent: pressWent(event.keyCode)) else { return false }
            return key(code: event.keyCode, down: true, flags: flags, isRepeat: event.isARepeat, tagged: tagged)
        case .keyUp:
            return key(code: event.keyCode, down: false, flags: flags, isRepeat: false, tagged: tagged)
        default:
            return modifier(code: event.keyCode, flags: flags, tagged: tagged)
        }
    }

    /// A key's down or up (NSEvent.keyCode and the flags' raw value). False only for an up whose down this view
    /// never sent (`sendKey`), which goes back to AppKit: AppKit had that down when it was pressed with Sill's
    /// chord or before the window became key.
    @discardableResult
    func key(code: UInt16, down: Bool, flags: UInt, isRepeat: Bool, tagged: Bool) -> Bool {
        guard !tagged, let client else { return true }
        // A repeat goes where its press went, also from the system shortcuts' tap (whose ⌃⌥⌘ lets go before
        // it gets here, so the chord never counts here).
        if down, !KeyForwarding.downGoes(isRepeat: isRepeat, sillChord: false, pressWent: pressWent(code)) { return false }
        guard let e = KeyForwarding.key(keyCode: code, down: down, flags: flags, isRepeat: isRepeat, hostKeyRepeat: client.hostKeyRepeat)
        else { return down }
        return sendKey(e)
    }

    /// A modifier key's own press or release. False only for a release whose press this view never sent.
    @discardableResult
    func modifier(code: UInt16, flags: UInt, tagged: Bool) -> Bool {
        guard !tagged, let e = KeyForwarding.flagsChanged(keyCode: code, flags: flags) else { return true }
        return sendKey(e)
    }

    /// Whether `code`'s press went to the other Mac (it is held down there). A key the host has no usage for
    /// counts as gone: its press was swallowed (`key`), not handed to AppKit.
    private func pressWent(_ code: UInt16) -> Bool {
        MacKeyMap.usage(forKeyCode: code).map { held.keys.contains($0) } ?? true
    }

    /// A key's event to the other Mac, unless it is an up whose down this view never sent (HeldInput): a key
    /// pressed with Sill's chord, or one held when the window became key. That up goes nowhere (false): the
    /// other Mac never had the key down. An up whose down went out always goes, whatever the flags now.
    private func sendKey(_ e: InputEvent) -> Bool {
        if case .key(hidUsage: let usage, down: false, modifiers: _) = e, !held.keys.contains(usage) { return false }
        send(e)
        return true
    }

    // MARK: The pointer

    override func updateTrackingAreas() {
        super.updateTrackingAreas()
        for area in trackingAreas { removeTrackingArea(area) }
        addTrackingArea(NSTrackingArea(rect: .zero, options: [.mouseMoved, .mouseEnteredAndExited, .activeInKeyWindow, .inVisibleRect],
                                       owner: self))
    }

    override func mouseExited(with event: NSEvent) { NSCursor.arrow.set() }
    override func mouseMoved(with event: NSEvent) {
        // Under the title bar while it lies over the picture (the full-window style, ViewerChrome), the
        // pointer is this Mac's: a tracking area reports moves whatever is in front of its view.
        guard isUnderPointer(at: event.locationInWindow) else { NSCursor.arrow.set(); return }
        pointer(.move, event, toPicture: false)
    }
    override func mouseDragged(with event: NSEvent) { pointer(.move, event, toPicture: true) }
    override func rightMouseDragged(with event: NSEvent) { pointer(.move, event, toPicture: true) }
    override func mouseDown(with event: NSEvent) {
        window?.makeFirstResponder(self)
        pointer(.leftDown, event, toPicture: false)
    }
    override func mouseUp(with event: NSEvent) { pointer(.leftUp, event, toPicture: true) }
    override func rightMouseDown(with event: NSEvent) { pointer(.rightDown, event, toPicture: false) }
    override func rightMouseUp(with event: NSEvent) { pointer(.rightUp, event, toPicture: true) }
    /// The wire has no middle button (the spec's §1): nothing goes.
    override func otherMouseDown(with event: NSEvent) {}
    override func otherMouseUp(with event: NSEvent) {}

    private func pointer(_ action: PointerAction, _ event: NSEvent, toPicture: Bool) {
        pointer(action, at: convert(event.locationInWindow, from: nil), toPicture: toPicture, tagged: isTagged(event))
    }

    /// One pointer event at a point of this view: on the picture, or (`toPicture`: a drag, a release) held to
    /// its edge.
    func pointer(_ action: PointerAction, at point: CGPoint, toPicture: Bool, tagged: Bool) {
        guard !tagged, let video = display?.videoSize else { return }
        let f = toPicture ? MacInputMapping.clampedFraction(of: point, in: bounds, video: video)
                          : MacInputMapping.fraction(of: point, in: bounds, video: video)
        if action == .move, !toPicture { (f != nil ? (cursor ?? .arrow) : .arrow).set() }
        // A drag or a release whose press this view never sent (the click that made the window key, a press on
        // the black bar) goes nowhere (MacInputMapping.pointerGoes).
        guard let f, MacInputMapping.pointerGoes(action, drag: toPicture, left: held.left, right: held.right) else { return }
        last = f
        send(.pointer(action, x: Double(f.x), y: Double(f.y)))
    }

    /// The other Mac's cursor changed: this Mac's takes its shape at once while the pointer is over the
    /// picture of the key window, not at the next move.
    private func cursorChanged() {
        guard let window, window.isKeyWindow, let video = display?.videoSize else { return }
        let p = convert(window.mouseLocationOutsideOfEventStream, from: nil)
        guard bounds.contains(p), isUnderPointer(at: window.mouseLocationOutsideOfEventStream),
              MacInputMapping.fraction(of: p, in: bounds, video: video) != nil else { return }
        (cursor ?? .arrow).set()
    }

    /// Whether this view is what a click at `point` (the window's coordinates) would land on: not while
    /// something of the window's own lies over it there (its title bar and toolbar, in the full-window style).
    private func isUnderPointer(at point: NSPoint) -> Bool {
        guard let frame = window?.contentView?.superview else { return true }
        return frame.hitTest(point) === self
    }

    // MARK: Gestures

    /// Three fingers swiped, when macOS hands the swipe to the app (only with Trackpad settings' "Swipe
    /// between pages" on three fingers; the Viewer menu is the sure way): the matching gesture to the other
    /// Mac (ViewerGestures.swipe, kind 28).
    override func swipe(with event: NSEvent) {
        // Only what the picture owns: not while the keyboard is lent (a popover, Sill's menu), not over the
        // black bar, not before there is a picture.
        guard !isTagged(event), takesKeys, let video = display?.videoSize,
              MacInputMapping.fraction(of: convert(event.locationInWindow, from: nil), in: bounds, video: video) != nil
        else { return }
        swipe(deltaX: event.deltaX, deltaY: event.deltaY)
    }

    /// A swipe's deltas as NSEvent gives them (the entry point of `swipe(with:)` and the input script's).
    func swipe(deltaX: CGFloat, deltaY: CGFloat) {
        guard let g = ViewerGestures.swipe(deltaX: deltaX, deltaY: deltaY) else { return }
        _ = client?.sendGesture(g, fingers: 3)
    }

    // MARK: Scrolling

    override func scrollWheel(with event: NSEvent) {
        scroll(phase: Self.phase(event.phase), momentum: Self.phase(event.momentumPhase),
               dx: event.scrollingDeltaX, dy: event.scrollingDeltaY, precise: event.hasPreciseScrollingDeltas,
               at: convert(event.locationInWindow, from: nil), tagged: isTagged(event))
    }

    /// One scroll event (ScrollMapper), at a point of this view held to the picture, so a gesture that began
    /// on it ends on it.
    func scroll(phase: ScrollMapper.Phase, momentum: ScrollMapper.Phase, dx: CGFloat, dy: CGFloat, precise: Bool,
                at point: CGPoint, tagged: Bool) {
        guard !tagged, let video = display?.videoSize,
              let f = MacInputMapping.clampedFraction(of: point, in: bounds, video: video) else { return }
        let picture = MacInputMapping.pictureRect(in: bounds, video: video).size
        for e in scroller.events(phase: phase, momentum: momentum, deltaX: dx, deltaY: dy, precise: precise, at: f, picture: picture) {
            send(e)
        }
    }

    static func phase(_ p: NSEvent.Phase) -> ScrollMapper.Phase {
        if p.contains(.began) { return .began }
        if p.contains(.changed) { return .changed }
        if p.contains(.stationary) { return .stationary }
        if p.contains(.ended) { return .ended }
        if p.contains(.cancelled) { return .cancelled }
        if p.contains(.mayBegin) { return .mayBegin }
        return .none
    }

    // MARK: Sending

    /// Everything this view holds down on the other Mac comes up, and a scroll still open ends.
    func releaseAll() {
        for e in held.releaseAll(at: last) + scroller.close(at: last) { client?.sendInput(e) }
    }

    private func send(_ e: InputEvent) {
        held.note(e)
        client?.sendInput(e)
    }

    private func isTagged(_ event: NSEvent) -> Bool {
        MacInputMapping.isOwnHostEvent(userData: event.cgEvent?.getIntegerValueField(.eventSourceUserData) ?? 0,
                                       tag: ClientHost.facts.postedEventTag)
    }
}
