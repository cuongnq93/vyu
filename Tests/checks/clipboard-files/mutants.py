"""Mutants of the clipboard's files (kind 46, issue #5): each copies Sources/StreamProtocol, changes
ClipboardFiles.swift, ClipboardPolicy.swift, Clipboard.swift or StreamMessage.swift in one place,
compiles it with the check (main.swift) and expects the check to fail. usage: mutants.py WORKTREE"""
import os, shutil, subprocess, sys, tempfile
WT = sys.argv[1]
HERE = os.path.dirname(os.path.abspath(__file__))
F = "ClipboardFiles.swift"
W = "ClipboardFileWire.swift"      # the framing alone (ClipboardFileMessage)
P = "ClipboardPolicy.swift"
MUTANTS = [
    # The kind and the wire.
    ("kind 46 as 45", "StreamMessage.swift", "case clipboardFile = 46", "case clipboardFile = 45"),
    ("a chunk's header 14 bytes", W, "public static let chunkHeaderBytes = 15", "public static let chunkHeaderBytes = 14"),
    ("an empty chunk taken", W, "guard d.count <= maxChunkPayload, d.count > chunkHeaderBytes else { return nil }",
     "guard d.count <= maxChunkPayload, d.count >= chunkHeaderBytes else { return nil }"),
    ("a chunk over its cap taken", W, "guard d.count <= maxChunkPayload, d.count > chunkHeaderBytes else { return nil }",
     "guard d.count > chunkHeaderBytes else { return nil }"),
    ("an offer over its cap taken", W, "guard d.count <= maxOfferPayload, let offer", "guard let offer"),
    ("an ack of any length taken", W, "guard d.count == 13 else { return nil }", "guard d.count >= 13 else { return nil }"),
    ("a type this build does not know taken as a chunk", W, "        default:\n            return nil\n        }\n    }\n}",
     "        default:\n            return .ack(transfer: 0, received: 0)\n        }\n    }\n}"),
    ("a chunk's file read from the offset's place", W, "file: Int(d.readBigEndian(UInt16.self, at: 5)),",
     "file: Int(d.readBigEndian(UInt16.self, at: 7)),"),
    ("an ack's count read as 32 bits", W, "received: Int(d.readBigEndian(UInt64.self, at: 5) & 0x7fff_ffff_ffff_ffff))",
     "received: Int(d.readBigEndian(UInt32.self, at: 5)))"),
    ("a chunk's offset written as 32 bits", W, "d.appendBigEndian(UInt64(truncatingIfNeeded: offset))",
     "d.appendBigEndian(UInt32(truncatingIfNeeded: offset))"),
    # The generation and what each peer says it takes.
    ("the files' generation 1", F, "public static let generation = 2", "public static let generation = 1"),
    ("a host of the text generation takes files", P,
     "        (hostClipboard ?? 0) >= ClipboardFiles.generation\n", "        (hostClipboard ?? 0) >= 1\n"),
    ("a peer of the text generation read as taking files", P,
     "let accepts = clip.accepts, accepts >= ClipboardFiles.generation else { return nil }",
     "let accepts = clip.accepts, accepts >= 1 else { return nil }"),
    ("a peer that says nothing read as taking files", P,
     "              let accepts = clip.accepts, accepts >= ClipboardFiles.generation else { return nil }",
     "              (clip.accepts ?? ClipboardFiles.generation) >= ClipboardFiles.generation else { return nil }"),
    ("a peer's limit taken unheld", P, "return ClipboardFiles.Peer(maxFileBytes: ClipboardFiles.limit(clip.maxFileBytes ?? 0))",
     "return ClipboardFiles.Peer(maxFileBytes: clip.maxFileBytes ?? 0)"),
    ("a device's subscription says it takes files", P, "public static var subscription: Data { Wire.encode(Clipboard()) }",
     "public static var subscription: Data { Wire.encode(Clipboard(accepts: ClipboardFiles.generation)) }"),
    ("a Mac's subscription says nothing of its limit", P,
     "        Wire.encode(Clipboard(accepts: ClipboardFiles.generation, maxFileBytes: ClipboardFiles.limit(fileLimit)))",
     "        Wire.encode(Clipboard(accepts: ClipboardFiles.generation))"),
    # The limits.
    ("1 GB read as 1 GiB times two", F, "public static let maxLimit = 1 << 30", "public static let maxLimit = 1 << 31"),
    ("nothing stored read as Off", F, "guard let raw else { return defaultLimit }", "guard let raw else { return 0 }"),
    ("a negative limit kept", F, "return min(max(raw, 0), maxLimit)", "return min(raw, maxLimit)"),
    ("a limit over 1 GB kept", F, "return min(max(raw, 0), maxLimit)", "return max(raw, 0)"),
    ("the larger of the two limits counts", F, "        return min(own, peer.maxFileBytes)", "        return max(own, peer.maxFileBytes)"),
    ("a peer of the text generation counts as this Mac's limit", F,
     "        guard let peer else { return 0 }\n", "        guard let peer else { return own }\n"),
    ("the limit in thousands", F, 'if bytes >= 1 << 20 { return "\\(bytes >> 20) MB" }', 'if bytes >= 1_000_000 { return "\\(bytes / 1_000_000) MB" }'),
    # What a copy becomes.
    ("a folder sent like a file", F, "        if let folder = candidates.first(where: { $0.isDirectory }) { return .folder(folder.name) }\n", ""),
    ("a copy over the limit sent", F, "        guard total <= limit else { return .tooLarge(total: total, limit: limit) }\n", ""),
    ("a copy exactly at the limit refused", F, "        guard total <= limit else { return .tooLarge(total: total, limit: limit) }",
     "        guard total < limit else { return .tooLarge(total: total, limit: limit) }"),
    ("more files than the most sent", F, "        guard candidates.count <= maxFiles else { return .tooMany(candidates.count) }\n", ""),
    ("the most files off by one", F, "        guard candidates.count <= maxFiles else { return .tooMany(candidates.count) }",
     "        guard candidates.count < maxFiles else { return .tooMany(candidates.count) }"),
    ("a copy sent with its name as given", F, "        let files = candidates.map { FileItem(name: safeName($0.name), size: max(0, $0.size)) }",
     "        let files = candidates.map { FileItem(name: $0.name, size: max(0, $0.size)) }"),
    ("files sent to a peer of the text generation", F, "        guard limit > 0 else { return .text }\n", ""),
    # The names.
    ("a name taken whole, path and all", F, "        var name = raw.components(separatedBy: \"/\").last ?? \"\"", "        var name = raw"),
    ("two dots are a name", F, '        if name.isEmpty || name == "." || name == ".." { name = "file" }',
     '        if name.isEmpty { name = "file" }'),
    ("a long name left long", F, "        guard name.utf8.count > maxNameBytes else { return name }", "        return name"),
    ("a long name cut by characters, not bytes", F, "            if kept.utf8.count + String(ch).utf8.count > room { break }",
     "            if kept.count + 1 > room { break }"),
    ("a taken name reused", F, "        guard taken.contains(name) else { return name }", "        return name"),
    # The sender's window.
    ("a chunk may run past the window", F, "            let length = min(chunkBytes, sizes[file] - offset, windowBytes - (sent - acked))",
     "            let length = min(chunkBytes, sizes[file] - offset)"),
    ("a chunk larger than a chunk", F, "            let length = min(chunkBytes, sizes[file] - offset, windowBytes - (sent - acked))",
     "            let length = min(sizes[file] - offset, windowBytes - (sent - acked))"),
    ("an ack that goes backwards taken", F, "            guard received >= acked, received <= sent else { return false }",
     "            guard received <= sent else { return false }"),
    ("an ack past what was sent taken", F, "            guard received >= acked, received <= sent else { return false }",
     "            guard received >= acked else { return false }"),
    ("an empty file never skipped by the sender", F,
     "        private mutating func skipEmpty() {\n            while file < sizes.count, offset >= sizes[file] { file += 1; offset = 0 }\n        }\n\n        /// The next chunk",
     "        private mutating func skipEmpty() {\n            while file < sizes.count, offset > sizes[file] { file += 1; offset = 0 }\n        }\n\n        /// The next chunk"),
    ("an empty file never skipped by the receiver", F,
     "        private mutating func skipEmpty() {\n            while file < sizes.count, offset >= sizes[file] { file += 1; offset = 0 }\n        }\n\n        public enum Step",
     "        private mutating func skipEmpty() {\n            while file < sizes.count, offset > sizes[file] { file += 1; offset = 0 }\n        }\n\n        public enum Step"),
    # The receiver's order.
    ("a gap taken", F, "            guard file == self.file, offset == self.offset else { return .refuse(.outOfOrder) }",
     "            guard file == self.file else { return .refuse(.outOfOrder) }"),
    ("another file's chunk taken", F, "            guard file == self.file, offset == self.offset else { return .refuse(.outOfOrder) }",
     "            guard offset == self.offset else { return .refuse(.outOfOrder) }"),
    ("bytes past the file's size taken", F, "            guard self.offset + bytes <= sizes[self.file] else { return .refuse(.tooMuch) }\n", ""),
    ("a chunk of another copy taken", F, "            guard transfer == self.transfer else { return .refuse(.unknown) }\n", ""),
    ("a chunk over the chunk size taken", F, "            guard bytes > 0, bytes <= chunkBytes else { return .refuse(.tooMuch) }",
     "            guard bytes > 0 else { return .refuse(.tooMuch) }"),
    ("an empty chunk taken by the receiver", F, "            guard bytes > 0, bytes <= chunkBytes else { return .refuse(.tooMuch) }",
     "            guard bytes <= chunkBytes else { return .refuse(.tooMuch) }"),
    ("the ack counts what was offered, not what came", F, "            received += bytes", "            received += 0"),
    # An offer this Mac takes.
    ("an offer over this Mac's limit taken", F, "        return sizes.reduce(0, +) <= own", "        return true"),
    ("an offer with no number taken", F, "              offer.transfer != nil else { return false }", "              true else { return false }"),
    ("an offer with no file taken", F, "        guard own > 0, let files = offer.files, !files.isEmpty, files.count <= maxFiles,",
     "        guard own > 0, let files = offer.files, files.count <= maxFiles,"),
    ("an offer taken while this Mac's limit is Off", F, "        guard own > 0, let files = offer.files,",
     "        guard own >= 0, let files = offer.files,"),
    ("one file said to be several", F, '\\(n == 1 ? "is" : "are") ready to paste', '\\(n == 1 ? "are" : "are") ready to paste'),
    # Progress.
    ("progress past the end", F, "        public var fraction: Double { total > 0 ? min(1, Double(done) / Double(total)) : 1 }",
     "        public var fraction: Double { total > 0 ? Double(done) / Double(total) : 1 }"),
]
caught = 0
for name, file, old, new in MUTANTS:
    with tempfile.TemporaryDirectory() as t:
        src = os.path.join(t, "StreamProtocol"); shutil.copytree(os.path.join(WT, "Sources/StreamProtocol"), src)
        path = os.path.join(src, file); text = open(path).read()
        if text.count(old) != 1:
            print(f"{name}: NOT APPLIED (pattern found {text.count(old)} times)"); continue
        open(path, "w").write(text.replace(old, new, 1))
        files = [os.path.join(src, f) for f in sorted(os.listdir(src)) if f.endswith(".swift")]
        exe = os.path.join(t, "check")
        c = subprocess.run(["swiftc", "-O", *files, os.path.join(HERE, "main.swift"), "-o", exe],
                           capture_output=True, text=True)
        if c.returncode != 0:
            print(f"{name}: did not compile\n{c.stderr[:400]}"); continue
        r = subprocess.run([exe], capture_output=True, text=True, timeout=300)
        failed = [l for l in r.stdout.splitlines() if l.startswith("FAIL")]
        if r.returncode != 0:
            caught += 1
            print(f"{name}: caught ({failed[0][:100] if failed else f'exit status {r.returncode}'})")
        else:
            print(f"{name}: NOT CAUGHT")
print(f"mutants caught: {caught} of {len(MUTANTS)}")
sys.exit(0 if caught == len(MUTANTS) else 1)
