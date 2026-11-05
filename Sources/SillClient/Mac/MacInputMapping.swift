import CoreGraphics
import Foundation
import StreamProtocol

/// What this Mac's mouse, trackpad and keys become on the wire (kind 8), apart from AppKit so it is
/// checked on its own (Tests/checks/mac-input). The viewer's input view (plan 2) hands it NSEvent's
/// numbers, in its own coordinates with y down (a flipped view). Positions are fractions of the frame,
/// as the wire has them (Input.swift).
enum MacInputMapping {
    /// Where `resizeAspect` draws a `video`-sized frame inside `bounds`: centred, as large as fits, as
    /// HEVCSampleFeed's layer draws it. Zero while the frame's size is unknown.
    static func pictureRect(in bounds: CGRect, video: CGSize) -> CGRect {
        guard video.width > 0, video.height > 0, bounds.width > 0, bounds.height > 0 else { return .zero }
        let scale = min(bounds.width / video.width, bounds.height / video.height)
        let size = CGSize(width: video.width * scale, height: video.height * scale)
        return CGRect(x: bounds.midX - size.width / 2, y: bounds.midY - size.height / 2,
                      width: size.width, height: size.height)
    }

    /// `point` as a fraction of the frame, 0 ≤ x, y < 1, or nil off the picture: a black bar, or past its
    /// far edges, which are the next pixel's.
    static func fraction(of point: CGPoint, in bounds: CGRect, video: CGSize) -> CGPoint? {
        let rect = pictureRect(in: bounds, video: video)
        guard rect.width > 0 else { return nil }
        let x = (point.x - rect.minX) / rect.width, y = (point.y - rect.minY) / rect.height
        guard x >= 0, x < 1, y >= 0, y < 1 else { return nil }
        return CGPoint(x: x, y: y)
    }

    /// The same, held to the picture: a drag or a release that leaves the picture lands on its edge.
    static func clampedFraction(of point: CGPoint, in bounds: CGRect, video: CGSize) -> CGPoint? {
        let rect = pictureRect(in: bounds, video: video)
        guard rect.width > 0 else { return nil }
        let below1 = 1 - 1.0 / 65_536
        let x = min(max((point.x - rect.minX) / rect.width, 0), below1)
        let y = min(max((point.y - rect.minY) / rect.height, 0), below1)
        return CGPoint(x: x, y: y)
    }

    /// Whether an event came from this Mac's own host: its `eventSourceUserData` is the host's mark
    /// (ClientHostFacts.postedEventTag). It is a device's input landing here, never sent on.
    static func isOwnHostEvent(userData: Int64, tag: Int64?) -> Bool { tag != nil && userData == tag }

    /// Whether a pointer event goes, by what the input view holds down on the other Mac (HeldInput): a
    /// release only for a button whose press went; a drag (`drag`: a move while a button is down here) only
    /// while such a press holds a button there; a plain move and a press always (the caller leaves out
    /// what is off the picture). So a press on the black bar, which is never sent, sends neither its drag,
    /// which went held to the picture's edge before (plan 2's Results), nor its release.
    static func pointerGoes(_ action: PointerAction, drag: Bool, left: Bool, right: Bool) -> Bool {
        switch action {
        case .leftUp: return left
        case .rightUp: return right
        case .move: return !drag || left || right
        case .leftDown, .rightDown: return true
        }
    }
}

/// One scroll's events from NSEvent's two phases (the fingers' and the momentum's), so the Mac on the
/// other end sees a trackpad's gesture (rubber-banding, momentum) and a wheel's plain steps. macOS
/// makes the momentum here, so the client makes none. Deltas are the content's movement as NSEvent's
/// `scrollingDelta` gives it (natural scrolling or not, as this Mac's setting says), as fractions of the
/// picture: positive dy moves the content down, as the wire has it.
struct ScrollMapper {
    /// NSEvent.Phase, without AppKit. `.none` is an event outside that phase (a wheel has neither).
    enum Phase { case none, mayBegin, began, changed, stationary, ended, cancelled }

    /// A wheel's line, in points, for a scroll without precise deltas.
    static let lineHeight: CGFloat = 12

    private(set) var gestureOpen = false
    private(set) var momentumOpen = false

    /// The events for one NSEvent: `p` is the pointer's place (a fraction), `picture` the picture's size
    /// in points.
    mutating func events(phase: Phase, momentum: Phase, deltaX: CGFloat, deltaY: CGFloat, precise: Bool,
                         at p: CGPoint, picture: CGSize) -> [InputEvent] {
        guard picture.width > 0, picture.height > 0 else { return [] }
        let step = precise ? 1 : Self.lineHeight
        let dx = Double(deltaX * step / picture.width), dy = Double(deltaY * step / picture.height)
        let x = Double(p.x), y = Double(p.y)
        let delta: [InputEvent] = dx == 0 && dy == 0 ? [] : [.scroll(x: x, y: y, dx: dx, dy: dy)]
        var out: [InputEvent] = []
        switch (phase, momentum) {
        case (.began, _):
            out += close(at: p)
            gestureOpen = true
            out.append(.scrollGesture(.began, x: x, y: y))
            out += delta
        case (.changed, _), (.stationary, _):
            out += delta
        case (.ended, _), (.cancelled, _):
            out += delta
            if gestureOpen { gestureOpen = false; out.append(.scrollGesture(.ended, x: x, y: y)) }
        case (.mayBegin, _):
            break
        case (.none, .began):
            // Whatever is open ends first: a momentum left open, or a gesture whose end was lost.
            out += close(at: p)
            momentumOpen = true
            out.append(.scrollGesture(.momentumBegan, x: x, y: y))
            out += delta
        case (.none, .changed), (.none, .stationary):
            out += delta
        case (.none, .ended), (.none, .cancelled):
            out += delta
            if momentumOpen { momentumOpen = false; out.append(.scrollGesture(.momentumEnded, x: x, y: y)) }
        case (.none, .none), (.none, .mayBegin):
            out += delta
        }
        return out
    }

    /// Whatever is open, closed: the viewer losing the pointer or the keyboard mid-scroll.
    mutating func close(at p: CGPoint) -> [InputEvent] {
        var out: [InputEvent] = []
        if gestureOpen { gestureOpen = false; out.append(.scrollGesture(.ended, x: Double(p.x), y: Double(p.y))) }
        if momentumOpen { momentumOpen = false; out.append(.scrollGesture(.momentumEnded, x: Double(p.x), y: Double(p.y))) }
        return out
    }
}

/// What this Mac holds down on the other one, so all of it comes up when the viewer loses the keyboard
/// or the pointer (another window or app in front, the session ending): AppKit sends the view no
/// release then, and the other Mac would keep a key or a button down. Not the iOS app's ForwardedKeys,
/// which decides key or text by iOS's text system: the Mac always sends keys.
struct HeldInput {
    /// Usages down, in the order they went down, modifier keys among them.
    private(set) var keys: [UInt16] = []
    private(set) var left = false
    private(set) var right = false

    /// Notes an event as it goes out.
    mutating func note(_ event: InputEvent) {
        switch event {
        case .key(let usage, let down, _):
            keys.removeAll { $0 == usage }
            if down { keys.append(usage) }
        case .pointer(.leftDown, _, _): left = true
        case .pointer(.leftUp, _, _): left = false
        case .pointer(.rightDown, _, _): right = true
        case .pointer(.rightUp, _, _): right = false
        default: break
        }
    }

    /// Every key up, the last pressed first, then every button up at `p` (a fraction). Each key's up
    /// carries no modifiers: the other Mac lets go of a modifier key that a key no longer says (KeyStrokes).
    mutating func releaseAll(at p: CGPoint) -> [InputEvent] {
        var out: [InputEvent] = keys.reversed().map { .key(hidUsage: $0, down: false, modifiers: 0) }
        if left { out.append(.pointer(.leftUp, x: Double(p.x), y: Double(p.y))) }
        if right { out.append(.pointer(.rightUp, x: Double(p.x), y: Double(p.y))) }
        keys.removeAll(); left = false; right = false
        return out
    }
}

/// What this Mac's keys become on the wire: one rule for the viewer's key monitor and the system shortcuts'
/// tap (StreamInputView, SystemShortcutCapture), apart from AppKit. Flags are NSEvent.ModifierFlags' or
/// CGEventFlags' raw value (the same bits); the wire's modifiers are MacKeyMap.modifiers of them.
enum KeyForwarding {
    /// Caps Lock's own key: never sent as a key. The other Mac's host carries caps lock as a flag on every
    /// key (KeyStrokes), and a key 0x39 down would toggle it there.
    static let capsLockKeyCode: UInt16 = 57

    /// A key's down or up, or nil for a key that is not sent: one the host has no usage for, Caps Lock, a
    /// repeat to a Mac that repeats a held key by itself (MacKeyMap.sends).
    static func key(keyCode: UInt16, down: Bool, flags: UInt, isRepeat: Bool, hostKeyRepeat: Int?) -> InputEvent? {
        guard keyCode != capsLockKeyCode, let usage = MacKeyMap.usage(forKeyCode: keyCode) else { return nil }
        if down, !MacKeyMap.sends(isRepeat: isRepeat, hostKeyRepeat: hostKeyRepeat) { return nil }
        return .key(hidUsage: usage, down: down, modifiers: MacKeyMap.modifiers(flags))
    }

    /// A modifier key's own press or release (flagsChanged), down or up by its side's bit; nil for Caps Lock
    /// and fn (MacKeyMap.modifierKey).
    static func flagsChanged(keyCode: UInt16, flags: UInt) -> InputEvent? {
        guard let side = MacKeyMap.modifierKey(keyCode: keyCode, flags: flags) else { return nil }
        return .key(hidUsage: side.usage, down: side.down, modifiers: MacKeyMap.modifiers(flags))
    }

    private static let control: UInt = 0x4_0000, option: UInt = 0x8_0000, command: UInt = 0x10_0000

    /// ⌃⌥⌘ held together: Sill's own chord (the viewer spec's §5, §6). A key pressed with it stays this
    /// Mac's (Sill's menus); held while the system shortcuts are captured, it lets go of them.
    static func isSillChord(_ flags: UInt) -> Bool {
        flags & (control | option | command) == control | option | command
    }

    /// Whether a key's down goes to the other Mac: a press unless Sill's chord is held with it
    /// (`sillChord`), which leaves it to Sill's menus; a repeat where its press went (`pressWent`: the key
    /// is down on the other Mac, HeldInput), whatever the flags now. So ⌃⌥⌘ pressed while a key repeats
    /// takes none of its repeats from the other Mac, and a key of Sill's whose chord is let go mid-hold
    /// sends no stray press there (plan 2's Results). A key the host has no usage for counts as gone: its
    /// press was swallowed, not handed to AppKit (StreamInputView).
    static func downGoes(isRepeat: Bool, sillChord: Bool, pressWent: Bool) -> Bool {
        isRepeat ? pressWent : !sillChord
    }
}

/// The Viewer menu's gestures and a trackpad's swipe on the picture, as the wire's gestures (kind 28,
/// TrackpadGestures.Gesture; the viewer spec's §5, §6), sent with three fingers. Natural direction, as on
/// the iPad: fingers moving left are `swipeLeft`, which brings the Space on the right (the other Mac's
/// GestureChords: swipe up Mission Control, swipe down App Exposé, spread Show Desktop).
enum ViewerGestures {
    enum Item: String, CaseIterable {
        case missionControl, appExpose, showDesktop, spaceLeft, spaceRight
    }

    /// The Viewer menu's words.
    static func title(_ item: Item) -> String {
        switch item {
        case .missionControl: return "Mission Control"
        case .appExpose: return "App Exposé"
        case .showDesktop: return "Show Desktop"
        case .spaceLeft: return "Move a Space Left"
        case .spaceRight: return "Move a Space Right"
        }
    }

    /// The gesture that does `item` on the other Mac. The Space on the left is the one a swipe to the
    /// right brings.
    static func gesture(for item: Item) -> TrackpadGestures.Gesture {
        switch item {
        case .missionControl: return .swipeUp
        case .appExpose: return .swipeDown
        case .showDesktop: return .spread
        case .spaceLeft: return .swipeRight
        case .spaceRight: return .swipeLeft
        }
    }

    /// NSEvent's swipe (`swipe(with:)`, when macOS hands three fingers to the app): deltaX 1 for a swipe
    /// to the left and -1 to the right, deltaY 1 up and -1 down (NSEvent.h). The larger of the two; nil
    /// for neither.
    static func swipe(deltaX: CGFloat, deltaY: CGFloat) -> TrackpadGestures.Gesture? {
        if abs(deltaX) > abs(deltaY) { return deltaX > 0 ? .swipeLeft : .swipeRight }
        if deltaY != 0 { return deltaY > 0 ? .swipeUp : .swipeDown }
        return nil
    }

    /// Whether they work now: a session, with a Mac whose window list says it takes them
    /// (`WindowList.gestures`, StreamClient.hostGestures). Otherwise the Viewer menu shows them disabled.
    static func available(connected: Bool, hostGestures: Int?) -> Bool {
        connected && (hostGestures ?? 0) >= TrackpadGesture.generation
    }
}
