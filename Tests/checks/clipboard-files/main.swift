// Files on the clipboard between two Macs (kind 46, ClipboardFiles.swift; issue #5): the wire, the
// limits, what a copy becomes, the names written on the other Mac, the sender's window and the
// receiver's order, and a random model of a copy crossing between two Macs.
//
// Compiled with Sources/StreamProtocol as one module (Tests/checks/clipboard-files/run.sh).
import Foundation

var failures = 0
var checks = 0
func check(_ ok: Bool, _ what: String) {
    checks += 1
    if !ok { failures += 1; print("FAIL: \(what)") }
}
func same<T: Equatable>(_ a: T, _ b: T, _ what: String) {
    check(a == b, "\(what): \(a) is not \(b)")
}

let F = ClipboardFiles.self

// MARK: The kind

same(StreamMessageKind.clipboardFile.rawValue, 46, "kind 46 carries a copy's files")
check(StreamMessageKind(rawValue: 46) == .clipboardFile, "46 reads as the files' kind")
for free in [29, 30, 31] + Array(33...42) + [45] {
    check(StreamMessageKind(rawValue: UInt8(free)) == nil, "kind \(free) is still free")
}
same(StreamMessageKind.clipboard.rawValue, 32, "the clipboard's own kind is unchanged")
same(StreamMessageKind.audio.rawValue, 43, "the sound's kind is unchanged")
same(StreamMessageKind.keyframeRequest.rawValue, 44, "the keyframe request's kind is unchanged")

// MARK: The generation and the subscription

same(F.generation, 2, "the files' generation is 2")
same(ClipboardPolicy.generation, 1, "the text generation is still 1")
check(ClipboardPolicy.hostTakes(2), "a host of generation 2 takes text")
check(ClipboardPolicy.hostTakesFiles(2), "a host of generation 2 takes files")
check(!ClipboardPolicy.hostTakesFiles(1), "a host of generation 1 takes no file")
check(!ClipboardPolicy.hostTakesFiles(nil), "a host that says nothing takes no file")
check(ClipboardPolicy.hostTakesFiles(3), "a later generation takes files too")

// A device of the text generation subscribes with `{}`, exactly as before this change.
same(String(data: ClipboardPolicy.subscription, encoding: .utf8), "{}", "a device's subscription is still {}")
check(ClipboardPolicy.peerTakesFiles(ClipboardPolicy.subscription) == nil, "a device's {} says nothing of files")
check(ClipboardPolicy.peerTakesFiles(Data("not json".utf8)) == nil, "a payload that does not decode says nothing of files")
check(ClipboardPolicy.peerTakesFiles(ClipboardPolicy.payload(text: "hello")!) == nil, "a text says nothing of files")
check(ClipboardPolicy.peerTakesFiles(Wire.encode(Clipboard(accepts: 1, maxFileBytes: 1 << 20))) == nil,
      "a peer of the text generation says nothing of files, whatever its limit")
let mine = ClipboardPolicy.subscription(fileLimit: 8 << 20)
same(ClipboardPolicy.peerTakesFiles(mine)?.maxFileBytes, 8 << 20, "a Mac's subscription carries its limit")
same(ClipboardPolicy.peerTakesFiles(ClipboardPolicy.subscription(fileLimit: 0))?.maxFileBytes, 0,
      "a Mac whose limit is Off still says it is a Mac")
same(ClipboardPolicy.peerTakesFiles(ClipboardPolicy.announcement(fileLimit: 1 << 30))?.maxFileBytes, 1 << 30,
      "a host's answer carries its limit")
check(Wire.decode(Clipboard.self, from: mine)?.text == nil, "a Mac's subscription carries no text")
check(ClipboardPolicy.fromDevice(mine) == .subscribe, "and a host takes it as a subscription")
same(ClipboardPolicy.peerTakesFiles(Wire.encode(Clipboard(accepts: 2, maxFileBytes: 1 << 40)))?.maxFileBytes, F.maxLimit,
     "a peer's limit over 1 GB is held to 1 GB")
same(ClipboardPolicy.peerTakesFiles(Wire.encode(Clipboard(accepts: 2, maxFileBytes: -5)))?.maxFileBytes, 0,
     "a peer's negative limit is 0")

// MARK: The limit

same(F.maxLimit, 1 << 30, "1 GB at most (the owner's decision)")
same(F.defaultLimit, 64 << 20, "64 MB unless it is changed")
same(F.limit(nil), F.defaultLimit, "nothing stored is the default")
same(F.limit(0), 0, "Off stays Off")
same(F.limit(-1), 0, "a negative limit is Off")
same(F.limit(1 << 40), F.maxLimit, "a huge limit is held to 1 GB")
same(F.limit(12345), 12345, "a limit between the steps is kept")
check(F.limitSteps.first == 0 && F.limitSteps.last == F.maxLimit, "the steps run from Off to 1 GB")
check(F.limitSteps == F.limitSteps.sorted(), "the steps are in order")
check(F.limitSteps.contains(F.defaultLimit), "the default is one of the steps")
same(F.limitWord(0), "Off", "0 is Off")
same(F.limitWord(1 << 20), "1 MB", "a megabyte")
same(F.limitWord(64 << 20), "64 MB", "sixty-four")
same(F.limitWord(1 << 30), "1 GB", "a gigabyte")
same(F.limitWord(2048), "2 KB", "kilobytes under a megabyte")
same(F.limitWord(1), "1 KB", "a byte reads as a kilobyte, never 0")

// Both Macs' limits: the smaller counts, and a peer that takes none makes it 0.
same(F.effectiveLimit(own: 8 << 20, peer: ClipboardFiles.Peer(maxFileBytes: 32 << 20)), 8 << 20, "this Mac's is smaller")
same(F.effectiveLimit(own: 64 << 20, peer: ClipboardFiles.Peer(maxFileBytes: 1 << 20)), 1 << 20, "the other Mac's is smaller")
same(F.effectiveLimit(own: 64 << 20, peer: nil), 0, "a peer of the text generation takes nothing")
same(F.effectiveLimit(own: 0, peer: ClipboardFiles.Peer(maxFileBytes: 1 << 30)), 0, "Off here takes nothing")

// MARK: The names written on the other Mac

same(F.safeName("report.pdf"), "report.pdf", "a plain name is kept")
same(F.safeName("/Users/someone/report.pdf"), "report.pdf", "a path keeps its last part alone")
same(F.safeName("../../.ssh/authorized_keys"), "authorized_keys", "a hostile path cannot climb out")
same(F.safeName(".."), "file", "two dots are not a name")
same(F.safeName("."), "file", "one dot is not a name")
same(F.safeName(""), "file", "an empty name is not a name")
same(F.safeName("../"), "file", "a path that ends in a slash is not a name")
same(F.safeName("a:b.txt"), "a-b.txt", "a colon, which the Finder shows as a slash, goes")
check(!F.safeName("x\0y").contains("\0"), "a null byte goes")
let long = String(repeating: "é", count: 400) + ".txt"
check(F.safeName(long).utf8.count <= F.maxNameBytes, "a long name is cut to 255 bytes of UTF-8")
check(F.safeName(long).hasSuffix(".txt"), "and keeps its extension")
check(String(data: Data(F.safeName(long).utf8), encoding: .utf8) != nil, "the cut never splits a character")
same(F.safeName(String(repeating: "a", count: 300)), String(repeating: "a", count: 255), "a long name with no extension")

same(F.unique("a.txt", taken: []), "a.txt", "a free name is kept")
same(F.unique("a.txt", taken: ["a.txt"]), "a 2.txt", "a taken name gets a 2")
same(F.unique("a.txt", taken: ["a.txt", "a 2.txt"]), "a 3.txt", "then a 3")
same(F.unique("a", taken: ["a"]), "a 2", "a name with no extension")

// MARK: What a copy becomes

let peer = ClipboardFiles.Peer(maxFileBytes: 32 << 20)
func decide(_ c: [ClipboardFiles.Candidate], own: Int = 64 << 20, peer p: ClipboardFiles.Peer? = peer) -> ClipboardFiles.Decision {
    F.decide(c, own: own, peer: p, transfer: 7)
}
let one = [ClipboardFiles.Candidate(name: "a.txt", size: 10)]
if case .files(let offer) = decide(one) {
    same(offer.transfer, 7, "the offer carries the copy's number")
    same(offer.files?.count, 1, "and its one file")
    same(offer.files?.first?.name, "a.txt", "with its name")
    same(offer.total, 10, "and its size")
} else { check(false, "one small file is sent as a file") }
same(decide([]), .text, "a copy with no file URLs goes as text")
same(decide(one, peer: nil), .text, "a peer of the text generation gets the name as text")
same(decide(one, own: 0), .text, "with this Mac's limit Off, the name goes as text")
same(decide(one, peer: ClipboardFiles.Peer(maxFileBytes: 0)), .text, "with the other Mac's limit Off, the name goes as text")
same(decide([ClipboardFiles.Candidate(name: "Movies", size: 0, isDirectory: true)]), .folder("Movies"),
     "a folder is not sent")
same(decide([one[0], ClipboardFiles.Candidate(name: "App", size: 0, isDirectory: true)]), .folder("App"),
     "a package among the files stops the copy")
same(decide([ClipboardFiles.Candidate(name: "big", size: 40 << 20)]), .tooLarge(total: 40 << 20, limit: 32 << 20),
     "over the other Mac's limit")
same(decide([ClipboardFiles.Candidate(name: "big", size: 40 << 20)], own: 8 << 20),
     .tooLarge(total: 40 << 20, limit: 8 << 20), "over this Mac's limit, which is the smaller")
same(decide([ClipboardFiles.Candidate(name: "a", size: 16 << 20), ClipboardFiles.Candidate(name: "b", size: 17 << 20)]),
     .tooLarge(total: 33 << 20, limit: 32 << 20), "the sizes are added up")
check({ if case .files = decide([ClipboardFiles.Candidate(name: "a", size: 32 << 20)]) { return true }; return false }(),
      "a copy exactly at the limit is sent")
let many = (0..<(F.maxFiles + 1)).map { ClipboardFiles.Candidate(name: "f\($0)", size: 1) }
same(decide(many), .tooMany(F.maxFiles + 1), "more files than the most")
check({ if case .files = decide(Array(many.prefix(F.maxFiles))) { return true }; return false }(),
      "exactly the most is sent")
if case .files(let offer) = decide([ClipboardFiles.Candidate(name: "../etc/passwd", size: 3)]) {
    same(offer.files?.first?.name, "passwd", "the offer carries a safe name")
} else { check(false, "a file named as a path is still sent") }
if case .files(let offer) = decide([ClipboardFiles.Candidate(name: "empty", size: 0)]) {
    same(offer.total, 0, "an empty file is offered with no bytes")
} else { check(false, "an empty file is sent") }

// MARK: What this Mac takes of an offer

let good = FileOffer(transfer: 1, files: [FileItem(name: "a", size: 100)])
check(F.takesOffer(good, own: 1 << 20), "an offer within the limit is taken")
check(!F.takesOffer(good, own: 0), "none while this Mac's limit is Off")
check(!F.takesOffer(FileOffer(transfer: 1, files: [FileItem(name: "a", size: 0)]), own: 0),
      "not even a copy of nothing while it is Off")
check(!F.takesOffer(good, own: 50), "none over this Mac's limit")
check(!F.takesOffer(FileOffer(transfer: 1, files: []), own: 1 << 20), "an offer with no file")
check(!F.takesOffer(FileOffer(transfer: nil, files: [FileItem(name: "a", size: 1)]), own: 1 << 20), "an offer with no number")
check(!F.takesOffer(FileOffer(transfer: 1, files: (0...F.maxFiles).map { FileItem(name: "f\($0)", size: 1) }, ), own: 1 << 30),
      "an offer with too many files")
check(F.takesOffer(FileOffer(transfer: 1, files: [FileItem(name: "a", size: nil)]), own: 1 << 20),
      "a file with no size counts as empty")

// MARK: The wire

func roundTrip(_ m: ClipboardFileMessage, _ what: String) {
    let parsed = ClipboardFileMessage.parse(m.serialized())
    same(parsed, m, what)
}
roundTrip(.offer(FileOffer(transfer: 3, files: [FileItem(name: "a.txt", size: 5), FileItem(name: "b", size: 0)])), "an offer")
roundTrip(.chunk(transfer: 3, file: 1, offset: 262_144, bytes: Data(repeating: 7, count: 1000)), "a chunk")
roundTrip(.cancel(FileCancel(transfer: 3, reason: "stopped", message: "why")), "a cancel")
roundTrip(.ack(transfer: 3, received: 1 << 33), "an ack past four gigabytes")
roundTrip(.chunk(transfer: 0xffff_ffff, file: 0xffff, offset: 0, bytes: Data([1])), "a chunk at the wire's edges")
roundTrip(.offer(FileOffer()), "an empty offer")
roundTrip(.cancel(FileCancel()), "a cancel with nothing in it")

same(ClipboardFileMessage.chunkHeaderBytes, 15, "a chunk's header is 15 bytes")
same(ClipboardFileMessage.maxChunkPayload, 15 + F.chunkBytes, "a chunk's payload at most")
check(ClipboardFileMessage.maxChunkPayload <= StreamMessage.maxClientPayload,
      "a chunk fits what a client may send a host, so the same message goes either way")
check(ClipboardFileMessage.maxOfferPayload <= StreamMessage.maxClientPayload, "an offer fits it too")
check(F.chunkBytes == 256 * 1024, "a chunk is 256 KB")
check(F.windowBytes % F.chunkBytes == 0 && F.windowBytes > F.chunkBytes, "the window is a whole number of chunks, more than one")

// Nothing malformed is taken, and nothing traps.
check(ClipboardFileMessage.parse(Data()) == nil, "an empty payload")
check(ClipboardFileMessage.parse(Data([9, 1, 2])) == nil, "a type this build does not know")
check(ClipboardFileMessage.parse(Data([ClipboardFileMessage.typeChunk])) == nil, "a chunk cut short")
check(ClipboardFileMessage.parse(Data([ClipboardFileMessage.typeChunk] + Array(repeating: 0, count: 14))) == nil,
      "a chunk with a header and no bytes")
check(ClipboardFileMessage.parse(Data([ClipboardFileMessage.typeAck] + Array(repeating: 0, count: 8))) == nil,
      "an ack cut short")
check(ClipboardFileMessage.parse(Data([ClipboardFileMessage.typeAck] + Array(repeating: 0, count: 20))) == nil,
      "an ack with bytes left over")
check(ClipboardFileMessage.parse(Data([ClipboardFileMessage.typeOffer]) + Data("not json".utf8)) == nil, "an offer that does not decode")
check(ClipboardFileMessage.parse(Data([ClipboardFileMessage.typeCancel]) + Data("{".utf8)) == nil, "a cancel that does not decode")
let padded = ClipboardFileMessage.offer(FileOffer(transfer: 1, files: [FileItem(name: String(repeating: "a", count: 70_000), size: 1)])).serialized()
check(padded.count > ClipboardFileMessage.maxOfferPayload, "the padded offer is over the cap")
check(Wire.decode(FileOffer.self, from: padded.dropFirst()) != nil, "and is JSON that decodes")
check(ClipboardFileMessage.parse(padded) == nil, "an offer over its cap, however good its JSON")
check(ClipboardFileMessage.parse(Data([ClipboardFileMessage.typeChunk] + Array(repeating: 0, count: ClipboardFileMessage.maxChunkPayload))) == nil,
      "a chunk over its cap")
// An offset the wire could hold but no file has: read back without trapping, and the receiver refuses it.
if case .chunk(_, _, let offset, _)? = ClipboardFileMessage.parse(
    Data([ClipboardFileMessage.typeChunk, 0, 0, 0, 1, 0, 0, 0xff, 0xff, 0xff, 0xff, 0xff, 0xff, 0xff, 0xff, 9])) {
    check(offset >= 0, "a huge offset reads as a positive number")
} else { check(false, "a chunk with a huge offset still parses") }
for byte in UInt8.min...UInt8.max {       // every first byte, with random tails: never a trap
    var payload = Data([byte])
    payload.append(contentsOf: (0..<16).map { _ in UInt8.random(in: .min ... .max) })
    _ = ClipboardFileMessage.parse(payload)
}
check(true, "every first byte parses without trapping")

// MARK: The sender's window

var sender = ClipboardFiles.Sender(transfer: 1, sizes: [F.chunkBytes * 10])
same(sender.total, F.chunkBytes * 10, "the total is the sizes")
var sent: [ClipboardFiles.Chunk] = []
while let c = sender.next() { sent.append(c) }
same(sent.count, F.windowBytes / F.chunkBytes, "the window holds back the chunks past it")
same(sender.sent, F.windowBytes, "and nothing more is handed over")
same(sender.sent - sender.acked, F.windowBytes, "exactly the window is unacknowledged")
check(sent.allSatisfy { $0.length <= F.chunkBytes }, "and no chunk is over the chunk size")
check(!sender.isComplete, "nothing is done before it is acknowledged")
check(sender.ack(F.chunkBytes), "an ack of one chunk")
check(sender.next() != nil, "which lets one more go")
check(!sender.ack(0), "an ack that goes backwards is refused")
check(!sender.ack(sender.total + 1), "an ack past what was sent is refused")

// A whole copy, with every chunk acknowledged at once: in order, each file whole, nothing twice.
var s2 = ClipboardFiles.Sender(transfer: 2, sizes: [10, 0, F.chunkBytes + 1, 5])
var seen: [(Int, Int, Int)] = []
var guardCount = 0
while !s2.isComplete, guardCount < 10_000 {
    guardCount += 1
    guard let c = s2.next() else { _ = s2.ack(s2.sent); continue }
    seen.append((c.file, c.offset, c.length))
    _ = s2.ack(s2.sent)
}
check(s2.isComplete, "the copy finishes")
same(seen.map(\.2).reduce(0, +), s2.total, "every byte goes exactly once")
check(!seen.contains { $0.0 == 1 }, "an empty file has no chunk")
check(seen.map(\.0) == seen.map(\.0).sorted(), "the files go in order")
check(seen.allSatisfy { $0.2 <= F.chunkBytes }, "no chunk is over the chunk size")
var expected: [Int: Int] = [:]
for (file, offset, length) in seen {
    same(offset, expected[file] ?? 0, "file \(file)'s chunks follow one another")
    expected[file] = offset + length
}

// MARK: The receiver's order

var receiver = ClipboardFiles.Receiver(transfer: 5, sizes: [100, 50])
same(receiver.take(transfer: 5, file: 0, offset: 0, bytes: 60), .take(ack: 60, done: false), "the first bytes")
same(receiver.take(transfer: 6, file: 0, offset: 60, bytes: 10), .refuse(.unknown), "a chunk of another copy")
same(receiver.take(transfer: 5, file: 1, offset: 60, bytes: 10), .refuse(.outOfOrder), "another file's chunk at the offset this one expects")
same(receiver.take(transfer: 5, file: 1, offset: 0, bytes: 10), .refuse(.outOfOrder), "the next file before this one is done")
same(receiver.take(transfer: 5, file: 0, offset: 70, bytes: 10), .refuse(.outOfOrder), "a gap")
same(receiver.take(transfer: 5, file: 0, offset: 60, bytes: 50), .refuse(.tooMuch), "past the file's size")
same(receiver.take(transfer: 5, file: 0, offset: 60, bytes: 0), .refuse(.tooMuch), "a chunk with no bytes")
same(receiver.take(transfer: 5, file: 0, offset: 60, bytes: F.chunkBytes + 1), .refuse(.tooMuch), "a chunk over the chunk size")
same(receiver.take(transfer: 5, file: 0, offset: 60, bytes: 40), .take(ack: 100, done: false), "the rest of the first file")
same(receiver.take(transfer: 5, file: 1, offset: 0, bytes: 50), .take(ack: 150, done: true), "the second file ends the copy")
same(receiver.take(transfer: 5, file: 1, offset: 50, bytes: 1), .refuse(.tooMuch), "nothing after the end")
var big = ClipboardFiles.Receiver(transfer: 1, sizes: [F.chunkBytes * 2])
same(big.take(transfer: 1, file: 0, offset: 0, bytes: F.chunkBytes + 1), .refuse(.tooMuch),
     "a chunk over the chunk size, with room in the file for it")
same(big.take(transfer: 1, file: 0, offset: 0, bytes: F.chunkBytes), .take(ack: F.chunkBytes, done: false),
     "and one exactly its size is taken")
var empties = ClipboardFiles.Receiver(transfer: 1, sizes: [0, 0])
check(empties.isComplete, "a copy of empty files alone is complete at once")

// MARK: A copy crossing, over and over

var rng = SystemRandomNumberGenerator()
var copies = 0
for round in 0..<300 {
    let count = Int.random(in: 1...5, using: &rng)
    let sizes = (0..<count).map { _ in Int.random(in: 0...(F.chunkBytes * 3 + 7), using: &rng) }
    var tx = ClipboardFiles.Sender(transfer: round, sizes: sizes)
    var rx = ClipboardFiles.Receiver(transfer: round, sizes: sizes)
    var written = Array(repeating: 0, count: count)
    var inFlight: [(Int, Int, Int)] = []
    var steps = 0
    var windowHeld = true, acksTaken = true, doneRight = true, refused: ClipboardFiles.Refusal?
    while !tx.isComplete, steps < 100_000 {
        steps += 1
        // Either hand over the next chunk, or deliver the oldest one in flight (the link keeps order).
        if inFlight.isEmpty || Bool.random(using: &rng), let c = tx.next() {
            inFlight.append((c.file, c.offset, c.length))
            if tx.sent - tx.acked > F.windowBytes { windowHeld = false }
            continue
        }
        guard !inFlight.isEmpty else { break }
        let (file, offset, length) = inFlight.removeFirst()
        switch rx.take(transfer: round, file: file, offset: offset, bytes: length) {
        case .refuse(let why):
            refused = why
        case .take(let ack, let done):
            written[file] += length
            if !tx.ack(ack) { acksTaken = false }
            if done != (written.reduce(0, +) == sizes.reduce(0, +)) { doneRight = false }
        }
    }
    check(refused == nil, "round \(round): the receiver took every honest chunk (\(refused.map(\.rawValue) ?? "none"))")
    check(acksTaken, "round \(round): the sender took every ack")
    check(doneRight, "round \(round): done exactly when every byte is in")
    check(windowHeld, "round \(round): never more than \(F.windowBytes) bytes unacknowledged")
    check(tx.isComplete && rx.isComplete, "round \(round): both ends finish")
    same(written, sizes, "round \(round): every file got exactly its bytes")
    copies += 1
}
same(copies, 300, "300 copies crossed")

// MARK: Words

same(F.Copy.fileCount(1), "1 file", "one")
same(F.Copy.fileCount(3), "3 files", "three")
check(F.Copy.tooLarge(total: 100 << 20, limit: 32 << 20, peer: "Mac mini").contains("32 MB"),
      "the refusal names the limit")
check(F.Copy.tooLarge(total: 100 << 20, limit: 32 << 20, peer: "Mac mini").contains("100 MB"),
      "and how large the copy is")
check(F.Copy.tooLarge(total: 1, limit: 0, peer: "Mac mini").contains("takes no files"),
      "a peer that takes none says so")
check(F.Copy.folder("Movies").contains("Movies"), "a folder's refusal names it")
check(F.Copy.tooMany(99).contains("99"), "too many names how many")
check(F.Copy.settingFootnote(0, peerWord: "the other Mac").hasPrefix("Off"), "Off says so first")
check(F.Copy.settingFootnote(64 << 20, peerWord: "Mac mini").contains("64 MB"), "the footnote names the limit")
check(F.Copy.settingFootnote(64 << 20, peerWord: "Mac mini").contains("Mac mini"), "and the other Mac")
check(F.Copy.sending(2, bytes: 1 << 20, to: "Mac mini").contains("2 files"), "the sending line counts them")
check(F.Copy.receiving(1, bytes: 1 << 20, from: "Mac mini").contains("Mac mini"), "the receiving line names the Mac")
check(F.Copy.done(1, way: .sending, peer: "Mac mini").contains("sent"), "a copy sent")
same(F.Copy.done(1, way: .receiving, peer: "Mac mini"), "Clipboard: 1 file from Mac mini is ready to paste.",
     "a copy of one received")
same(F.Copy.done(3, way: .receiving, peer: "Mac mini"), "Clipboard: 3 files from Mac mini are ready to paste.",
     "a copy of three received, the verb agreeing (the loopback run found “1 file … are”)")
check(F.Copy.cancelled("it was cancelled", peer: "Mac mini").contains("stopped"), "a cancelled copy")
for line in [F.Copy.tooLarge(total: 1, limit: 2, peer: "M"), F.Copy.folder("f"), F.Copy.tooMany(99),
             F.Copy.settingFootnote(1 << 20, peerWord: "M"), F.Copy.sending(1, bytes: 1, to: "M"),
             F.Copy.done(1, way: .sending, peer: "M"), F.Copy.cancelled("x", peer: "M")] {
    check(!line.contains("  ") && !line.hasPrefix(" ") && !line.hasSuffix(" ") && !line.isEmpty,
          "a line is tidy: “\(line)”")
}

// MARK: Progress

let half = ClipboardFiles.Progress(way: .sending, files: 2, done: 50, total: 100)
check(abs(half.fraction - 0.5) < 0.0001, "half way")
same(ClipboardFiles.Progress(way: .receiving, files: 1, done: 0, total: 0).fraction, 1, "a copy of nothing is done")
same(ClipboardFiles.Progress(way: .receiving, files: 1, done: 10, total: 5).fraction, 1, "never past the end")

print("\(checks) checks, \(failures) failed")
exit(failures == 0 ? 0 : 1)
