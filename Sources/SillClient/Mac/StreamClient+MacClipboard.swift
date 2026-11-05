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
/// SillMenuBar set the facts would get a test board, never the person's. Main thread.
final class MacBoard {
    static let shared = MacBoard()
    static let testPrefix = "me.saffer.sill.test."
    let board: NSPasteboard
    /// A named test pasteboard: the bare binary's.
    let isTest: Bool

    /// Every read of the board, off the main thread (as the host's `Board` is): an app that gives its text only
    /// when asked and is busy or hung would otherwise hold the main thread, which in Sill.app also runs the host
    /// and every device's input (docs/clipboard-plan.md, "a slow read never holds up input").
    static let readQueue = DispatchQueue(label: "sill.viewer.clipboard.board", qos: .userInitiated)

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

    var changeCount: Int { board.changeCount }
    /// Every item's types, read without reading any data (ClipboardPolicy.hostDecides judges by them first).
    var types: [String] { (board.pasteboardItems ?? []).flatMap { $0.types.map(\.rawValue) } }
    func string(forType type: String) -> String? { board.string(forType: NSPasteboard.PasteboardType(type)) }

    /// Whether macOS lets Sill read this Mac's clipboard without asking (ClientHostFacts.pasteboardAccess, the
    /// host's MacClipboard.access); a test pasteboard is always read, as a synthetic host's is.
    func access() -> ClipboardPolicy.MacAccess { isTest ? .allowed : ClientHost.facts.pasteboardAccess() }

    /// Text from the other Mac, for this Mac only (`.currentHostOnly`: Universal Clipboard does not carry it on
    /// to the person's iPhone, as the host's own writes do not), marked with this launch's marker
    /// (ClipboardPolicy.ownType, the host's launch ID), so this Mac's host never passes it to its devices and
    /// the viewer never sends it back. Returns the change count after it.
    func write(_ text: String, marker: String) -> Int {
        board.prepareForNewContents(with: .currentHostOnly)
        let item = NSPasteboardItem()
        item.setString(text, forType: .string)
        item.setString(marker, forType: NSPasteboard.PasteboardType(ClipboardPolicy.ownType))
        board.writeObjects([item])
        return board.changeCount
    }

    /// TEST ONLY (the viewer's input script's `copy`): text copied as another app copies it, unmarked; only
    /// ever on a test pasteboard.
    func copyAsAnotherApp(_ text: String) {
        guard isTest else { return }
        board.clearContents()
        board.setString(text, forType: .string)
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
// - this Mac's text: read only when the viewer's window becomes key (`viewerBecameKey`), only while macOS
//   allows every read (ClipboardPolicy.hostLooks), only a change count not handled yet, and decided as the host
//   decides (ClipboardPolicy.hostDecides: never this launch's own write, never Universal Clipboard's, judged by
//   the types before any data is read); a text over the cap says so in one line.
// Lines: one per subscription and stop, one for a text too long; in the bare binary (TEST ONLY) each decision
// with its size, never the text. Main thread.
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

    /// A kind 32 from the other Mac.
    func receiveClipboard(_ payload: Data) {
        let board = MacBoard.shared
        guard let text = ClipboardPolicy.deviceWrites(payload, switchOn: Self.clipboardOn, hostClipboard: hostClipboard,
                                                      lastSent: clipboardSent, changeCount: board.changeCount) else { return }
        let count = board.write(text, marker: ClientHost.facts.launchID ?? "")
        clipboardHandled = count
        testLine("wrote \(text.utf8.count) bytes from the Mac (change \(count))")
    }

    /// A Paste's receipt on the iPad. The Mac sends no Paste, so none comes.
    func clipboardReceiptCame(_ payload: Data) {}

    // MARK: This Mac's text

    /// The viewer's window became key (ViewerWindowController): this Mac's newest copy goes to the other Mac,
    /// once, by ClipboardPolicy's rules. Nothing is read while macOS would ask or refuses (the Settings popover
    /// says why), and nothing at all without a session that shares the clipboard, or with the switch off.
    func viewerBecameKey() {
        guard connected, ClipboardPolicy.hostTakes(hostClipboard), Self.clipboardOn else { return }
        let board = MacBoard.shared
        let access = board.access()
        guard ClipboardPolicy.hostLooks(access) else {
            testLine("not read: macOS \(access.rawValue)")
            return
        }
        let count = board.changeCount
        guard count != clipboardHandled else {
            testLine("change \(count) already handled; nothing sent")
            return
        }
        clipboardHandled = count
        let launchID = ClientHost.facts.launchID ?? ""
        let from = connection.map(ObjectIdentifier.init)
        // The types, the marker and the text are read on the board's own queue, and ClipboardPolicy decides there;
        // the result comes back to the main thread, which drops it if the session moved on or the switch went off.
        MacBoard.readQueue.async { [weak self] in
            var text: String?
            let decision = ClipboardPolicy.hostDecides(types: board.types, changeCount: count, ownChangeCount: nil,
                                                       launchID: launchID,
                                                       ownMarker: { board.string(forType: ClipboardPolicy.ownType) },
                                                       text: { text = board.string(forType: NSPasteboard.PasteboardType.string.rawValue); return text })
            DispatchQueue.main.async {
                guard let self, self.connected, Self.clipboardOn, ClipboardPolicy.hostTakes(self.hostClipboard),
                      self.connection.map(ObjectIdentifier.init) == from else { return }
                self.finishLook(decision, text: text, count: count)
            }
        }
    }

    private func finishLook(_ decision: ClipboardPolicy.HostDecision, text: String?, count: Int) {
        switch decision {
        case .send(let payload):
            send(.clipboard, payload: payload)
            if let text { clipboardSent = ClipboardPolicy.Sent(text: text, changeCount: count) }
            testLine("sent \(text?.utf8.count ?? 0) bytes (change \(count))")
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
