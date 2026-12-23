import AppKit
import Network
import StreamProtocol

/// The clipboard, the host's side (kind 32; docs/clipboard-plan.md). The rules are ClipboardPolicy's;
/// this reads and writes the pasteboard and keeps who subscribed.
///
/// - A device subscribes with any kind 32 (an empty one at connect, while its Share Clipboard is on)
///   and stops with `stop`; one line each ("Clipboard: iPad (iPad14,1) shares the clipboard."). A
///   device that leaves is forgotten without a line.
/// - While at least one subscribes, the pasteboard's change count is looked at four times a second.
///   The count as it stands when the first subscribes is taken as seen: what was on the clipboard then
///   is never sent, only what is copied while a device shares it. A change ClipboardPolicy.hostDecides
///   takes goes to every subscriber; one whose pasteboard has no items yet is looked at again for up
///   to a second first (`hostWaits`: an app clears, then writes). One from another device through
///   Universal Clipboard is never read; a password manager's copy goes like any other (2026-10-29).
/// - A device's text becomes the pasteboard's, written for this Mac only (`.currentHostOnly`: Universal
///   Clipboard does not carry it to the person's other devices, the sender among them) with the
///   marker `ClipboardPolicy.ownType` naming this launch (OwnCopy, which Sill.app's Copy buttons for a
///   password use too); it goes to every other subscriber at once, and the look never sends it again.
/// - Off (`HostConfig.shareClipboard`, `setEnabled`): every subscription dropped, nothing looked at,
///   and a kind 32 ignored without a word or an answer. The coordinator's window lists say
///   `clipboard` only while it is on.
/// - macOS's paste privacy (`MacClipboard`, ClipboardPolicy.MacAccess; macOS 15.4 and later): the look
///   reads the pasteboard only while macOS allows every read Sill makes on its own; while it would ask
///   (its alert at every copy) or denies, the look reads nothing, not even the change count, and what
///   is copied meanwhile is never sent (`accessStep`). One line when that changes (`accessLine`). A
///   device's text is written whatever macOS says: writing needs no leave.
///
/// Never logs what was copied. Stats: `clip.sent` (messages sent), `clip.recv` (texts taken).
///
/// Threading: main actor for the subscribers and the lines; the pasteboard itself is read and written
/// on a queue of its own (`Board`), one call at a time, so a slow read (an app asked for text it only
/// promised, which can take a while) never holds up the main actor, where devices' input is handled,
/// but for a device's text, which the main actor waits to see written (`Board.write`): the ⌘V a device
/// sends right after it (paste right away) must find it there.
/// The look is a Task.sleep loop, not a RunLoop timer, which the CLI's dispatchMain never runs.
@MainActor
final class HostClipboard {
    /// Share clipboard with devices.
    private(set) var enabled: Bool
    /// The window lists' `clipboard`: the generation while on, nil while off (and while this Mac is
    /// locked, which the coordinator's list leaves out: LockPolicy.list). 2 while this Mac also takes
    /// and sends a copy's files (its limit is not Off; the number itself goes in the kind 32 this host
    /// answers a subscriber with).
    var advertised: Int? {
        guard enabled else { return nil }
        return fileLimit > 0 ? ClipboardFiles.generation : ClipboardPolicy.generation
    }
    /// This Mac's screen is locked (LockPolicy, docs/locked-mac-plan.md; `setLocked`): the clipboard is
    /// paused both ways, nothing read (no look) and nothing written (a device's text dropped), while the
    /// subscriptions stay.
    private(set) var locked = false
    /// The lock's gate now (SessionLock's, set on its own queue the moment a witness says locked): asked
    /// before each look and each write, so neither happens after the lock even before `setLocked`. The
    /// server withholds a kind 32 to a device from that moment too.
    var isLocked: () -> Bool = { false }
    private var paused: Bool { locked || isLocked() }

    private let server: StreamServer
    /// The pasteboard, on its own queue: `NSPasteboard.general`, or a synthetic host's own.
    private let board: Board
    /// A synthetic host's own pasteboard: its name, said at its first subscription. Nil for the Mac's.
    private let testBoardName: String?
    private var saidTestBoard = false
    /// TEST ONLY (SILL_TEST_CLIPBOARD_LOG=1, a synthetic host): each decision, with sizes, never text.
    private let testLog: Bool
    /// The test hooks' line for `start` (one, when a variable is set), nil without them.
    let testHookLine: String?

    /// The subscribers, by connection, and each one's name for the lines.
    private var subscribers: [ObjectIdentifier: (connection: NWConnection, who: String)] = [:]
    /// In the order they subscribed, for a stable order of sends.
    private var order: [ObjectIdentifier] = []
    /// Files on the clipboard (kind 46, `ClipboardFiles`; issue #5): this Mac's limit, what each
    /// subscriber said it takes, and the copy crossing each way with it. A subscriber that said
    /// nothing of files (every iPhone, iPad and Android device, every peer from before this change)
    /// has neither, and keeps getting a file's name as text.
    private(set) var fileLimit: Int
    private var peers: [ObjectIdentifier: ClipboardFiles.Peer] = [:]
    private var fileSessions: [ObjectIdentifier: ClipboardFileSession] = [:]
    private let launchID: String
    private var look: Task<Void, Never>?
    /// Each connection's subscriptions and texts of the last second (ClipboardPolicy.hostReceives).
    private var arrivals: [ObjectIdentifier: [Double]] = [:]
    /// macOS's answer at the last look, for its line (ClipboardPolicy.accessLine); kept for the launch.
    private var reportedAccess: ClipboardPolicy.MacAccess?
    private lazy var ignored = RefusalSummary(queue: .main, categories: ["rate", "tooLong", "undecodable"]) { counts in
        ClipboardPolicy.Copy.ignoredLine(rate: counts["rate"] ?? 0, tooLong: counts["tooLong"] ?? 0,
                                         undecodable: counts["undecodable"] ?? 0)
    }

    /// `synthetic`: a host that never touches this Mac's clipboard (as it never reads the real
    /// pointer): a pasteboard of its own, `io.github.cuongnq93.sill.test.<pid>`, or the one TEST ONLY
    /// `SILL_TEST_PASTEBOARD` names, so a test can write and read it. macOS asks about no pasteboard
    /// but the general one, so a synthetic host's reads are always allowed, unless TEST ONLY
    /// `SILL_TEST_CLIPBOARD_ACCESS` says otherwise: `allowed`, `notAsked`, `asks` or `denied`, or the
    /// path of a file holding one of them, read at each look (so a test can change it while it runs).
    init(server: StreamServer, enabled: Bool, launchID: String, synthetic: Bool,
         fileLimit: Int = ClipboardFiles.defaultLimit,
         environment env: [String: String] = ProcessInfo.processInfo.environment) {
        self.server = server
        self.enabled = enabled
        self.fileLimit = ClipboardFiles.limit(fileLimit)
        self.launchID = launchID
        var lines: [String] = []
        if synthetic {
            let named = env["SILL_TEST_PASTEBOARD"].flatMap { $0.isEmpty ? nil : $0 }
            let name = named ?? "io.github.cuongnq93.sill.test.\(getpid())"
            var access: @Sendable () -> ClipboardPolicy.MacAccess = { .allowed }
            switch env["SILL_TEST_CLIPBOARD_ACCESS"] {
            case nil, "":
                break
            case let spec? where ClipboardPolicy.MacAccess(rawValue: spec) != nil:
                let fixed = ClipboardPolicy.MacAccess(rawValue: spec)!
                access = { fixed }
                lines.append("Test clipboard access: macOS's answer for this host's pasteboard is \(spec).")
            case let spec? where spec.hasPrefix("/"):
                access = {
                    let word = (try? String(contentsOfFile: spec, encoding: .utf8))?.trimmingCharacters(in: .whitespacesAndNewlines)
                    return word.flatMap(ClipboardPolicy.MacAccess.init(rawValue:)) ?? .allowed
                }
                lines.append("Test clipboard access: macOS's answer for this host's pasteboard is read from \(spec) at each look.")
            case let spec?:
                lines.append("SILL_TEST_CLIPBOARD_ACCESS=\(spec) ignored: allowed, notAsked, asks, denied or a file's path.")
            }
            board = Board(name: name, launchID: launchID, access: access)
            testBoardName = name
        } else {
            board = Board(name: nil, launchID: launchID, access: { MacClipboard.access() })
            testBoardName = nil
            if let named = env["SILL_TEST_PASTEBOARD"], !named.isEmpty {
                lines.append("SILL_TEST_PASTEBOARD ignored: only a --synthetic host takes it.")
            }
            if let spec = env["SILL_TEST_CLIPBOARD_ACCESS"], !spec.isEmpty {
                lines.append("SILL_TEST_CLIPBOARD_ACCESS ignored: only a --synthetic host takes it.")
            }
        }
        switch (env["SILL_TEST_CLIPBOARD_LOG"], synthetic) {
        case (nil, _), ("", _):
            testLog = false
        case ("1", true):
            testLog = true
            lines.append("Test clipboard log: each change and each device's text is printed with its size, never its text.")
        case ("1", false):
            testLog = false
            lines.append("SILL_TEST_CLIPBOARD_LOG ignored: only a --synthetic host takes it.")
        case (let value?, _):
            testLog = false
            lines.append("SILL_TEST_CLIPBOARD_LOG=\(value) ignored: 1 turns it on.")
        }
        testHookLine = lines.isEmpty ? nil : lines.joined(separator: "\n")
    }

    // MARK: The setting

    /// Turns sharing on or off at once; true when it changed (the caller sends the lists again). Off
    /// drops every subscription without a line: the devices see the list without `clipboard`.
    @discardableResult
    func setEnabled(_ on: Bool) -> Bool {
        guard on != enabled else { return false }
        enabled = on
        if !on {
            subscribers = [:]
            order = []
            arrivals = [:]
            peers = [:]
            stopFileSessions()
            stopLooking()
        }
        return true
    }

    /// Files on the clipboard: the most this Mac sends or takes of one copy, 0 for Off (Settings ›
    /// General, the CLI's `--clipboard-file-limit`). True when it changed, so the caller sends the
    /// window lists again: `advertised` says 2 only while this Mac takes files. Every subscriber is
    /// told the new number, and a copy crossing while it goes to Off is stopped.
    @discardableResult
    func setFileLimit(_ bytes: Int) -> Bool {
        let value = ClipboardFiles.limit(bytes)
        guard value != fileLimit else { return false }
        let wasAdvertised = advertised
        fileLimit = value
        if value == 0 { stopFileSessions() }
        for id in order {
            guard let who = subscribers[id] else { continue }
            announceFiles(to: who.connection)
        }
        return advertised != wasAdvertised
    }

    /// What this Mac takes of a copy's files, to one subscriber (`ClipboardPolicy.announcement`), so
    /// it holds a copy to the smaller of the two limits. Nothing while this Mac's limit is Off: it is
    /// then a peer of the text generation.
    private func announceFiles(to connection: NWConnection) {
        // Only to a Mac, which said in its own kind 32 that it takes files: an iPhone, an iPad and an
        // Android device would only read it and drop it.
        guard peers[ObjectIdentifier(connection)] != nil else { return }
        send(payload: ClipboardPolicy.announcement(fileLimit: fileLimit), to: [connection])
    }

    private func stopFileSessions() {
        for session in fileSessions.values { session.stop(tell: true) }
        fileSessions = [:]
    }

    /// This Mac's screen locked (true) or unlocked (LockPolicy, docs/locked-mac-plan.md). Locked: the
    /// look stops, so nothing is read, and a device's text is not written; the subscriptions stay.
    /// Unlocked: the look starts again for the subscribers, the change count as it stands taken as seen,
    /// so what was copied while the Mac was locked is never sent.
    func setLocked(_ on: Bool) {
        guard on != locked else { return }
        locked = on
        if on { stopLooking(); stopFileSessions() } else if !subscribers.isEmpty { startLooking() }
    }

    // MARK: A device's message

    /// A kind 32 from `connection`, named `who` for the lines. False when it brought text that was
    /// dropped because this Mac is locked (the coordinator says so, a line a minute at most).
    @discardableResult
    func received(_ payload: Data, from connection: NWConnection, who: String) -> Bool {
        guard enabled else { return true }
        let id = ObjectIdentifier(connection)
        // What it asks first, then the rate, which a stop never meets (ClipboardPolicy.hostReceives).
        let got = ClipboardPolicy.hostReceives(payload, arrivals: arrivals[id] ?? [], now: ProcessInfo.processInfo.systemUptime)
        arrivals[id] = got.kept
        switch got.ask {
        case .subscribe:
            takesFiles(payload, from: id)
            subscribe(connection, who: who)
        case .set(let text):
            takesFiles(payload, from: id)
            subscribe(connection, who: who)
            // Locked: written nowhere and sent to nobody (LockPolicy); the subscription stays.
            guard !paused else { return false }
            board.write(text)
            Stats.shared.bump("clip.recv")
            let others = ClipboardPolicy.forward(to: order, from: id).compactMap { subscribers[$0]?.connection }
            if testLog { print("Test clipboard: \(text.utf8.count) bytes from \(who) set on the pasteboard, sent to \(others.count) other device\(others.count == 1 ? "" : "s").") }
            send(payload: ClipboardPolicy.payload(text: text), to: others)
        case .stop:
            peers[id] = nil
            fileSessions.removeValue(forKey: id)?.stop(tell: false)
            guard let gone = subscribers.removeValue(forKey: id) else { return true }
            order.removeAll { $0 == id }
            print(ClipboardPolicy.Copy.stoppedLine(device: gone.who))
            if subscribers.isEmpty { stopLooking() }
        case .refuse(let why):
            ignored.count(why.rawValue)     // "rate", "tooLong", "undecodable"
        }
        return true
    }

    /// The device left: forgotten without a line.
    func clientLeft(_ connection: NWConnection) {
        let id = ObjectIdentifier(connection)
        arrivals[id] = nil
        peers[id] = nil
        fileSessions.removeValue(forKey: id)?.stop(tell: false)
        guard subscribers.removeValue(forKey: id) != nil else { return }
        order.removeAll { $0 == id }
        if subscribers.isEmpty { stopLooking() }
    }

    /// What a kind 32 says the peer takes of a copy's files (issue #5). A message that says nothing of
    /// them leaves what it last said standing: a Mac's own text (a Paste) carries no `accepts`, and
    /// taking that for "it takes no files" would stop sending it any (found while reading this back).
    /// Only its stop and its leaving forget it.
    private func takesFiles(_ payload: Data, from id: ObjectIdentifier) {
        guard let peer = ClipboardPolicy.peerTakesFiles(payload) else { return }
        peers[id] = peer
    }

    private func subscribe(_ connection: NWConnection, who: String) {
        let id = ObjectIdentifier(connection)
        guard subscribers[id] == nil else { return }
        if let testBoardName, !saidTestBoard {
            saidTestBoard = true
            print("Test clipboard: a pasteboard of this host's own, \(testBoardName), never this Mac's clipboard.")
        }
        subscribers[id] = (connection, who)
        order.append(id)
        print(ClipboardPolicy.Copy.sharesLine(device: who))
        announceFiles(to: connection)      // what this Mac takes of a copy's files
        if !locked { startLooking() }      // locked: the unlock starts it (`setLocked`)
    }

    // MARK: Files on the clipboard (kind 46)

    /// A kind 46 from a device, whose own session answers it. Nothing while this Mac's limit is Off,
    /// while it is locked, or from a connection that never subscribed: a file copy rides on the
    /// clipboard's own subscription.
    func receivedFile(_ payload: Data, from connection: NWConnection, who: String) {
        guard enabled, !paused, fileLimit > 0, peers[ObjectIdentifier(connection)] != nil,
              let message = ClipboardFileMessage.parse(payload) else { return }
        let id = ObjectIdentifier(connection)
        switch message {
        case .offer(let offer):
            fileSession(for: connection, who: who).receiveOffer(offer, ownLimit: fileLimit, peer: who)
            Stats.shared.bump("clip.fileOffer")
        case .chunk(let transfer, let file, let offset, let bytes):
            fileSessions[id]?.receiveChunk(transfer: transfer, file: file, offset: offset, bytes: bytes)
            Stats.shared.bump("clip.fileRecv")
        case .ack(let transfer, let received):
            fileSessions[id]?.acked(transfer: transfer, received: received)
        case .cancel(let cancel):
            fileSessions[id]?.cancelled(cancel)
        }
    }

    /// One session per subscriber that takes files, made when it first needs one. Its sends go on the
    /// server's own paced path for file bytes (`StreamServer.sendClipboardFile`), never counted in
    /// `inflight`, so the picture keeps streaming while a copy crosses.
    private func fileSession(for connection: NWConnection, who: String) -> ClipboardFileSession {
        let id = ObjectIdentifier(connection)
        if let session = fileSessions[id] { return session }
        let server = self.server
        let session = ClipboardFileSession(launch: launchID, side: "host", log: { print($0) }) { [weak connection] payload in
            guard let connection else { return }
            server.sendClipboardFile(payload, to: connection)
        }
        session.onFiles = { [weak self] urls in self?.writeFiles(urls, from: who) }
        fileSessions[id] = session
        return session
    }

    /// A copy's files have arrived whole: their URLs go on this Mac's pasteboard, marked as this
    /// launch's own (so the look never sends them back), with their names as text beside them, as a
    /// Finder copy has.
    private func writeFiles(_ urls: [URL], from who: String) {
        guard !urls.isEmpty, enabled, !paused else { return }
        board.writeFiles(urls)
        Stats.shared.bump("clip.fileRecvDone")
        if testLog { print("Test clipboard: \(urls.count) file(s) from \(who) written to the pasteboard.") }
    }

    // MARK: The pasteboard

    private func startLooking() {
        guard look == nil else { return }
        board.takeAsSeen()             // what is on the clipboard now is never sent
        look = Task { @MainActor [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: .seconds(ClipboardPolicy.lookInterval))
                guard !Task.isCancelled, let board = self?.board else { return }
                // A locked Mac's pasteboard is not read (LockPolicy), even before `setLocked` stops this.
                if self?.paused == true { continue }
                // On the board's queue; the main actor waits for nothing meanwhile.
                let looked = await board.look()
                guard !Task.isCancelled, let self else { return }
                // Locked during the look: what it found goes nowhere (and its change counts as seen).
                if self.paused { continue }
                self.lookedAt(looked)
            }
        }
    }

    private func stopLooking() {
        look?.cancel()
        look = nil
    }

    /// A look: macOS's answer's line when it changed (ClipboardPolicy.accessLine), and a change the
    /// board looked at to every subscriber, when ClipboardPolicy took it.
    private func lookedAt(_ looked: Board.Look) {
        if let line = ClipboardPolicy.accessLine(was: reportedAccess, now: looked.access) { print(line) }
        reportedAccess = looked.access
        guard let (count, decision) = looked.change else { return }
        // A copy with files on it (a Finder copy) goes as files to every subscriber that takes them
        // and is within both limits; every other subscriber gets the text, the file's name, as before.
        let tookFiles = looked.files.isEmpty ? [] : sendFiles(looked.files, change: count)
        let text: Data? = { if case .send(let payload) = decision { return payload }; return nil }()
        switch decision {
        case .send(let payload):
            let to = order.filter { !tookFiles.contains($0) }.compactMap { subscribers[$0]?.connection }
            if testLog { print("Test clipboard: change \(count) sent to \(to.count) device\(to.count == 1 ? "" : "s") (\(payload.count) bytes of JSON).") }
            send(payload: text, to: to)
        case .skip(let why):
            if testLog, tookFiles.isEmpty { print("Test clipboard: change \(count) not sent (\(why.rawValue)).") }
        }
    }

    /// A copy's files to every subscriber that takes them (`ClipboardFiles.decide`, with that
    /// subscriber's own announced limit beside this Mac's): the connections that took them, which get
    /// no text for this copy. One line for a copy that is too large, a folder or too many files, the
    /// text still going, so the name arrives whatever happens.
    private func sendFiles(_ files: [(url: URL, candidate: ClipboardFiles.Candidate)], change: Int) -> Set<ObjectIdentifier> {
        guard enabled, !paused, fileLimit > 0 else { return [] }
        var took: Set<ObjectIdentifier> = []
        var said: Set<String> = []
        for id in order {
            guard let who = subscribers[id], let peer = peers[id] else { continue }
            let session = fileSession(for: who.connection, who: who.who)
            let transfer = session.takeTransferNumber()
            switch ClipboardFiles.decide(files.map(\.candidate), own: fileLimit, peer: peer, transfer: transfer) {
            case .files(let offer):
                session.startSending(files.map(\.url), offer: offer, peer: who.who)
                Stats.shared.bump("clip.fileSent")
                took.insert(id)
                if testLog { print("Test clipboard: change \(change) sent as \(offer.sizes.count) file(s) to \(who.who).") }
            case .text:
                break
            case .tooLarge(let total, let limit):
                say(ClipboardFiles.Copy.tooLarge(total: total, limit: limit, peer: who.who), once: &said)
            case .folder(let name):
                say(ClipboardFiles.Copy.folder(name), once: &said)
            case .tooMany(let n):
                say(ClipboardFiles.Copy.tooMany(n), once: &said)
            }
        }
        return took
    }

    private func say(_ line: String, once said: inout Set<String>) {
        guard said.insert(line).inserted else { return }
        print(line)
    }

    /// The pasteboard, read and written on `queue` alone, in order: a write a device asked for is
    /// done before any later look, so the look always finds it as this host's own (its change count
    /// taken as seen, and its marker naming this launch besides).
    private final class Board: @unchecked Sendable {
        private let queue = DispatchQueue(label: "sill.clipboard", qos: .userInitiated)
        private let board: NSPasteboard
        private let launchID: String
        /// macOS's answer for this pasteboard (MacClipboard.access, or a synthetic host's own).
        private let access: @Sendable () -> ClipboardPolicy.MacAccess
        // On `queue`: the change count the looks have dealt with, the one after this host's own last
        // write, the first look at a change whose pasteboard was still empty (ClipboardPolicy.hostWaits),
        // and macOS's answer at the last look (or when the count was last taken as seen).
        private var seen = 0
        private var ownChangeCount: Int?
        private var firstLook: (count: Int, at: Double)?
        private var lastAccess: ClipboardPolicy.MacAccess?

        /// What a look found: macOS's answer, and a change of the pasteboard with ClipboardPolicy's
        /// decision (nil when the count did not move, the pasteboard was still empty, or nothing was read).
        struct Look {
            let access: ClipboardPolicy.MacAccess
            let change: (count: Int, decision: ClipboardPolicy.HostDecision)?
            /// The files of a copy that has them (a Finder copy), in the pasteboard's order, with
            /// their URLs; empty for a copy of text alone, and for one this host wrote itself or
            /// Universal Clipboard brought, whose data is never read.
            var files: [(url: URL, candidate: ClipboardFiles.Candidate)] = []
        }

        /// `name`: a pasteboard of a synthetic host's own; nil, the Mac's.
        init(name: String?, launchID: String, access: @escaping @Sendable () -> ClipboardPolicy.MacAccess) {
            board = name.map { NSPasteboard(name: NSPasteboard.Name($0)) } ?? .general
            self.launchID = launchID
            self.access = access
        }

        /// The change count as it stands is seen: what is on the clipboard now is never sent. While
        /// macOS does not allow every read, nothing is read: the first look it allows takes it then.
        func takeAsSeen() {
            queue.async {
                let now = self.access()
                self.lastAccess = now
                if ClipboardPolicy.hostLooks(now) { self.seen = self.board.changeCount }
            }
        }

        /// One look: macOS's answer, then, while it allows every read and the change count moved,
        /// ClipboardPolicy's decision from the items' types, the marker and the text read only when it
        /// needs them.
        func look() async -> Look {
            await withCheckedContinuation { done in
                queue.async { done.resume(returning: self.lookNow()) }
            }
        }

        private func lookNow() -> Look {
            let access = self.access()
            let step = ClipboardPolicy.accessStep(was: lastAccess, now: access)
            lastAccess = access
            switch step {
            case .wait:
                return Look(access: access, change: nil)
            case .takeAsSeen:
                // Allowed again: what was copied while macOS asked or denied is never sent.
                seen = board.changeCount
                firstLook = nil
                return Look(access: access, change: nil)
            case .look:
                break
            }
            let count = board.changeCount
            guard count != seen else { return Look(access: access, change: nil) }
            let types = (board.pasteboardItems ?? []).flatMap { $0.types.map(\.rawValue) }
            // Cleared and not yet written: look again (the write does not move the count).
            let now = ProcessInfo.processInfo.systemUptime
            if firstLook?.count != count { firstLook = (count, now) }
            if ClipboardPolicy.hostWaits(types: types, firstLook: firstLook?.at ?? now, now: now) {
                return Look(access: access, change: nil)
            }
            seen = count
            let own = NSPasteboard.PasteboardType(ClipboardPolicy.ownType)
            let decision = ClipboardPolicy.hostDecides(types: types, changeCount: count, ownChangeCount: ownChangeCount,
                                                       launchID: launchID,
                                                       ownMarker: { self.board.string(forType: own) },
                                                       text: { self.board.string(forType: .string) })
            // A copy this host wrote, or one Universal Clipboard brought, is never read further.
            switch decision {
            case .skip(.own), .skip(.remote): return Look(access: access, change: (count, decision))
            default: return Look(access: access, change: (count, decision), files: readFiles())
            }
        }

        /// The copy's file URLs and their sizes (`ClipboardFiles.Candidate`). Empty for a copy with no
        /// file URLs on it; a URL that cannot be read is left out, so a copy with one is never sent
        /// whole and the names go as text instead.
        private func readFiles() -> [(url: URL, candidate: ClipboardFiles.Candidate)] {
            let options: [NSPasteboard.ReadingOptionKey: Any] = [.urlReadingFileURLsOnly: true]
            guard let urls = board.readObjects(forClasses: [NSURL.self], options: options) as? [URL],
                  !urls.isEmpty else { return [] }
            var out: [(url: URL, candidate: ClipboardFiles.Candidate)] = []
            for url in urls where url.isFileURL {
                let values = try? url.resourceValues(forKeys: [.fileSizeKey, .isDirectoryKey, .isPackageKey])
                let directory = (values?.isDirectory ?? false) || (values?.isPackage ?? false)
                let size = values?.fileSize ?? 0
                guard directory || values?.fileSize != nil else { return [] }
                out.append((url, ClipboardFiles.Candidate(name: url.lastPathComponent, size: size,
                                                          isDirectory: directory)))
            }
            return out
        }

        /// Files that arrived from the other Mac, for this Mac only (`.currentHostOnly`), marked as
        /// this launch's own so the look never sends them back, with their names as text beside them,
        /// as a Finder copy carries them.
        func writeFiles(_ urls: [URL]) {
            queue.sync {
                self.board.prepareForNewContents(with: .currentHostOnly)
                var items: [NSPasteboardItem] = []
                for (index, url) in urls.enumerated() {
                    let item = NSPasteboardItem()
                    item.setString(url.absoluteString, forType: .fileURL)
                    if index == 0 {
                        item.setString(urls.map { $0.lastPathComponent }.joined(separator: "\n"), forType: .string)
                        item.setString(self.launchID, forType: NSPasteboard.PasteboardType(ClipboardPolicy.ownType))
                    }
                    items.append(item)
                }
                self.board.writeObjects(items)
                let count = self.lastAccess.map(ClipboardPolicy.hostLooks) == false ? self.seen : self.board.changeCount
                self.ownChangeCount = count
                self.seen = count
            }
        }

        /// A device's text, for this Mac only, marked as this launch's, its change count kept. Written
        /// whatever macOS says of reads: writing needs no leave. Synchronous (the review of #242): the
        /// main actor, which handles each device's messages in order, returns from `received` only once
        /// the pasteboard holds the text, so the ⌘V a device sends after it (paste right away, 50 ms
        /// after the receipt the network queue echoed at once) always pastes it. Written asynchronously,
        /// as before, a main actor busy as the text arrived (a host's first stream start held it 70 to
        /// 150 ms) took the text and the keys back to back: V's key came within half a millisecond of the
        /// write's end and before it in 4 of 25 pastes on loopback, where with the main actor free it
        /// came 50 to 66 ms after. The cost: the write (about a millisecond) and a look the queue is in
        /// the middle of. Nothing on this queue ever waits for the main actor, so it cannot deadlock.
        func write(_ text: String) {
            queue.sync {
                let prepared = OwnCopy.write(text, to: self.board, launchID: self.launchID)
                // The count after it: read back while macOS allows reads, as the looks do; else the one
                // the write began with, which the write itself does not move.
                let count = self.lastAccess.map(ClipboardPolicy.hostLooks) == false ? prepared : self.board.changeCount
                self.ownChangeCount = count
                self.seen = count
            }
        }
    }

    private func send(payload: Data?, to connections: [NWConnection]) {
        guard let payload, !connections.isEmpty else { return }
        let message = StreamMessage(kind: .clipboard, timestamp: Date().timeIntervalSince1970, isKeyframe: false, payload: payload)
        server.send(each: connections.map { ($0, message) })
        for _ in connections { Stats.shared.bump("clip.sent") }
    }
}

/// macOS's paste privacy for this Mac's clipboard (ClipboardPolicy.MacAccess; macOS 15.4 and later),
/// for HostClipboard's looks and Sill.app's Settings › General. `access` reads NSPasteboard.general's
/// `accessBehavior` alone, which never brings macOS's alert and reads nothing of the clipboard.
package enum MacClipboard {
    package static func access() -> ClipboardPolicy.MacAccess {
        if #available(macOS 15.4, *) {
            return ClipboardPolicy.macAccess(raw: NSPasteboard.general.accessBehavior.rawValue)
        }
        return ClipboardPolicy.macAccess(raw: nil)
    }

    /// Settings › General's Allow in System Settings while macOS has not asked about Sill yet
    /// (`notAsked`): one read of the clipboard, made because the person clicked, so that macOS asks
    /// about Sill and lists it under Paste from Other Apps. What it read is dropped at once and never
    /// leaves this process. Off the main thread, which macOS's alert would hold until it is answered;
    /// `then` runs on the main queue afterwards. Never from a look.
    package static func askOnce(then done: @escaping @Sendable () -> Void) {
        DispatchQueue.global(qos: .userInitiated).async {
            _ = NSPasteboard.general.string(forType: .string)
            DispatchQueue.main.async(execute: done)
        }
    }
}
