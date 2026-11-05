import AppKit
import CoreGraphics

/// Capture System Shortcuts (docs/superpowers/specs/2026-11-04-mac-viewer-in-sill-app-design.md §6; off
/// unless the person turns it on, `Sill.captureSystemShortcuts`): while the viewer's window is key and its
/// session runs, an event tap at the head of this login session's events takes every key before macOS acts on
/// it, so ⌘Tab, ⌘Space, ⌃Space, Mission Control, Launchpad and ⌃ with an arrow reach the other Mac instead of
/// this one. While the session is gone (a reconnect can take minutes) there is nowhere for them to go, and
/// they stay this Mac's (ViewerWindowController.sessionGone, `resume`).
/// - ⌃⌥⌘ held together lets go until the window is key again.
/// - What this Mac's own host posts (its tag) passes untouched.
/// - It needs Accessibility, which Sill.app holds for its host; without it nothing is taken and one line
///   says so.
/// The tap's source runs on the main run loop, so every call is on the main thread.
final class SystemShortcutCapture: @unchecked Sendable {
    static let defaultsKey = "Sill.captureSystemShortcuts"
    static var isOn: Bool {
        get { UserDefaults.standard.bool(forKey: defaultsKey) }
        set { UserDefaults.standard.set(newValue, forKey: defaultsKey) }
    }

    /// A taken key: the input view's `key`. True when the input view took it (sent it, or dropped it on
    /// purpose), so this Mac does not get it; false when it is for this Mac (an up whose down never went
    /// to the other Mac), which then passes.
    var onKey: ((_ code: UInt16, _ down: Bool, _ flags: UInt, _ isRepeat: Bool) -> Bool)?
    /// A taken modifier key: the input view's `modifier`, answering as `onKey` does.
    var onModifier: ((_ code: UInt16, _ flags: UInt) -> Bool)?
    /// ⌃⌥⌘ let go: what the other Mac holds should come up.
    var onLetGo: (() -> Void)?

    private var tap: CFMachPort?
    private var source: CFRunLoopSource?
    /// ⌃⌥⌘ since the window last became key.
    private var letGo = false
    private var refusalSaid = false

    /// The window became key, or the switch came on while it is: ⌃⌥⌘'s let-go ends, and the tap starts if
    /// a session runs (`sessionRuns`); with none, `resume` starts it once one does.
    func windowBecameKey(sessionRuns: Bool) {
        letGo = false
        if sessionRuns { start() }
    }

    /// A session came while the window is key (ViewerWindowController.sessionStarted): the tap again, unless
    /// the switch is off or ⌃⌥⌘ let go since the window became key.
    func resume() {
        start()
    }

    private func start() {
        guard tap == nil, Self.isOn, !letGo else { return }
        let mask: CGEventMask = (1 << CGEventType.keyDown.rawValue) | (1 << CGEventType.keyUp.rawValue)
            | (1 << CGEventType.flagsChanged.rawValue)
        guard let tap = CGEvent.tapCreate(tap: .cgSessionEventTap, place: .headInsertEventTap, options: .defaultTap,
                                          eventsOfInterest: mask, callback: captureCallback,
                                          userInfo: Unmanaged.passUnretained(self).toOpaque()) else {
            if !refusalSaid {
                refusalSaid = true
                ClientHost.log("Viewer: Capture System Shortcuts needs Accessibility for Sill; nothing is taken.")
            }
            return
        }
        let source = CFMachPortCreateRunLoopSource(nil, tap, 0)
        CFRunLoopAddSource(CFRunLoopGetMain(), source, .commonModes)
        CGEvent.tapEnable(tap: tap, enable: true)
        self.tap = tap
        self.source = source
        ClientHost.log("Viewer: capturing system shortcuts; ⌃⌥⌘ lets go.")
    }

    /// The window lost the keyboard, the switch went off, or the session went.
    func stop() {
        guard let tap else { return }
        CGEvent.tapEnable(tap: tap, enable: false)
        if let source { CFRunLoopRemoveSource(CFRunLoopGetMain(), source, .commonModes) }
        CFMachPortInvalidate(tap)
        self.tap = nil
        source = nil
    }

    /// One event from the tap: a key the input view takes goes to the other Mac and nil keeps it from this
    /// one; the chord, the host's own events, a key the input view leaves (an up whose down never went) and
    /// anything else pass.
    fileprivate func handle(_ type: CGEventType, _ event: CGEvent) -> Unmanaged<CGEvent>? {
        let pass = Unmanaged.passUnretained(event)
        switch type {
        case .tapDisabledByTimeout, .tapDisabledByUserInput:
            if let tap { CGEvent.tapEnable(tap: tap, enable: true) }
            return pass
        case .keyDown, .keyUp, .flagsChanged:
            break
        default:
            return pass
        }
        guard !letGo else { return pass }
        if MacInputMapping.isOwnHostEvent(userData: event.getIntegerValueField(.eventSourceUserData),
                                          tag: ClientHost.facts.postedEventTag) { return pass }
        let flags = UInt(event.flags.rawValue)
        let code = UInt16(event.getIntegerValueField(.keyboardEventKeycode))
        if KeyForwarding.isSillChord(flags) {
            letGo = true
            // Off the tap's own callback; only while the let-go stands: the window can resign and become key
            // again before this runs (`stop` from windowDidResignKey, a new tap from windowBecameKey, which
            // clears `letGo`), and that newer tap stays.
            DispatchQueue.main.async { [weak self] in
                guard let self, self.letGo else { return }
                self.stop()
            }
            onLetGo?()
            ClientHost.log("Viewer: ⌃⌥⌘: system shortcuts are this Mac’s again until the viewer is key again.")
            return pass
        }
        let took: Bool
        if type == .flagsChanged {
            took = onModifier?(code, flags) ?? false
        } else {
            took = onKey?(code, type == .keyDown, flags, event.getIntegerValueField(.keyboardEventAutorepeat) != 0) ?? false
        }
        return took ? nil : pass
    }
}

private func captureCallback(proxy: CGEventTapProxy, type: CGEventType, event: CGEvent,
                             refcon: UnsafeMutableRawPointer?) -> Unmanaged<CGEvent>? {
    guard let refcon else { return Unmanaged.passUnretained(event) }
    return Unmanaged<SystemShortcutCapture>.fromOpaque(refcon).takeUnretainedValue().handle(type, event)
}
