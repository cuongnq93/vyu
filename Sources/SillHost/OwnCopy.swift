import AppKit
#if canImport(StreamProtocol)
import StreamProtocol
#endif

/// Text Sill itself puts on a pasteboard, written the one way the clipboard's rules expect of Sill's own
/// writes (ClipboardPolicy.ownType): for this Mac only (`.currentHostOnly`: Universal Clipboard does not
/// carry it to the person's other devices) and marked with this launch's ID, so HostClipboard's look
/// (ClipboardPolicy.hostDecides: `.skip(.own)`) and Sill.app's own client, which judge a change by that
/// marker, never send it to a device or another Mac.
///
/// HostClipboard writes a device's text with `write`. Sill.app's Copy buttons for a password (the
/// suggested unattended password, the one-time password in Settings and in the menu) use
/// `copyOnThisMacOnly`: written plainly, as they were before the security review of 2026-11-08, the look
/// sent them to every device that shared the clipboard, a guest's among them, which could then pair for
/// good with the unattended password. Pure but for the pasteboard: `Tests/checks/clipboard` writes a
/// pasteboard of its own with it and judges what it finds there.
package enum OwnCopy {
    /// This launch's ID, made once for the whole process: every window list's (StreamCoordinator.launchID,
    /// which takes it) and the marker's value. Per launch, so nothing is stored; one per process, so a copy
    /// made before the host has started carries the ID the host's look will compare it with.
    package static let launchID = UUID().uuidString

    /// A secret the person asked Sill.app to copy: on this Mac's clipboard, never sent to a device.
    /// `board` is a check's own pasteboard; Sill.app's buttons leave it the Mac's.
    package static func copyOnThisMacOnly(_ text: String, on board: NSPasteboard = .general) {
        write(text, to: board, launchID: launchID)
    }

    /// `text` on `board` as its only item, for this Mac only, marked with `launchID`. Returns the change
    /// count the write began with (`prepareForNewContents`'s), which the write itself does not move.
    @discardableResult
    package static func write(_ text: String, to board: NSPasteboard, launchID: String) -> Int {
        let prepared = board.prepareForNewContents(with: .currentHostOnly)
        let item = NSPasteboardItem()
        item.setString(text, forType: .string)
        item.setString(launchID, forType: NSPasteboard.PasteboardType(ClipboardPolicy.ownType))
        board.writeObjects([item])
        return prepared
    }
}
