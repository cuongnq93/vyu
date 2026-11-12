import Foundation
import CoreGraphics

/// The viewer window's two styles, and when the full-window style's toolbar shows (pure;
/// `Tests/checks/viewer-chrome`).
/// - The toolbar style: the title bar and the toolbar above the picture, always there, as the window was made
///   (docs/superpowers/specs/2026-11-04-mac-viewer-in-sill-app-design.md §5).
/// - The full-window style, as FaceTime's and QuickTime Player's windows (`Sill.viewerFullWindow`, on unless
///   the person turned it off): the picture fills the window, and the title bar with its toolbar lies over the
///   picture's top only while something calls for it (`Bar`). Unlike theirs it does not come for any move of
///   the pointer: the pointer over the picture is the other Mac's, and moves all the time. It comes when the
///   pointer reaches the window's top edge, or leaves the window through it.
/// ViewerWindowController carries it out; Settings › This Mac and the Viewer menu switch it.
enum ViewerChrome {
    // MARK: The setting

    static let fullWindowKey = "Sill.viewerFullWindow"

    /// What the stored value means: on unless the person turned it off.
    static func fullWindow(stored: Bool?) -> Bool { stored ?? true }

    /// The style now. A launch argument (`-Sill.viewerFullWindow 0`) sets it for one run.
    static var isFullWindow: Bool {
        get {
            let defaults = UserDefaults.standard
            return fullWindow(stored: defaults.object(forKey: fullWindowKey) == nil ? nil : defaults.bool(forKey: fullWindowKey))
        }
        set { UserDefaults.standard.set(newValue, forKey: fullWindowKey) }
    }

    /// The switch in Settings › This Mac, and the Viewer menu's item.
    static let switchTitle = "Hide Toolbar and Title Bar"

    static func footnote(on: Bool) -> String {
        on ? "The picture fills the window. Move the pointer to the window’s top edge for the toolbar."
           : "The toolbar and the title bar stay above the picture."
    }

    /// The log's line when the window is made and at each change.
    static func logLine(fullWindow: Bool) -> String {
        fullWindow ? "Viewer: full window: the picture fills the window, the toolbar shows at its top edge."
                   : "Viewer: toolbar and title bar above the picture."
    }

    // MARK: The pointer

    /// How far from the window's top edge the pointer brings a hidden toolbar back, in points: little, since
    /// the top of a streamed Desktop is the other Mac's menu bar.
    static let revealZone: CGFloat = 6
    /// How long the toolbar stays once nothing holds it.
    static let hideDelay: TimeInterval = 1

    /// Where this Mac's pointer is, for the toolbar.
    enum Pointer: Equatable {
        /// Over the window's content, this far below its top edge.
        case inside(fromTop: CGFloat)
        /// It left the window through its top edge (to the menu bar, say).
        case above
        /// Anywhere else.
        case away
    }

    /// The pointer at `point` of the content view (`bounds`, y up).
    static func pointer(inside point: CGPoint, in bounds: CGRect) -> Pointer {
        .inside(fromTop: max(0, bounds.maxY - point.y))
    }

    /// The pointer as it leaves the content view at `point`: above when it went out through the top edge.
    static func pointer(exitedAt point: CGPoint, in bounds: CGRect) -> Pointer {
        point.y >= bounds.maxY && point.x >= bounds.minX && point.x <= bounds.maxX ? .above : .away
    }

    // MARK: The toolbar over the picture

    /// What the toolbar's showing follows.
    struct Inputs: Equatable {
        /// The full-window style is on.
        var fullWindow: Bool
        /// The window is full screen: the system hides the toolbar with the menu bar there.
        var fullScreen: Bool
        /// A session runs. Without one (connecting, a reconnect) there is no picture to cover, and Disconnect
        /// stays in reach.
        var sessionRuns: Bool
        /// A popover of the viewer's is open: it hangs from the toolbar.
        var popoverOpen: Bool
        /// The toolbar's own menu (Text Size) tracks.
        var menuOpen: Bool
        /// VoiceOver is on: a hidden toolbar is out of its reach.
        var voiceOver: Bool
        var pointer: Pointer
        /// The title bar's height with its toolbar: where the pointer is over it once it shows.
        var barHeight: CGFloat
    }

    /// Whether the title bar and its toolbar show. In the toolbar style and in full screen always (`hides`
    /// false: never Sill's to hide). In the full-window style it shows:
    /// - with no session, under a popover of the viewer's, with VoiceOver on, and while the pointer is at the
    ///   window's top edge (`revealZone`) or, once it shows, anywhere over it: for as long as that lasts;
    /// - when the pointer leaves the window through its top edge: once, for `hideDelay`;
    /// - then `hideDelay` more after the last of those, and under its own menu for as long as the menu tracks
    ///   (a menu holds a toolbar that shows, and never brings a hidden one).
    /// `update` at every change of an input and at `recheckAt`.
    struct Bar {
        private(set) var shown = true
        /// Sill hides and shows it (the full-window style, out of full screen).
        private(set) var hides = false
        /// When to `update` next though no input changed: the moment it would hide.
        var recheckAt: TimeInterval? { hideAt }
        private var hideAt: TimeInterval?
        private var last = Pointer.away

        init() {}

        mutating func update(_ i: Inputs, now: TimeInterval) {
            defer { last = i.pointer }
            hides = i.fullWindow && !i.fullScreen
            guard hides else { shown = true; hideAt = nil; return }
            var over = false
            if case .inside(let fromTop) = i.pointer { over = fromTop <= (shown ? i.barHeight : ViewerChrome.revealZone) }
            if !i.sessionRuns || i.popoverOpen || i.voiceOver || over {
                shown = true
                hideAt = nil
                return
            }
            if i.pointer == .above, last != .above {
                shown = true
                hideAt = now + ViewerChrome.hideDelay
                return
            }
            guard shown else { hideAt = nil; return }
            if i.menuOpen { hideAt = nil; return }
            guard let at = hideAt else { hideAt = now + ViewerChrome.hideDelay; return }
            if now >= at {
                shown = false
                hideAt = nil
            }
        }
    }
}
