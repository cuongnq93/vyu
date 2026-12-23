import Foundation
import StreamProtocol

/// The disk side of the clipboard's files (kind 46, `ClipboardFiles`; issue #5): reading a copy's
/// files chunk by chunk, writing the ones that arrive into a folder of this launch's own, and
/// clearing up after. Foundation only, no pasteboard and no network: each end's own code
/// (HostClipboard on the Mac being viewed, StreamClient+MacClipboard in Sill.app's viewer) puts the
/// pasteboard and the wire around it. Sill.app's client compiles this very file through a symlink,
/// as it compiles the iOS session code, so there is one copy of it.
///
/// Where the files that arrive go:
/// `$TMPDIR/io.github.cuongnq93.sill.clipboard/<launch>-<side>/<transfer>/<name>`. The side keeps the Mac being
/// viewed and Sill.app's viewer apart: in Sill.app they are one process with one launch ID, and both
/// take copies. Of one side's own folders the newest `keptTransfers` stay, because the pasteboard
/// names the newest and a person may paste it minutes later; older ones go as each new copy lands.
/// A folder of a run that is over (`staleAfter`, a day untouched) goes when a copy arrives; a newer
/// one is left alone, because another Sill may be using it and its clipboard may name its files.
///
/// Threading: every call on the caller's own serial queue, one at a time (the host's `Board` queue,
/// the viewer's `MacBoard` queue). Nothing here touches a pasteboard or the main thread.
final class ClipboardFileStore {
    /// How many of this launch's copies keep their files. One is the newest, which the pasteboard
    /// names; the one before it covers a person who copies again before pasting the first.
    static let keptTransfers = 2
    /// A folder untouched this long is a run that is over, and goes when a copy arrives. Shorter than
    /// the three days macOS takes to clear $TMPDIR itself, and far longer than any session.
    static let staleAfter: TimeInterval = 24 * 60 * 60

    private let root: URL
    private let fileManager = FileManager.default
    /// The copy being read out (the files this Mac copied) and the one being written (what arrived).
    private var reading: [Int: FileHandle] = [:]
    private var writing: [Int: FileHandle] = [:]
    private var writingFolder: URL?
    private var writtenNames: [String] = []

    /// `launch`: this run's launch ID (the host's `WindowList.launchID`, the viewer's
    /// `ClientHost.facts.launchID`), so two Sills on one Mac never share a folder. `side`: "host" or
    /// "viewer", which in Sill.app share that ID.
    init(launch: String, side: String) {
        let base = URL(fileURLWithPath: NSTemporaryDirectory(), isDirectory: true)
            .appendingPathComponent("io.github.cuongnq93.sill.clipboard", isDirectory: true)
        let safe = (launch.isEmpty ? "run" : launch).replacingOccurrences(of: "/", with: "-")
        root = base.appendingPathComponent("\(safe)-\(side)", isDirectory: true)
    }

    /// The folders of runs that are over, deleted when a copy arrives: untouched for `staleAfter`, and
    /// never this one's. A folder a Sill running beside this one is using keeps a recent date and stays,
    /// with the files its clipboard names (the loopback test found this: the host, taking a copy, had
    /// deleted the viewer's folder with the copy it had just taken).
    private func clearStaleFolders() {
        let base = root.deletingLastPathComponent()
        guard let others = try? fileManager.contentsOfDirectory(at: base, includingPropertiesForKeys: [.contentModificationDateKey])
        else { return }
        let now = Date()
        for folder in others where folder.lastPathComponent != root.lastPathComponent {
            let changed = (try? folder.resourceValues(forKeys: [.contentModificationDateKey]))?.contentModificationDate
            guard let changed, now.timeIntervalSince(changed) > Self.staleAfter else { continue }
            try? fileManager.removeItem(at: folder)
        }
    }

    /// This launch's copies, oldest first, by the number in their folder's name.
    private func transferFolders() -> [URL] {
        let folders = (try? fileManager.contentsOfDirectory(at: root, includingPropertiesForKeys: nil)) ?? []
        return folders.sorted { (Int($0.lastPathComponent) ?? 0) < (Int($1.lastPathComponent) ?? 0) }
    }

    // MARK: Reading a copy out

    /// Opens the files this Mac copied, in the order given. Nil (and nothing opened) when one of them
    /// cannot be read, so a copy either goes whole or not at all.
    func openForSending(_ urls: [URL]) -> Bool {
        closeReading()
        for (index, url) in urls.enumerated() {
            guard let handle = try? FileHandle(forReadingFrom: url) else {
                closeReading()
                return false
            }
            reading[index] = handle
        }
        return true
    }

    /// One chunk of the copy being sent. Nil when the file cannot be read that far: the file changed
    /// or went while the copy crossed, and the caller cancels.
    func read(file: Int, offset: Int, length: Int) -> Data? {
        guard let handle = reading[file] else { return nil }
        do {
            try handle.seek(toOffset: UInt64(offset))
            let data = try handle.read(upToCount: length)
            guard let data, data.count == length else { return nil }
            return data
        } catch {
            return nil
        }
    }

    func closeReading() {
        for handle in reading.values { try? handle.close() }
        reading = [:]
    }

    // MARK: Writing a copy that arrives

    /// The folder this copy's files go in, with every file made empty and open. Nil when the folder or
    /// one of the files cannot be made. The names are the offer's, each through
    /// `ClipboardFiles.safeName` and made unique, so nothing is written outside this folder.
    @discardableResult
    func openForReceiving(transfer: Int, names: [String]) -> [String]? {
        closeWriting()
        clearStaleFolders()
        let folder = root.appendingPathComponent(String(transfer), isDirectory: true)
        try? fileManager.removeItem(at: folder)
        guard (try? fileManager.createDirectory(at: folder, withIntermediateDirectories: true,
                                                attributes: [.posixPermissions: 0o700])) != nil else { return nil }
        var taken: Set<String> = []
        var written: [String] = []
        for (index, raw) in names.enumerated() {
            let name = ClipboardFiles.unique(ClipboardFiles.safeName(raw), taken: taken)
            taken.insert(name)
            let url = folder.appendingPathComponent(name, isDirectory: false)
            guard fileManager.createFile(atPath: url.path, contents: nil),
                  let handle = try? FileHandle(forWritingTo: url) else {
                closeWriting()
                try? fileManager.removeItem(at: folder)
                return nil
            }
            writing[index] = handle
            written.append(name)
        }
        writingFolder = folder
        writtenNames = written
        return written
    }

    /// One chunk, at the place the receiver's rule allows. False when the write failed (a full disk):
    /// the caller cancels.
    func write(file: Int, offset: Int, bytes: Data) -> Bool {
        guard let handle = writing[file] else { return false }
        do {
            try handle.seek(toOffset: UInt64(offset))
            try handle.write(contentsOf: bytes)
            return true
        } catch {
            return false
        }
    }

    /// The copy is complete: its files are closed and their URLs come back, in the offer's order, for
    /// the pasteboard. Older copies of this launch go, past `keptTransfers`.
    func finishReceiving() -> [URL] {
        for handle in writing.values { try? handle.close() }
        writing = [:]
        guard let folder = writingFolder else { return [] }
        let urls = writtenNames.map { folder.appendingPathComponent($0, isDirectory: false) }
        writingFolder = nil
        writtenNames = []
        let folders = transferFolders()
        if folders.count > Self.keptTransfers {
            for old in folders.prefix(folders.count - Self.keptTransfers) { try? fileManager.removeItem(at: old) }
        }
        return urls
    }

    /// The copy stopped: what was written goes, and nothing of it is offered.
    func closeWriting() {
        for handle in writing.values { try? handle.close() }
        writing = [:]
        if let folder = writingFolder { try? fileManager.removeItem(at: folder) }
        writingFolder = nil
        writtenNames = []
    }
}
