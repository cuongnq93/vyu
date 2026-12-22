import Foundation
import StreamProtocol

/// One connection's file copies, both ways (kind 46, `ClipboardFiles`; issue #5). The same code runs
/// on the Mac being viewed (HostClipboard) and in Sill.app's viewer (StreamClient+MacClipboard),
/// which compiles this very file through a symlink: the two are peers here, and a copy goes the same
/// way whichever Mac made it. Foundation only; the pasteboard and the wire are the owner's.
///
/// Sending: `startSending` opens the files and sends the offer, then chunks while the window
/// (`ClipboardFiles.windowBytes`) allows; each ack from the other end lets the next ones go, so the
/// host's queue to a device never holds more than the window (the picture keeps streaming) and the
/// viewer's connection never swallows a gigabyte. A file that changes or goes mid-copy cancels it.
///
/// Receiving: `receiveOffer` makes the folder and the empty files, every chunk is checked against the
/// offer (in order, within each file's size) before a byte is written, and the last one hands the
/// URLs back for the pasteboard. Anything out of order or too long cancels the copy and deletes what
/// came: a half file is never offered.
///
/// One copy each way at a time. A new offer replaces whatever was coming; a new copy on this Mac
/// replaces whatever was going.
///
/// Threading: its own serial queue, where the disk reads and writes happen, so neither end's main
/// thread waits for a file. Every call may come from any thread; `onProgress` and `onFiles` come back
/// on the main queue.
final class ClipboardFileSession: @unchecked Sendable {
    /// Sends one kind 46 payload to the other end. Called on this session's queue.
    private let sendPayload: (Data) -> Void
    /// One line in this Mac's log. On the main queue.
    private let log: (String) -> Void
    /// A copy has arrived whole: its files, in the offer's order, for the pasteboard. On the main queue.
    var onFiles: (([URL]) -> Void)?
    /// What to show while a copy crosses, and nil when none does. On the main queue.
    var onProgress: ((ClipboardFiles.Progress?) -> Void)?

    private let queue = DispatchQueue(label: "sill.clipboard.files", qos: .userInitiated)
    private let store: ClipboardFileStore
    /// On `queue`: the copy going out and the one coming in.
    private var sender: ClipboardFiles.Sender?
    private var senderFiles = 0
    private var receiver: ClipboardFiles.Receiver?
    private var receiverFiles = 0
    /// The number of the next copy this Mac sends, under a lock of its own and not the work queue, so
    /// the main thread never waits behind a copy being read from disk. Within UInt32, so the wire
    /// never truncates it.
    private let counter = NSLock()
    private var nextTransfer = 1
    /// The name of the Mac at the other end, for the lines.
    private var peerName = "the other Mac"
    /// When progress was last shown (`progress`). On `queue`.
    private var lastProgressAt: TimeInterval = 0

    /// `side`: "host" or "viewer", which in Sill.app are one process with one launch ID.
    init(launch: String, side: String, log: @escaping (String) -> Void, send: @escaping (Data) -> Void) {
        store = ClipboardFileStore(launch: launch, side: side)
        self.log = log
        self.sendPayload = send
    }

    /// The next copy's number, taken before the offer is built (the offer carries it).
    func takeTransferNumber() -> Int {
        counter.lock(); defer { counter.unlock() }
        let n = nextTransfer
        nextTransfer = n < 0x7fff_ffff ? n + 1 : 1
        return n
    }

    // MARK: Sending

    /// Starts a copy: the offer goes, then its chunks. `urls` are in the offer's order. Nothing is sent
    /// when a file cannot be read (and the caller falls back to the copy's text).
    func startSending(_ urls: [URL], offer: FileOffer, peer: String) {
        queue.async { [self] in
            peerName = peer
            stopSendingLocked(reason: nil)
            guard let transfer = offer.transfer, store.openForSending(urls) else {
                report("Clipboard: a file could not be read, so nothing was sent to \(peer).")
                return
            }
            let sizes = offer.sizes
            sender = ClipboardFiles.Sender(transfer: transfer, sizes: sizes)
            senderFiles = sizes.count
            sendPayload(ClipboardFileMessage.offer(offer).serialized())
            report(ClipboardFiles.Copy.sending(sizes.count, bytes: sizes.reduce(0, +), to: peer))
            pump()
        }
    }

    /// The other end says how much it has written: the window moves and the next chunks go.
    func acked(transfer: Int, received: Int) {
        queue.async { [self] in
            guard var s = sender, s.transfer == transfer else { return }
            guard s.ack(received) else {
                cancelSending(reason: "outOfOrder", say: "the other Mac answered with nonsense")
                return
            }
            sender = s
            if s.isComplete {
                let files = senderFiles
                stopSendingLocked(reason: nil)
                report(ClipboardFiles.Copy.done(files, way: .sending, peer: peerName))
                progress(nil)
                return
            }
            pump()
        }
    }

    /// On `queue`: hands the transport every chunk the window allows.
    private func pump() {
        guard var s = sender else { return }
        while let chunk = s.next() {
            guard let bytes = store.read(file: chunk.file, offset: chunk.offset, length: chunk.length) else {
                sender = s
                cancelSending(reason: "gone", say: "a file changed while it was being copied")
                return
            }
            sendPayload(ClipboardFileMessage.chunk(transfer: s.transfer, file: chunk.file,
                                                   offset: chunk.offset, bytes: bytes).serialized())
        }
        sender = s
        progress(ClipboardFiles.Progress(way: .sending, files: senderFiles, done: s.acked, total: s.total))
    }

    /// On `queue`: stops the copy going out, telling the other end when there is a reason.
    private func stopSendingLocked(reason: String?) {
        if let reason, let s = sender {
            sendPayload(ClipboardFileMessage.cancel(FileCancel(transfer: s.transfer, reason: reason)).serialized())
        }
        sender = nil
        senderFiles = 0
        store.closeReading()
    }

    private func cancelSending(reason: String, say: String) {
        stopSendingLocked(reason: reason)
        report(ClipboardFiles.Copy.cancelled(say, peer: peerName))
        progress(nil)
    }

    // MARK: Receiving

    /// An offer from the other end. The other end is told and nothing is written when this Mac will not
    /// take it (over its own limit, too many files, or the folder could not be made). On the queue, so
    /// the files are made off the main thread.
    func receiveOffer(_ offer: FileOffer, ownLimit: Int, peer: String) {
        queue.async { [self] in
            peerName = peer
            stopReceivingLocked(reason: nil)
            guard ClipboardFiles.takesOffer(offer, own: ownLimit), let transfer = offer.transfer else {
                sendPayload(ClipboardFileMessage.cancel(FileCancel(transfer: offer.transfer, reason: "refused")).serialized())
                report(ClipboardFiles.Copy.cancelled("it is larger than this Mac’s limit, \(ClipboardFiles.limitWord(ownLimit))", peer: peer))
                return
            }
            let sizes = offer.sizes
            guard store.openForReceiving(transfer: transfer, names: (offer.files ?? []).map { $0.name ?? "file" }) != nil else {
                sendPayload(ClipboardFileMessage.cancel(FileCancel(transfer: transfer, reason: "refused")).serialized())
                report(ClipboardFiles.Copy.cancelled("this Mac could not make the files", peer: peer))
                return
            }
            receiver = ClipboardFiles.Receiver(transfer: transfer, sizes: sizes)
            receiverFiles = sizes.count
            report(ClipboardFiles.Copy.receiving(sizes.count, bytes: sizes.reduce(0, +), from: peer))
            progress(ClipboardFiles.Progress(way: .receiving, files: sizes.count, done: 0, total: sizes.reduce(0, +)))
        }
    }

    /// One chunk. Written when the rule takes it, acknowledged, and the copy's URLs handed on once it
    /// is whole. Anything else stops the copy.
    func receiveChunk(transfer: Int, file: Int, offset: Int, bytes: Data) {
        queue.async { [self] in
            guard var r = receiver else { return }
            switch r.take(transfer: transfer, file: file, offset: offset, bytes: bytes.count) {
            case .refuse(let why):
                guard why != .unknown else { return }       // a chunk of a copy already stopped
                receiver = r
                cancelReceiving(reason: why.rawValue, say: "the bytes did not arrive in order")
            case .take(let ack, let done):
                guard store.write(file: file, offset: offset, bytes: bytes) else {
                    receiver = r
                    cancelReceiving(reason: "refused", say: "this Mac could not write them")
                    return
                }
                receiver = r
                sendPayload(ClipboardFileMessage.ack(transfer: transfer, received: ack).serialized())
                guard done else {
                    progress(ClipboardFiles.Progress(way: .receiving, files: receiverFiles, done: ack, total: r.total))
                    return
                }
                let urls = store.finishReceiving()
                let files = receiverFiles
                receiver = nil
                receiverFiles = 0
                let peer = peerName
                DispatchQueue.main.async { [weak self] in
                    self?.log(ClipboardFiles.Copy.done(files, way: .receiving, peer: peer))
                    self?.onFiles?(urls)
                    self?.onProgress?(nil)
                }
            }
        }
    }

    /// On `queue`: stops the copy coming in and deletes what came of it.
    private func stopReceivingLocked(reason: String?) {
        if let reason, let r = receiver {
            sendPayload(ClipboardFileMessage.cancel(FileCancel(transfer: r.transfer, reason: reason)).serialized())
        }
        receiver = nil
        receiverFiles = 0
        store.closeWriting()
    }

    private func cancelReceiving(reason: String, say: String) {
        stopReceivingLocked(reason: reason)
        report(ClipboardFiles.Copy.cancelled(say, peer: peerName))
        progress(nil)
    }

    // MARK: Either way

    /// A cancel from the other end.
    func cancelled(_ cancel: FileCancel) {
        queue.async { [self] in
            let n = cancel.transfer
            if let s = sender, n == nil || n == s.transfer {
                stopSendingLocked(reason: nil)
                report(ClipboardFiles.Copy.cancelled(cancel.message ?? "the other Mac stopped it", peer: peerName))
                progress(nil)
            }
            if let r = receiver, n == nil || n == r.transfer {
                stopReceivingLocked(reason: nil)
                report(ClipboardFiles.Copy.cancelled(cancel.message ?? "the other Mac stopped it", peer: peerName))
                progress(nil)
            }
        }
    }

    /// The person asked for it to stop (the viewer's Cancel), or the session ended, or the peer stopped
    /// sharing: both ways stop, the other end is told while `tell` and nothing of a half copy is kept.
    func stop(tell: Bool) {
        queue.async { [self] in
            let had = sender != nil || receiver != nil
            stopSendingLocked(reason: tell ? "stopped" : nil)
            stopReceivingLocked(reason: tell ? "stopped" : nil)
            if had {
                report(ClipboardFiles.Copy.cancelled("it was cancelled", peer: peerName))
                progress(nil)
            }
        }
    }

    private func report(_ line: String) {
        DispatchQueue.main.async { [weak self] in self?.log(line) }
    }

    /// What to show while a copy crosses, at most ten times a second: a chunk is acknowledged about a
    /// hundred times a second on a fast link, and a @Published value changed that often would redraw the
    /// Settings popover for nothing. The end of a copy (nil) always goes.
    private func progress(_ p: ClipboardFiles.Progress?) {
        if let p, p.done < p.total {
            let now = ProcessInfo.processInfo.systemUptime
            guard now - lastProgressAt >= 0.1 else { return }
            lastProgressAt = now
        } else {
            lastProgressAt = 0
        }
        DispatchQueue.main.async { [weak self] in self?.onProgress?(p) }
    }
}
