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
/// io.github.cuongnq93.sill.test.), by default io.github.cuongnq93.sill.test.viewer, so no test ever reads or writes the person's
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
    static let testPrefix = "io.github.cuongnq93.sill.test."
    /// Touched on `queue` alone.
    private let board: NSPasteboard
    /// A named test pasteboard: the bare binary's.
    let isTest: Bool
    private static let queue = DispatchQueue(label: "sill.viewer.clipboard.board", qos: .userInitiated)
    // On `queue`: the change count last taken as seen (at the viewer's opening, or at the first look once macOS
    // allows reads again), which no look sends, even one that runs before the main thread has taken it as
    // handled; and macOS's answer at the opening or the last look (ClipboardPolicy.accessStep's `was`).
    private var takenAsSeen: Int?
    private var lastAccess: ClipboardPolicy.MacAccess?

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

    /// The viewer opened, as the host's `Board.takeAsSeen` when its first device subscribes: macOS's answer
    /// (`access`, asked on the main thread) is kept, and while it allows every read the change count now is taken
    /// as seen, which no look sends; `then` gets it on the main queue, to take it as handled. The count alone is
    /// read, which says nothing of what is on the clipboard. While macOS does not allow every read nothing is
    /// read, not even the count, and the opening's count is owed: the first look once it allows reads takes the
    /// count then as seen (`look`, ClipboardPolicy.accessStep's `.takeAsSeen`).
    func takeAsSeen(access: ClipboardPolicy.MacAccess, then: @escaping (_ changeCount: Int) -> Void) {
        Self.queue.async {
            self.lastAccess = access
            guard ClipboardPolicy.hostLooks(access) else { return }
            let count = self.board.changeCount
            self.takenAsSeen = count
            DispatchQueue.main.async { then(count) }
        }
    }

    /// What one look found.
    enum Look {
        /// macOS does not allow every read: nothing was read, not even the count.
        case notRead(ClipboardPolicy.MacAccess)
        /// macOS allows reads again after a look or the opening saw it refuse them: the count then, taken as seen
        /// and never sent, what was copied meanwhile and an opening's owed count with it.
        case takenAsSeen(Int)
        /// A count already handled or taken as seen: nothing read but the count.
        case handled(Int)
        /// ClipboardPolicy's decision with the text it read, and whether the pasteboard had no items yet (an app
        /// that cleared it and has not written: the host's ClipboardPolicy.hostWaits). `files` are the copy's
        /// file URLs with their sizes when it has them (a Finder copy; ClipboardFiles, issue #5), empty
        /// otherwise and for a copy this launch wrote or Universal Clipboard brought.
        case decided(count: Int, decision: ClipboardPolicy.HostDecision, text: String?, typesEmpty: Bool,
                     files: [(url: URL, candidate: ClipboardFiles.Candidate)])
    }

    /// One look on the queue, as the host's: macOS's answer (`access`, asked on the main thread) and the one
    /// before it decide the first step (ClipboardPolicy.accessStep: read nothing, take the count as seen, or
    /// look); then the change count and, for a count not `handled` nor taken as seen, ClipboardPolicy's decision
    /// as the host makes it (ClipboardPolicy.hostDecides: the items' types before any data, the marker and the
    /// text only when it needs them). `then` gets it on the main queue.
    func look(access: ClipboardPolicy.MacAccess, handled: Int?, launchID: String, then: @escaping (Look) -> Void) {
        Self.queue.async {
            let step = ClipboardPolicy.accessStep(was: self.lastAccess, now: access)
            self.lastAccess = access
            let look: Look
            switch step {
            case .wait:
                look = .notRead(access)
            case .takeAsSeen:
                let count = self.board.changeCount
                self.takenAsSeen = count
                look = .takenAsSeen(count)
            case .look:
                let count = self.board.changeCount
                if count == handled || count == self.takenAsSeen {
                    look = .handled(count)
                } else {
                    var text: String?
                    let types = (self.board.pasteboardItems ?? []).flatMap { $0.types.map(\.rawValue) }
                    let own = NSPasteboard.PasteboardType(ClipboardPolicy.ownType)
                    let decision = ClipboardPolicy.hostDecides(types: types, changeCount: count, ownChangeCount: nil,
                                                               launchID: launchID,
                                                               ownMarker: { self.board.string(forType: own) },
                                                               text: { text = self.board.string(forType: .string); return text })
                    // A copy this launch wrote, or one Universal Clipboard brought, is never read further.
                    var files: [(url: URL, candidate: ClipboardFiles.Candidate)] = []
                    switch decision {
                    case .skip(.own), .skip(.remote): break
                    default: files = self.readFiles()
                    }
                    look = .decided(count: count, decision: decision, text: text, typesEmpty: types.isEmpty, files: files)
                }
            }
            DispatchQueue.main.async { then(look) }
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

    /// On the queue: the copy's file URLs and their sizes (ClipboardFiles, issue #5), as the host's Board
    /// reads them. Empty for a copy with no file URLs; a URL whose size cannot be read empties it, so a copy
    /// is never sent in part and its names go as text instead.
    private func readFiles() -> [(url: URL, candidate: ClipboardFiles.Candidate)] {
        let options: [NSPasteboard.ReadingOptionKey: Any] = [.urlReadingFileURLsOnly: true]
        guard let urls = board.readObjects(forClasses: [NSURL.self], options: options) as? [URL],
              !urls.isEmpty else { return [] }
        var out: [(url: URL, candidate: ClipboardFiles.Candidate)] = []
        for url in urls where url.isFileURL {
            let values = try? url.resourceValues(forKeys: [.fileSizeKey, .isDirectoryKey, .isPackageKey])
            let directory = (values?.isDirectory ?? false) || (values?.isPackage ?? false)
            guard directory || values?.fileSize != nil else { return [] }
            out.append((url, ClipboardFiles.Candidate(name: url.lastPathComponent, size: values?.fileSize ?? 0,
                                                      isDirectory: directory)))
        }
        return out
    }

    /// Files that arrived from the other Mac, for this Mac only (`.currentHostOnly`), marked with this
    /// launch's marker so the viewer never sends them back, with their names as text beside them, as a Finder
    /// copy carries them. `then` gets the change count after it on the main queue, to take as handled.
    func writeFiles(_ urls: [URL], marker: String, then: @escaping (_ changeCount: Int) -> Void) {
        Self.queue.async {
            self.board.prepareForNewContents(with: .currentHostOnly)
            var items: [NSPasteboardItem] = []
            for (index, url) in urls.enumerated() {
                let item = NSPasteboardItem()
                item.setString(url.absoluteString, forType: .fileURL)
                if index == 0 {
                    item.setString(urls.map { $0.lastPathComponent }.joined(separator: "\n"), forType: .string)
                    item.setString(marker, forType: NSPasteboard.PasteboardType(ClipboardPolicy.ownType))
                }
                items.append(item)
            }
            self.board.writeObjects(items)
            let count = self.board.changeCount
            DispatchQueue.main.async { then(count) }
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
//   (`viewerBecameKey`), only while macOS allows every read (ClipboardPolicy.hostLooks, accessStep: the first
//   look once it allows reads again takes the count as seen), only a change count not handled yet (never the one
//   there as the viewer's window opened, `viewerOpened`, owed while macOS did not allow reads then), and decided
//   as the host decides (ClipboardPolicy.hostDecides: never this launch's own write, never Universal
//   Clipboard's, judged by the types before any data is read); a text over the cap says so in one line.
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

    /// The other Mac's `clipboard` as the viewer's automatic sharing takes it: its word, on a session pinned to a
    /// key this Mac knows (a saved Mac's or the guest's); nil on an open door's or a plain session, which then
    /// shares nothing by itself either way (DiscoveryPolicy.sharesClipboardByItself; the security review of
    /// 2026-11-08, S6). The viewer has no command of its own that sends or pastes the clipboard.
    var clipboardHost: Int? {
        guard let s = session, DiscoveryPolicy.sharesClipboardByItself(remote: s.route.isRemote, trust: s.home) else { return nil }
        return hostClipboard
    }

    /// Each window list's `clipboard`: the subscription follows it.
    func hostClipboardChanged(_ value: Int?) {
        if hostClipboard != value { hostClipboard = value }
        updateClipboardSubscription()
    }

    /// Files on the clipboard (kind 46, ClipboardFiles; issue #5): the most this Mac sends or takes of one
    /// copy's files, 0 for Off. This Mac's own preference, never the other Mac's; the other Mac is told it
    /// in the subscription, and a copy is held to the smaller of the two.
    static let clipboardFileLimitKey = "Sill.clipboardFileLimit"
    static var clipboardFileLimit: Int {
        let defaults = UserDefaults.standard
        guard defaults.object(forKey: clipboardFileLimitKey) != nil else { return ClipboardFiles.defaultLimit }
        return ClipboardFiles.limit(defaults.integer(forKey: clipboardFileLimitKey))
    }

    /// Subscribes or stops as ClipboardPolicy says for the Mac's word, the switch and this connection.
    func updateClipboardSubscription() {
        let step = ClipboardPolicy.deviceSubscription(hostClipboard: clipboardHost, switchOn: Self.clipboardOn,
                                                      subscribed: clipboardSubscribed)
        clipboardSubscribed = step.subscribed
        switch step.send {
        case .subscribe:
            // Between two Macs the subscription also says what this Mac takes of a copy's files; to a Mac
            // of the text generation it is `{}`, which says nothing of them, as a device's is.
            clipboardToldLimit = ClipboardPolicy.hostTakesFiles(clipboardHost) ? Self.clipboardFileLimit : nil
            send(.clipboard, payload: clipboardToldLimit.map { ClipboardPolicy.subscription(fileLimit: $0) }
                 ?? ClipboardPolicy.subscription)
            ClientHost.log("Viewer: clipboard shared with \(macName.isEmpty ? hostName : macName).")
        case .stop:
            clipboardToldLimit = nil
            send(.clipboard, payload: ClipboardPolicy.stopping)
            ClientHost.log("Viewer: clipboard no longer shared with \(macName.isEmpty ? hostName : macName).")
        case .none:
            tellFileLimit()
        }
    }

    /// What this Mac takes of a copy's files, told again on a connection already subscribed: when this
    /// Mac's limit changes, and when the other Mac starts taking files at all (its list going to
    /// `clipboard` 2), which no new subscription would say. Nothing while it says the same as last time.
    private func tellFileLimit() {
        guard clipboardSubscribed, ClipboardPolicy.hostTakesFiles(clipboardHost) else { return }
        let limit = Self.clipboardFileLimit
        guard clipboardToldLimit != limit else { return }
        clipboardToldLimit = limit
        send(.clipboard, payload: ClipboardPolicy.subscription(fileLimit: limit))
        if limit == 0 { stopClipboardFiles(tell: true) }
    }

    /// The Settings popover's Share Clipboard moved.
    func clipboardSwitchChanged() {
        updateClipboardSubscription()
    }

    /// The Settings popover's Files on the clipboard moved: the other Mac is told the new limit, so a
    /// copy is held to the smaller of the two from now on. The subscription carries it, and a second
    /// one changes nothing else on a Mac already subscribed.
    func clipboardFileLimitChanged() { tellFileLimit() }

    /// A move handed the session to its new connection: the Mac keeps subscriptions per connection, and a
    /// copy crossing when the connection went is gone with it (the next copy starts it again).
    func clipboardMoved() {
        clipboardSubscribed = false
        clipboardToldLimit = nil
        stopClipboardFiles(tell: false)
        updateClipboardSubscription()
    }

    /// The session ended: nothing of it is kept but the handled count.
    func resetClipboard() {
        hostClipboard = nil
        clipboardSubscribed = false
        clipboardSent = nil
        clipboardReceipt = nil
        clipboardNote = nil
        clipboardPeerFiles = nil
        clipboardToldLimit = nil
        stopClipboardFiles(tell: false)
    }

    // MARK: The other Mac's text

    /// A kind 32 from the other Mac: written on the board's queue once ClipboardPolicy takes it against the
    /// board's change count there, with this session's word, switch and last send as they are now. The count
    /// after the write is the one handled, whatever the session has become meanwhile: the board holds the other
    /// Mac's text either way, and it is never sent back.
    func receiveClipboard(_ payload: Data) {
        // What the other Mac takes of a copy's files, from the kind 32 it answers a subscription with and
        // sends again when its own limit changes (ClipboardPolicy.announcement). A kind 32 that says
        // nothing of files (a text) leaves what it said standing.
        if let peer = ClipboardPolicy.peerTakesFiles(payload) {
            clipboardPeerFiles = peer
            testLine("the other Mac takes up to \(ClipboardFiles.limitWord(peer.maxFileBytes)) of files")
        }
        let switchOn = Self.clipboardOn, host = clipboardHost, lastSent = clipboardSent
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
    /// either. While macOS does not allow every read (it asks, or refuses), nothing is read, not even the count,
    /// as on the host, and the count is owed, not lost: the first look once macOS allows reads (after Settings'
    /// Allow in System Settings…, say) takes the count then as seen and sends nothing (MacBoard.takeAsSeen).
    func viewerOpened() {
        let board = MacBoard.shared
        board.takeAsSeen(access: board.access()) { [weak self] count in
            guard let self else { return }
            self.clipboardHandled = count
            self.testLine("change \(count) there as the viewer opened; never sent")
        }
    }

    /// The viewer's window became key, or a session came back while it is key (ViewerWindowController): this
    /// Mac's newest copy goes to the other Mac, once, by ClipboardPolicy's rules. Nothing at all without a session
    /// that shares the clipboard, or with the switch off. Otherwise the look always goes to the board's queue with
    /// macOS's answer, as the host's looks do (ClipboardPolicy.accessStep): nothing is read while macOS would ask
    /// or refuses (the Settings popover says why), and the first look once it allows reads again takes the count
    /// then as seen and sends nothing, so neither what was copied meanwhile nor an opening's owed count goes.
    func viewerBecameKey() {
        guard connected, ClipboardPolicy.hostTakes(clipboardHost), Self.clipboardOn else { return }
        let board = MacBoard.shared
        let from = connection.map(ObjectIdentifier.init)
        // The count, the types, the marker and the text are read on the board's queue, and ClipboardPolicy decides
        // there; the result comes back here. A count taken as seen is handled whatever has happened meanwhile (the
        // board's queue has taken it already); any other result is dropped (nothing handled) if the session moved
        // on or the switch went off.
        board.look(access: board.access(), handled: clipboardHandled, launchID: ClientHost.facts.launchID ?? "") { [weak self] look in
            guard let self else { return }
            if case .takenAsSeen = look { self.finishLook(look); return }
            guard self.connected, Self.clipboardOn, ClipboardPolicy.hostTakes(self.clipboardHost),
                  self.connection.map(ObjectIdentifier.init) == from else { return }
            self.finishLook(look)
        }
    }

    /// A look's result. The count is judged again here, where the handled count is set: the other Mac's text
    /// written, or another look, can have handled it while the queue looked. A pasteboard with no items yet (an
    /// app that cleared it and has not written: `.noText` with no types, the host's ClipboardPolicy.hostWaits) is
    /// left unhandled, so the next look tries it again; any other copy without text (an image, a file) is handled,
    /// and not read again.
    private func finishLook(_ look: MacBoard.Look) {
        switch look {
        case .notRead(let access):
            testLine("not read: macOS \(access.rawValue)")
        case .takenAsSeen(let count):
            clipboardHandled = count
            testLine("change \(count) taken as seen as macOS allows reads again; never sent")
        case .handled(let count):
            testLine("change \(count) already handled; nothing sent")
        case .decided(let count, let decision, let text, let typesEmpty, let files):
            guard count != clipboardHandled else {
                testLine("change \(count) already handled; nothing sent")
                return
            }
            if !(decision == .skip(.noText) && typesEmpty) { clipboardHandled = count }
            // A copy with files on it (a Finder copy) goes as files when both Macs take them and it is
            // within both limits; otherwise its text, the file's name, goes as it always did.
            if !files.isEmpty, sendClipboardFiles(files) { return }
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
    }

    // MARK: Files on the clipboard (kind 46, ClipboardFiles; issue #5)

    /// This connection's file copies, both ways, made when the first copy needs one. Its messages go on the
    /// session's own door (SessionLink), in order with everything else this Mac sends.
    private func clipboardFiles() -> ClipboardFileSession {
        if let session = clipboardFileSession { return session }
        let session = ClipboardFileSession(launch: ClientHost.facts.launchID ?? "", side: "viewer",
                                           log: { ClientHost.log("Viewer: " + $0) }) { [weak self] payload in
            self?.send(.clipboardFile, payload: payload)
        }
        session.onFiles = { [weak self] urls in self?.writeClipboardFiles(urls) }
        session.onProgress = { [weak self] progress in self?.clipboardTransfer = progress }
        clipboardFileSession = session
        return session
    }

    /// A copy with file URLs on this Mac's board: sent to the other Mac when both take files and it is
    /// within both limits (ClipboardFiles.decide, the other Mac's announced limit beside this Mac's).
    /// False when nothing was sent, and the copy's text goes instead, so the name still arrives; one line
    /// says why for a copy too large, a folder or too many files.
    private func sendClipboardFiles(_ files: [(url: URL, candidate: ClipboardFiles.Candidate)]) -> Bool {
        guard connected, Self.clipboardOn, ClipboardPolicy.hostTakesFiles(clipboardHost) else { return false }
        let mac = macName.isEmpty ? hostName : macName
        let session = clipboardFiles()
        let transfer = session.takeTransferNumber()
        switch ClipboardFiles.decide(files.map(\.candidate), own: Self.clipboardFileLimit,
                                     peer: clipboardPeerFiles, transfer: transfer) {
        case .files(let offer):
            session.startSending(files.map(\.url), offer: offer, peer: mac)
            testLine("sent \(offer.sizes.count) file(s), \(ClipboardFiles.limitWord(offer.total))")
            return true
        case .text:
            return false
        case .tooLarge(let total, let limit):
            ClientHost.log("Viewer: clipboard: " + ClipboardFiles.Copy.tooLarge(total: total, limit: limit, peer: mac))
            return false
        case .folder(let name):
            ClientHost.log("Viewer: clipboard: " + ClipboardFiles.Copy.folder(name))
            return false
        case .tooMany(let n):
            ClientHost.log("Viewer: clipboard: " + ClipboardFiles.Copy.tooMany(n))
            return false
        }
    }

    /// A kind 46 from the other Mac: its offer, a chunk, an ack of what this Mac is sending, or a cancel.
    /// Nothing while the switch is off or the other Mac is not one that shares files.
    func receiveClipboardFiles(_ payload: Data) {
        guard Self.clipboardOn, ClipboardPolicy.hostTakesFiles(clipboardHost),
              let message = ClipboardFileMessage.parse(payload) else { return }
        let mac = macName.isEmpty ? hostName : macName
        switch message {
        case .offer(let offer):
            clipboardFiles().receiveOffer(offer, ownLimit: Self.clipboardFileLimit, peer: mac)
        case .chunk(let transfer, let file, let offset, let bytes):
            clipboardFileSession?.receiveChunk(transfer: transfer, file: file, offset: offset, bytes: bytes)
        case .ack(let transfer, let received):
            clipboardFileSession?.acked(transfer: transfer, received: received)
        case .cancel(let cancel):
            clipboardFileSession?.cancelled(cancel)
        }
    }

    /// A copy has arrived whole: its files go on this Mac's board as file URLs, so ⌘V in the Finder pastes
    /// the files themselves, with their names as text beside them. Their change count is the one handled,
    /// so the look never sends them back.
    private func writeClipboardFiles(_ urls: [URL]) {
        guard !urls.isEmpty else { return }
        MacBoard.shared.writeFiles(urls, marker: ClientHost.facts.launchID ?? "") { [weak self] count in
            guard let self else { return }
            self.clipboardHandled = count
            self.testLine("wrote \(urls.count) file(s) from the Mac (change \(count))")
        }
    }

    /// The person's Cancel in the Settings popover, a move, or the session's end: both ways stop and a half
    /// copy is deleted. `tell` while the connection can still carry the word.
    func stopClipboardFiles(tell: Bool) {
        clipboardFileSession?.stop(tell: tell)
        if !tell { clipboardFileSession = nil }
        clipboardTransfer = nil
    }

    /// TEST ONLY: a decision's line, in the bare binary alone, with sizes and never the text.
    private func testLine(_ what: String) {
        if ClientHost.facts.testHooks { ClientHost.log("Viewer: clipboard: \(what).") }
    }
}
