import AppKit
import Foundation
import StreamProtocol

/// A note under the iPad's Paste (iOSClient/StreamClient+Clipboard.swift). StreamClient.swift keeps one
/// (`clipboardNote`); the Mac has no Paste and sets none.
struct ClipboardNote: Equatable {
    var text: String
    var spoken: String
    var warning: Bool
    var at: TimeInterval
}

/// A Paste waiting for its receipt (the iPad's). StreamClient.swift keeps one (`clipboardReceipt`); the Mac
/// sends no Paste and waits for none.
struct ClipboardReceipt: Equatable {
    let nonce: Data
    let changeCount: Int
    var late = false
}

/// The pasteboard the viewer shares (plan 3's ruling R7): this Mac's clipboard (`NSPasteboard.general`) only
/// where Sill.app's own run says so (ClientHost.facts.realPasteboard); anywhere else, the bare SillMenuBar
/// binary and the loopback test among them, a named test pasteboard, `-SillViewerPasteboard NAME` (a name under
/// me.saffer.sill.test.), by default me.saffer.sill.test.viewer, so no test ever reads or writes the person's
/// clipboard, nor asks macOS's paste privacy about it. The safe board is the default: a client made before
/// SillMenuBar set the facts would get a test board, never the person's.
///
/// Every call to the board, each read and each write, runs on one serial queue of its own, in the order made,
/// as the host's `Board` does (HostClipboard): an app that gives its text only when asked and is busy or hung
/// never holds the main thread, which in Sill.app also runs the host and every device's input
/// (docs/clipboard-plan.md, "a slow read never holds up input"), and a write is in before any look made after
/// it. What a call finds comes back on the main queue. `access` alone is asked on the main thread (below).
final class MacBoard {
    static let shared = MacBoard()
    static let testPrefix = "me.saffer.sill.test."
    /// Touched on `queue` alone.
    private let board: NSPasteboard
    /// A named test pasteboard: the bare binary's.
    let isTest: Bool
    private static let queue = DispatchQueue(label: "sill.viewer.clipboard.board", qos: .userInitiated)
    /// On `queue`: the change count as the viewer last opened (`takeAsSeen`), which no look sends, even one that
    /// runs before the main thread has taken that count as handled.
    private var openedAt: Int?

    private init() {
        if ClientHost.facts.realPasteboard {
            board = .general
            isTest = false
        } else {
            let asked = UserDefaults.standard.string(forKey: "SillViewerPasteboard") ?? ""
            let name = asked.hasPrefix(Self.testPrefix) ? asked : Self.testPrefix + "viewer"
            board = NSPasteboard(name: NSPasteboard.Name(name))
            isTest = true
        }
    }

    /// Whether macOS lets Sill read this Mac's clipboard without asking (ClientHostFacts.pasteboardAccess, the
    /// host's MacClipboard.access); a test pasteboard is always read, as a synthetic host's is. On the main
    /// thread, where the Settings popover asks it too: it reads the pasteboard's `accessBehavior` alone, which
    /// reads nothing of the clipboard and never brings macOS's alert.
    func access() -> ClipboardPolicy.MacAccess { isTest ? .allowed : ClientHost.facts.pasteboardAccess() }

    /// The viewer opened: the change count now, which no look sends; `then` gets it on the main queue, to take
    /// it as handled. The count alone is read, which says nothing of what is on the clipboard.
    func takeAsSeen(then: @escaping (_ changeCount: Int) -> Void) {
        Self.queue.async {
            let count = self.board.changeCount
            self.openedAt = count
            DispatchQueue.main.async { then(count) }
        }
    }

    /// What one look found: the board's change count, and ClipboardPolicy's decision with the text it read;
    /// no decision when the count was one already handled, and then nothing of the board was read but the count.
    struct Look {
        let count: Int
        let found: (decision: ClipboardPolicy.HostDecision, text: String?)?
    }

    /// One look on the queue: the change count, then, for a count not `handled` (nor the one there as the viewer
    /// opened), ClipboardPolicy's decision as
    /// the host makes it (ClipboardPolicy.hostDecides: the items' types before any data, the marker and the text
    /// only when it needs them). `then` gets it on the main queue.
    func look(handled: Int?, launchID: String, then: @escaping (Look) -> Void) {
        Self.queue.async {
            let count = self.board.changeCount
            var found: (decision: ClipboardPolicy.HostDecision, text: String?)?
            if count != handled, count != self.openedAt {
                var text: String?
                let types = (self.board.pasteboardItems ?? []).flatMap { $0.types.map(\.rawValue) }
                let own = NSPasteboard.PasteboardType(ClipboardPolicy.ownType)
                let decision = ClipboardPolicy.hostDecides(types: types, changeCount: count, ownChangeCount: nil,
                                                           launchID: launchID,
                                                           ownMarker: { self.board.string(forType: own) },
                                                           text: { text = self.board.string(forType: .string); return text })
                found = (decision, text)
            }
            DispatchQueue.main.async { then(Look(count: count, found: found)) }
        }
    }

    /// Text from the other Mac, for this Mac only (`.currentHostOnly`: Universal Clipboard does not carry it on
    /// to the person's iPhone, as the host's own writes do not), marked with this launch's marker
    /// (ClipboardPolicy.ownType, the host's launch ID), so this Mac's host never passes it to its devices and
    /// the viewer never sends it back. On the queue: `take` says, from the board's change count before it,
    /// which text goes in (ClipboardPolicy.deviceWrites), or none; `then` gets that text and the count after it
    /// on the main queue.
    func write(taking take: @escaping (_ changeCount: Int) -> String?, marker: String,
               then: @escaping (_ text: String, _ changeCount: Int) -> Void) {
        Self.queue.async {
            guard let text = take(self.board.changeCount) else { return }
            self.board.prepareForNewContents(with: .currentHostOnly)
            let item = NSPasteboardItem()
            item.setString(text, forType: .string)
            item.setString(marker, forType: NSPasteboard.PasteboardType(ClipboardPolicy.ownType))
            self.board.writeObjects([item])
            let count = self.board.changeCount
            DispatchQueue.main.async { then(text, count) }
        }
    }

    /// TEST ONLY (the viewer's input script's `copy`): text copied as another app copies it, unmarked; only
    /// ever on a test pasteboard. On the queue, so a look asked for after it finds it.
    func copyAsAnotherApp(_ text: String) {
        guard isTest else { return }
        Self.queue.async {
            self.board.clearContents()
            self.board.setString(text, forType: .string)
        }
    }
}

// The clipboard, Sill.app's client side (kind 32; docs/superpowers/specs/2026-11-04-mac-viewer-in-sill-app-
// design.md §7), on ClipboardPolicy's rules as the iPad's (iOSClient/StreamClient+Clipboard.swift) and the
// host's (HostClipboard):
// - the subscription: once the other Mac's window list says it shares its clipboard and this Mac's switch,
//   Share Clipboard (`Sill.shareClipboard`, on unless turned off; the Settings popover), is on; again on a
//   move's new connection; `stop` when the switch goes off;
// - the other Mac's text: written to this Mac's board, marked (MacBoard.write), its change count the one last
//   handled;
// - this Mac's text: read only when the viewer's window becomes key, or a session comes back while it is
//   (`viewerBecameKey`), only while macOS allows every read (ClipboardPolicy.hostLooks), only a change count
//   not handled yet (never the one there as the viewer's window opened: `viewerOpened`), and decided as the host
//   decides (ClipboardPolicy.hostDecides: never this launch's own write, never Universal Clipboard's, judged by
//   the types before any data is read); a text over the cap says so in one line.
// The board itself is read and written on MacBoard's own queue; what it finds comes back here, and the handled
// count (`Sill.clipboardHandled`) is set here alone. Lines: one per subscription and stop, one for a text too
// long; in the bare binary (TEST ONLY) each decision with its size, never the text. Main thread.
extension StreamClient {
    /// This Mac's switch, Share Clipboard: on unless turned off. Its own preference, never sent.
    static let clipboardKey = "Sill.shareClipboard"
    static var clipboardOn: Bool {
        let defaults = UserDefaults.standard
        return defaults.object(forKey: clipboardKey) == nil || defaults.bool(forKey: clipboardKey)
    }

    /// The change count of this Mac's board last handled (sent, or written from the other Mac), kept across
    /// launches so a relaunch does not send the same copy again.
    static let clipboardHandledKey = "Sill.clipboardHandled"
    private var clipboardHandled: Int? {
        get { UserDefaults.standard.object(forKey: Self.clipboardHandledKey) as? Int }
        set { UserDefaults.standard.set(newValue, forKey: Self.clipboardHandledKey) }
    }

    /// StreamClient's init calls it: the iPad looks at its clipboard when Sill becomes active; the Mac looks
    /// when the viewer's window becomes key (`viewerBecameKey`), and needs no observer.
    func observeClipboardActivation() {}

    // MARK: The subscription

    /// Each window list's `clipboard`: the subscription follows it.
    func hostClipboardChanged(_ value: Int?) {
        if hostClipboard != value { hostClipboard = value }
        updateClipboardSubscription()
    }

    /// Subscribes or stops as ClipboardPolicy says for the Mac's word, the switch and this connection.
    func updateClipboardSubscription() {
        let step = ClipboardPolicy.deviceSubscription(hostClipboard: hostClipboard, switchOn: Self.clipboardOn,
                                                      subscribed: clipboardSubscribed)
        clipboardSubscribed = step.subscribed
        switch step.send {
        case .subscribe:
            send(.clipboard, payload: ClipboardPolicy.subscription)
            ClientHost.log("Viewer: clipboard shared with \(macName.isEmpty ? hostName : macName).")
        case .stop:
            send(.clipboard, payload: ClipboardPolicy.stopping)
            ClientHost.log("Viewer: clipboard no longer shared with \(macName.isEmpty ? hostName : macName).")
        case .none:
            break
        }
    }

    /// The Settings popover's Share Clipboard moved.
    func clipboardSwitchChanged() {
        updateClipboardSubscription()
    }

    /// A move handed the session to its new connection: the Mac keeps subscriptions per connection.
    func clipboardMoved() {
        clipboardSubscribed = false
        updateClipboardSubscription()
    }

    /// The session ended: nothing of it is kept but the handled count.
    func resetClipboard() {
        hostClipboard = nil
        clipboardSubscribed = false
        clipboardSent = nil
        clipboardReceipt = nil
        clipboardNote = nil
    }

    // MARK: The other Mac's text

    /// A kind 32 from the other Mac: written on the board's queue once ClipboardPolicy takes it against the
    /// board's change count there, with this session's word, switch and last send as they are now. The count
    /// after the write is the one handled, whatever the session has become meanwhile: the board holds the other
    /// Mac's text either way, and it is never sent back.
    func receiveClipboard(_ payload: Data) {
        let switchOn = Self.clipboardOn, host = hostClipboard, lastSent = clipboardSent
        MacBoard.shared.write(taking: { count in
            ClipboardPolicy.deviceWrites(payload, switchOn: switchOn, hostClipboard: host, lastSent: lastSent, changeCount: count)
        }, marker: ClientHost.facts.launchID ?? "") { [weak self] text, count in
            guard let self else { return }
            self.clipboardHandled = count
            self.testLine("wrote \(text.utf8.count) bytes from the Mac (change \(count))")
        }
    }

    /// A Paste's receipt on the iPad. The Mac sends no Paste, so none comes.
    func clipboardReceiptCame(_ payload: Data) {}

    // MARK: This Mac's text

    /// The viewer's window opened for a session the person chose (ViewerWindowController.show; a reconnect keeps
    /// it open, and so keeps what it took): what is on this Mac's clipboard now is never sent, however old, as
    /// the host never sends what was on the clipboard when its first device subscribed (HostClipboard). Copies
    /// made after it, while the window is open, go at the next look, a reconnect's return included. Taken whatever
    /// the switch and the session say, so turning Share Clipboard on later sends nothing from before the opening
    /// either; but only while macOS allows every read: otherwise nothing is read, not even the count, as on the
    /// host.
    func viewerOpened() {
        let board = MacBoard.shared
        guard ClipboardPolicy.hostLooks(board.access()) else { return }
        board.takeAsSeen { [weak self] count in
            guard let self else { return }
            self.clipboardHandled = count
            self.testLine("change \(count) there as the viewer opened; never sent")
        }
    }

    /// The viewer's window became key, or a session came back while it is key (ViewerWindowController): this
    /// Mac's newest copy goes to the other Mac, once, by ClipboardPolicy's rules. Nothing is read while macOS would ask or refuses (the Settings popover
    /// says why), and nothing at all without a session that shares the clipboard, or with the switch off.
    func viewerBecameKey() {
        guard connected, ClipboardPolicy.hostTakes(hostClipboard), Self.clipboardOn else { return }
        let board = MacBoard.shared
        let access = board.access()
        guard ClipboardPolicy.hostLooks(access) else {
            testLine("not read: macOS \(access.rawValue)")
            return
        }
        let from = connection.map(ObjectIdentifier.init)
        // The count, the types, the marker and the text are read on the board's queue, and ClipboardPolicy decides
        // there; the result comes back here, and is dropped (nothing handled) if the session moved on or the switch
        // went off meanwhile.
        board.look(handled: clipboardHandled, launchID: ClientHost.facts.launchID ?? "") { [weak self] look in
            guard let self, self.connected, Self.clipboardOn, ClipboardPolicy.hostTakes(self.hostClipboard),
                  self.connection.map(ObjectIdentifier.init) == from else { return }
            self.finishLook(look)
        }
    }

    /// A look's result. The count is judged again here, where the handled count is set: the other Mac's text
    /// written, or another look, can have handled it while the queue looked. A pasteboard with no text
    /// (`.noText`, among them one an app has cleared and not yet written: the host's ClipboardPolicy.hostWaits)
    /// is left unhandled, so the next look tries it again.
    private func finishLook(_ look: MacBoard.Look) {
        let count = look.count
        guard let found = look.found, count != clipboardHandled else {
            testLine("change \(count) already handled; nothing sent")
            return
        }
        if found.decision != .skip(.noText) { clipboardHandled = count }
        switch found.decision {
        case .send(let payload):
            send(.clipboard, payload: payload)
            if let text = found.text { clipboardSent = ClipboardPolicy.Sent(text: text, changeCount: count) }
            testLine("sent \(found.text?.utf8.count ?? 0) bytes (change \(count))")
        case .skip(.tooLong):
            ClientHost.log("Viewer: clipboard: " + ClipboardPolicy.Copy.tooLong(mac: macName.isEmpty ? hostName : macName))
        case .skip(let why):
            testLine("not sent (\(why.rawValue))")
        }
    }

    /// TEST ONLY: a decision's line, in the bare binary alone, with sizes and never the text.
    private func testLine(_ what: String) {
        if ClientHost.facts.testHooks { ClientHost.log("Viewer: clipboard: \(what).") }
    }
}
