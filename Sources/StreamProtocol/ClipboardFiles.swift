import Foundation

/// Files on the clipboard between two Macs (kind 46; issue #5, docs/clipboard-plan.md, "Files between
/// two Macs"). A file copied in Finder on one Mac is pasted as that file in Finder on the other. The
/// clipboard's second generation: `WindowList.clipboard` 2, and a peer says in its kind 32 what it
/// takes (`Clipboard.accepts`, `maxFileBytes`). A peer from before, an iPhone or an Android device,
/// says nothing of files, is never sent one, and keeps getting the file's name as text, as it always
/// did (CLAUDE.md's compatibility floor).
///
/// Why the bytes are pushed as the copy is made, and not fetched when the other side pastes: a
/// pasteboard promise must hand the pasting app a `public.file-url` of a file that is already there,
/// so a lazy fetch happens inside the paste, with the pasting app blocked and nothing on screen.
/// Measured here (a lazy `NSPasteboardItemDataProvider` on a named test pasteboard, read from another
/// process): the pasteboard server waits for the provider without a timeout, 40 s served in full,
/// with the reader blocked throughout; and the provider runs on the owner's main thread, which in
/// Sill.app also carries the host and every device's input. Pushing puts the wait in Sill, where it
/// has a window, a progress line and a Cancel, and makes the paste itself instant. The cost, bytes
/// crossing for a copy nobody pastes, is what the limit at each end is for.
///
/// Pure: Foundation only. `Tests/checks/clipboard-files` checks it with StreamProtocol's sources.
public enum ClipboardFiles {
    /// `WindowList.clipboard` from a host that takes and sends files as well as text. In this
    /// repository 2 is files (upstream's reserved image generation never landed here).
    public static let generation = 2

    // MARK: What crosses

    /// One chunk's bytes. Far under `StreamMessage.maxClientPayload` (1 MiB), the cap on anything a
    /// client sends a host, so the same message goes either way; it is also `MessageReader.piece`, the
    /// most the device's reader asks for in one read.
    public static let chunkBytes = 256 * 1024
    /// The most a sender keeps unacknowledged. The receiver acks every chunk it has written, and the
    /// sender sends while `sent - acked` is within this, so neither end queues a whole file: the host's
    /// `pendingBytes` stays bounded (the picture keeps streaming) and the viewer's connection does not
    /// swallow a gigabyte. Over a 100 ms link it still allows 20 MB a second.
    public static let windowBytes = 2 * 1024 * 1024
    /// The most files one copy carries.
    public static let maxFiles = 64
    /// The longest name a file is offered under, in UTF-8 bytes.
    public static let maxNameBytes = 255
    /// The most a limit may be: 1 GB (the owner's decision on issue #5).
    public static let maxLimit = 1 << 30
    /// The limit unless it is changed, at both ends: modest enough that a copy nobody meant to send
    /// costs little over a remote link, large enough for the documents, pictures and clips a person
    /// copies between their own Macs.
    public static let defaultLimit = 64 << 20
    /// What Settings offers, smallest first; 0 is Off (files are never sent or taken, and a copy's
    /// name goes as text, as it did before this change).
    public static let limitSteps = [0, 1 << 20, 8 << 20, 32 << 20, defaultLimit, 256 << 20, 512 << 20, maxLimit]

    /// A stored or typed limit as it is used: nothing becomes the default, anything else is held to
    /// 0…`maxLimit`.
    public static func limit(_ raw: Int?) -> Int {
        guard let raw else { return defaultLimit }
        return min(max(raw, 0), maxLimit)
    }

    /// "64 MB", "1 GB", "Off": a limit in Settings and in the lines.
    public static func limitWord(_ bytes: Int) -> String {
        guard bytes > 0 else { return "Off" }
        if bytes >= 1 << 30 { return "\(bytes >> 30) GB" }
        if bytes >= 1 << 20 { return "\(bytes >> 20) MB" }
        return "\(max(1, bytes >> 10)) KB"
    }

    /// What the peer on the other end of a connection takes, from its kind 32 (`Clipboard.accepts`,
    /// `maxFileBytes`). A peer that says nothing of files is not one of these.
    public struct Peer: Equatable, Sendable {
        /// The most it takes in one copy, held to 0…`maxLimit`; 0 is a peer whose own limit is Off.
        public var maxFileBytes: Int
        public init(maxFileBytes: Int) { self.maxFileBytes = maxFileBytes }
    }

    /// The limit a copy is judged against: the smaller of this Mac's and the peer's. A peer that never
    /// said (nil) takes no files, so nothing is sent.
    public static func effectiveLimit(own: Int, peer: Peer?) -> Int {
        guard let peer else { return 0 }
        return min(own, peer.maxFileBytes)
    }

    // MARK: What a copy becomes

    /// One file of a copy, as the sender reads it off the pasteboard.
    public struct Candidate: Equatable, Sendable {
        public var name: String
        public var size: Int
        /// A folder, or a package (an app, a Keynote document): not sent in this generation.
        public var isDirectory: Bool
        public init(name: String, size: Int, isDirectory: Bool = false) {
            self.name = name; self.size = size; self.isDirectory = isDirectory
        }
    }

    /// What a copy with file URLs on it becomes.
    public enum Decision: Equatable, Sendable {
        /// Send this offer, then its chunks. The copy's text is not sent with it: the receiver writes
        /// the names beside the files, as Finder's own copy does.
        case files(FileOffer)
        /// Nothing of the files; the copy's text goes as it always did (the file's name).
        case text
        /// Over the limit (`effectiveLimit`): nothing is sent, the person is told, and the text still
        /// goes, so the name still arrives.
        case tooLarge(total: Int, limit: Int)
        /// A folder or a package among them: not sent in this generation.
        case folder(String)
        /// More than `maxFiles`.
        case tooMany(Int)
    }

    /// What to do with a copy's files. `peer` nil is a peer that takes none (every device before this
    /// change, every iPhone and Android device): the text goes, as it always did.
    public static func decide(_ candidates: [Candidate], own: Int, peer: Peer?, transfer: Int) -> Decision {
        guard !candidates.isEmpty else { return .text }
        let limit = effectiveLimit(own: own, peer: peer)
        guard limit > 0 else { return .text }
        if let folder = candidates.first(where: { $0.isDirectory }) { return .folder(folder.name) }
        guard candidates.count <= maxFiles else { return .tooMany(candidates.count) }
        let total = candidates.reduce(0) { $0 + max(0, $1.size) }
        guard total <= limit else { return .tooLarge(total: total, limit: limit) }
        let files = candidates.map { FileItem(name: safeName($0.name), size: max(0, $0.size)) }
        return .files(FileOffer(transfer: transfer, files: files))
    }

    /// A name as it is written on the receiving Mac: its last path component alone, with "/" and ":"
    /// out and "." and ".." refused, held to `maxNameBytes` with its extension kept. A hostile peer
    /// cannot name a path with this ("../../.ssh/authorized_keys" becomes "authorized_keys"), and the
    /// receiver writes only inside the transfer's own folder besides.
    public static func safeName(_ raw: String) -> String {
        var name = raw.components(separatedBy: "/").last ?? ""
        name = name.replacingOccurrences(of: ":", with: "-")
        name = name.replacingOccurrences(of: "\0", with: "")
        if name.isEmpty || name == "." || name == ".." { name = "file" }
        guard name.utf8.count > maxNameBytes else { return name }
        // Too long: keep the extension and cut the stem, by characters so the UTF-8 never splits.
        let dot = name.lastIndex(of: ".")
        let ext = dot.map { String(name[$0...]) } ?? ""
        let stem = dot.map { String(name[name.startIndex..<$0]) } ?? name
        var kept = ""
        let room = maxNameBytes - min(ext.utf8.count, maxNameBytes - 1)
        for ch in stem {
            if kept.utf8.count + String(ch).utf8.count > room { break }
            kept.append(ch)
        }
        return (kept.isEmpty ? "file" : kept) + ext
    }

    /// A name that is already taken in the folder: "report.pdf" → "report 2.pdf" → "report 3.pdf".
    public static func unique(_ name: String, taken: Set<String>) -> String {
        guard taken.contains(name) else { return name }
        let dot = name.lastIndex(of: ".")
        let ext = dot.map { String(name[$0...]) } ?? ""
        let stem = dot.map { String(name[name.startIndex..<$0]) } ?? name
        for n in 2...999 {
            let candidate = "\(stem) \(n)\(ext)"
            if !taken.contains(candidate) { return candidate }
        }
        return name
    }

    // MARK: Sending

    /// One chunk to read and send.
    public struct Chunk: Equatable, Sendable {
        public var file: Int
        public var offset: Int
        public var length: Int
        public init(file: Int, offset: Int, length: Int) { self.file = file; self.offset = offset; self.length = length }
    }

    /// The sender's side of a transfer: which chunk goes next, how much is unacknowledged, and when it
    /// is done. Chunks go in order, file by file, and the window (`windowBytes`) holds back the next
    /// one until the receiver has acknowledged enough, so neither end queues the whole copy.
    public struct Sender: Equatable, Sendable {
        public let transfer: Int
        public let sizes: [Int]
        public let total: Int
        /// The bytes handed to the transport so far.
        public private(set) var sent = 0
        /// The bytes the receiver says it has written.
        public private(set) var acked = 0
        private var file = 0
        private var offset = 0

        public init(transfer: Int, sizes: [Int]) {
            self.transfer = transfer
            self.sizes = sizes.map { max(0, $0) }
            self.total = self.sizes.reduce(0, +)
            skipEmpty()
        }

        /// Everything the receiver asked for has been written there.
        public var isComplete: Bool { acked >= total }
        /// Everything has been handed to the transport.
        public var allSent: Bool { sent >= total }

        private mutating func skipEmpty() {
            while file < sizes.count, offset >= sizes[file] { file += 1; offset = 0 }
        }

        /// The next chunk, or nil while the window is full or nothing is left. Call again after every
        /// `ack` and after every chunk sent.
        public mutating func next() -> Chunk? {
            skipEmpty()
            guard file < sizes.count else { return nil }
            // The window is the third term: nothing goes past `windowBytes` unacknowledged, and a
            // chunk that would is cut short, or is nothing at all and the sender waits for an ack.
            let length = min(chunkBytes, sizes[file] - offset, windowBytes - (sent - acked))
            guard length > 0 else { return nil }
            let chunk = Chunk(file: file, offset: offset, length: length)
            offset += length
            sent += length
            skipEmpty()
            return chunk
        }

        /// The receiver's running count of what it has written. False for a count that goes backwards
        /// or past what was sent: a broken or hostile peer, and the transfer is cancelled.
        public mutating func ack(_ received: Int) -> Bool {
            guard received >= acked, received <= sent else { return false }
            acked = received
            return true
        }
    }

    // MARK: Receiving

    public enum Refusal: String, Equatable, Sendable {
        /// A chunk of another transfer, or one with no offer before it.
        case unknown
        /// Not the next bytes of the transfer (TCP keeps order, so this is a broken or hostile peer).
        case outOfOrder
        /// More bytes than the file's size, or a file this offer does not have.
        case tooMuch
        /// An offer this Mac will not take: over its limit, too many files, or one that does not decode.
        case refused
    }

    /// The receiver's side: the bytes must come in order, file by file, and no file may grow past the
    /// size its offer gave. Nothing here touches the disk; the caller writes what `take` accepts.
    public struct Receiver: Equatable, Sendable {
        public let transfer: Int
        public let sizes: [Int]
        public let total: Int
        /// The bytes written so far, which is what the ack carries.
        public private(set) var received = 0
        private var file = 0
        private var offset = 0

        public init(transfer: Int, sizes: [Int]) {
            self.transfer = transfer
            self.sizes = sizes.map { max(0, $0) }
            self.total = self.sizes.reduce(0, +)
            skipEmpty()
        }

        public var isComplete: Bool { received >= total }

        private mutating func skipEmpty() {
            while file < sizes.count, offset >= sizes[file] { file += 1; offset = 0 }
        }

        public enum Step: Equatable, Sendable {
            /// Write these bytes at that place, then ack `received` (and the copy is done when `done`).
            case take(ack: Int, done: Bool)
            case refuse(Refusal)
        }

        /// A chunk as it arrived. `transfer`, `file` and `offset` are the chunk's own, checked against
        /// what the offer said.
        public mutating func take(transfer: Int, file: Int, offset: Int, bytes: Int) -> Step {
            guard transfer == self.transfer else { return .refuse(.unknown) }
            skipEmpty()
            guard self.file < sizes.count else { return .refuse(.tooMuch) }
            guard file == self.file, offset == self.offset else { return .refuse(.outOfOrder) }
            guard bytes > 0, bytes <= chunkBytes else { return .refuse(.tooMuch) }
            guard self.offset + bytes <= sizes[self.file] else { return .refuse(.tooMuch) }
            self.offset += bytes
            received += bytes
            skipEmpty()
            return .take(ack: received, done: isComplete)
        }
    }

    /// Whether this Mac takes an offer at all (its own limit alone: the peer has already applied the
    /// one this Mac announced, and an offer past it is a peer that ignored it).
    public static func takesOffer(_ offer: FileOffer, own: Int) -> Bool {
        guard own > 0, let files = offer.files, !files.isEmpty, files.count <= maxFiles,
              offer.transfer != nil else { return false }
        let sizes = files.map { max(0, $0.size ?? 0) }
        return sizes.reduce(0, +) <= own
    }

    // MARK: Progress

    /// What each end shows while a copy crosses.
    public struct Progress: Equatable, Sendable {
        public enum Way: String, Equatable, Sendable { case sending, receiving }
        public var way: Way
        public var files: Int
        public var done: Int
        public var total: Int
        public init(way: Way, files: Int, done: Int, total: Int) {
            self.way = way; self.files = files; self.done = done; self.total = total
        }
        /// 0 to 1.
        public var fraction: Double { total > 0 ? min(1, Double(done) / Double(total)) : 1 }
    }

    // MARK: Words

    public enum Copy {
        /// "3 files", "1 file".
        public static func fileCount(_ n: Int) -> String { n == 1 ? "1 file" : "\(n) files" }

        /// The line each end logs when a copy's files start crossing.
        public static func sending(_ n: Int, bytes: Int, to peer: String) -> String {
            "Clipboard: sending \(fileCount(n)) (\(limitWord(bytes))) to \(peer)."
        }
        public static func receiving(_ n: Int, bytes: Int, from peer: String) -> String {
            "Clipboard: receiving \(fileCount(n)) (\(limitWord(bytes))) from \(peer)."
        }
        public static func done(_ n: Int, way: Progress.Way, peer: String) -> String {
            way == .sending ? "Clipboard: \(fileCount(n)) sent to \(peer)."
                            : "Clipboard: \(fileCount(n)) from \(peer) \(n == 1 ? "is" : "are") ready to paste."
        }
        public static func cancelled(_ reason: String, peer: String) -> String {
            "Clipboard: the file copy with \(peer) stopped: \(reason)."
        }

        /// Why a copy's files were not sent, said to the person who copied them. The name still goes
        /// as text in every one of these.
        public static func tooLarge(total: Int, limit: Int, peer: String) -> String {
            limit == 0
                ? "Too large to send: \(peer) takes no files."
                : "Too large to send: \(limitWord(total)) of files, and the limit with \(peer) is \(limitWord(limit)). Raise it in Settings on both Macs."
        }
        public static func folder(_ name: String) -> String {
            "Folders aren’t copied yet: “\(name)” wasn’t sent. Its name went as text."
        }
        public static func tooMany(_ n: Int) -> String {
            "Too many files to send: \(n), and the most is \(maxFiles). Their names went as text."
        }

        // Settings, both Macs.
        public static let settingTitle = "Files on the clipboard"
        /// Settings › General on the Mac being viewed, and the viewer's Settings popover.
        public static func settingFootnote(_ limit: Int, peerWord: String) -> String {
            limit == 0
                ? "Off: a file copied here goes to \(peerWord) as its name alone, and files copied there are not taken."
                : "A file copied in the Finder here can be pasted on \(peerWord), and the other way round, up to \(limitWord(limit)) a copy. Both Macs have this limit, and the smaller one counts. Folders are not copied yet."
        }
    }
}

/// One file of an offer (kind 46, type 1). JSON; every field optional, as HostSettings.swift's rules
/// ask, so a later generation can add one.
public struct FileItem: Codable, Hashable, Sendable {
    /// The name to write it under; the receiver reads it through `ClipboardFiles.safeName` all the same.
    public var name: String?
    /// Its length in bytes.
    public var size: Int?
    public init(name: String? = nil, size: Int? = nil) { self.name = name; self.size = size }
}

/// Kind 46, type 1: the files a copy carries, sent before their first chunk.
public struct FileOffer: Codable, Hashable, Sendable {
    /// This sender's number for the copy, rising, within UInt32. A new offer replaces whatever was
    /// crossing the same way.
    public var transfer: Int?
    public var files: [FileItem]?
    public init(transfer: Int? = nil, files: [FileItem]? = nil) { self.transfer = transfer; self.files = files }

    /// The sizes, as both ends count them.
    public var sizes: [Int] { (files ?? []).map { max(0, $0.size ?? 0) } }
    public var total: Int { sizes.reduce(0, +) }
}

/// Kind 46, type 3: either end stops a copy.
public struct FileCancel: Codable, Hashable, Sendable {
    public var transfer: Int?
    /// Why, in a word a build may not know (`ClipboardFiles.Refusal`'s, "stopped", "gone"): a string,
    /// never an enum.
    public var reason: String?
    /// What the other side shows its person, when there is something to say.
    public var message: String?
    public init(transfer: Int? = nil, reason: String? = nil, message: String? = nil) {
        self.transfer = transfer; self.reason = reason; self.message = message
    }
}

/// A kind 46 payload. The first byte says which; a reader skips a type it does not know, as kind 43's
/// does. Binary for the chunk and the ack, JSON for the offer and the cancel.
///
///     type 1 offer   JSON FileOffer
///     type 2 chunk   transfer UInt32 · file UInt16 · offset UInt64 · bytes
///     type 3 cancel  JSON FileCancel
///     type 4 ack     transfer UInt32 · received UInt64
public enum ClipboardFileMessage: Equatable, Sendable {
    case offer(FileOffer)
    case chunk(transfer: Int, file: Int, offset: Int, bytes: Data)
    case cancel(FileCancel)
    case ack(transfer: Int, received: Int)

    public static let typeOffer: UInt8 = 1
    public static let typeChunk: UInt8 = 2
    public static let typeCancel: UInt8 = 3
    public static let typeAck: UInt8 = 4

    /// Before a chunk's bytes: the type, the transfer, the file and the offset.
    public static let chunkHeaderBytes = 15
    /// The caps a reader holds each type to. Part of the compatibility floor once a public build reads
    /// kind 46: a later sender keeps within them, and every one is under `StreamMessage.maxClientPayload`
    /// (1 MiB), so the same message goes either way.
    public static let maxOfferPayload = 64 * 1024
    public static let maxChunkPayload = chunkHeaderBytes + ClipboardFiles.chunkBytes
    public static let maxControlPayload = 4096

    public func serialized() -> Data {
        switch self {
        case .offer(let offer):
            var d = Data([Self.typeOffer]); d.append(Wire.encode(offer)); return d
        case .chunk(let transfer, let file, let offset, let bytes):
            var d = Data(capacity: Self.chunkHeaderBytes + bytes.count)
            d.append(Self.typeChunk)
            d.appendBigEndian(UInt32(truncatingIfNeeded: transfer))
            d.appendBigEndian(UInt16(truncatingIfNeeded: file))
            d.appendBigEndian(UInt64(truncatingIfNeeded: offset))
            d.append(bytes)
            return d
        case .cancel(let cancel):
            var d = Data([Self.typeCancel]); d.append(Wire.encode(cancel)); return d
        case .ack(let transfer, let received):
            var d = Data(capacity: 13)
            d.append(Self.typeAck)
            d.appendBigEndian(UInt32(truncatingIfNeeded: transfer))
            d.appendBigEndian(UInt64(truncatingIfNeeded: received))
            return d
        }
    }

    /// Nil for an empty payload, a type this build does not know, one over its cap, a header cut short,
    /// a chunk with no bytes, and JSON that does not decode. Never traps, whatever the input.
    public static func parse(_ payload: Data) -> ClipboardFileMessage? {
        guard let type = payload.first else { return nil }
        let d = Data(payload)       // indices from 0
        switch type {
        case typeOffer:
            guard d.count <= maxOfferPayload, let offer = Wire.decode(FileOffer.self, from: d.dropFirst()) else { return nil }
            return .offer(offer)
        case typeChunk:
            guard d.count <= maxChunkPayload, d.count > chunkHeaderBytes else { return nil }
            return .chunk(transfer: Int(d.readBigEndian(UInt32.self, at: 1)),
                          file: Int(d.readBigEndian(UInt16.self, at: 5)),
                          offset: Int(d.readBigEndian(UInt64.self, at: 7) & 0x7fff_ffff_ffff_ffff),
                          bytes: d.subdata(in: chunkHeaderBytes..<d.count))
        case typeCancel:
            guard d.count <= maxControlPayload, let cancel = Wire.decode(FileCancel.self, from: d.dropFirst()) else { return nil }
            return .cancel(cancel)
        case typeAck:
            guard d.count == 13 else { return nil }
            return .ack(transfer: Int(d.readBigEndian(UInt32.self, at: 1)),
                        received: Int(d.readBigEndian(UInt64.self, at: 5) & 0x7fff_ffff_ffff_ffff))
        default:
            return nil
        }
    }
}
