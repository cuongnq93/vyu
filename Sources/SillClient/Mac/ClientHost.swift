import Foundation
import StreamProtocol

/// What Sill.app's client knows of this Mac's own host (docs/superpowers/specs/
/// 2026-11-04-mac-viewer-in-sill-app-design.md §4.6). SillMenuBar fills it in from the host it runs
/// (plan 2), once that host has started; this target never imports SillHostCore. Main thread.
struct ClientHostFacts {
    /// The mark on every event this Mac's host posts (PostedEvents.tag): such an event is a device's
    /// input landing here, never this Mac's person, and is not sent on.
    var postedEventTag: Int64?
    /// The host's launch ID (StreamCoordinator.launchID): a session whose window list carries it reached
    /// this very Mac. Also the clipboard's marker (ClipboardPolicy.ownType): the client writes the other
    /// Mac's text with it, so this host passes none of it to its own devices.
    var launchID: String?
    /// The name this host is listed under on the network (HostStatus's `.advertising`): its row is not
    /// offered.
    var serviceName: String?
    /// Whether macOS lets Sill read the pasteboard without asking (MacClipboard.access).
    var pasteboardAccess: () -> ClipboardPolicy.MacAccess = { .notAsked }
}

enum ClientHost {
    /// Nothing known until SillMenuBar fills it in.
    static var facts = ClientHostFacts()
}
