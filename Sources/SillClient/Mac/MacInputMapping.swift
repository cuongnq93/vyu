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
            if momentumOpen { out.append(.scrollGesture(.momentumEnded, x: x, y: y)) }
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
