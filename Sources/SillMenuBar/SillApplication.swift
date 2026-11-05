import AppKit
import SillClient

/// Sill.app's NSApplication: main.swift makes it the shared one before anything else asks for it (so
/// Info.plist's NSPrincipalClass, which only NSApplicationMain reads, is never used). One override: AppKit's
/// `terminate` returns at once, asking the delegate nothing, while a window has a sheet attached (measured,
/// docs/superpowers/plans/2026-11-05-mac-viewer-2-session.md, Kết quả, "Còn mở"), so every Quit (the status
/// menu's, ⌘Q, Settings' Quit Sill, Quit & Reopen, and by inference logout's) did nothing while the viewer's
/// connect window showed its code sheet. The viewer ends its sheet first (MacViewer.endSheetsForQuit); then
/// the quit goes on as before, through AppDelegate.applicationShouldTerminate.
final class SillApplication: NSApplication {
    override func terminate(_ sender: Any?) {
        MacViewer.shared.endSheetsForQuit()
        super.terminate(sender)
    }
}
