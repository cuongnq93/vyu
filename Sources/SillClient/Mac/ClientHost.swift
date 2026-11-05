import Foundation
import StreamProtocol

/// What Sill.app's client knows of this Mac's own host and of the app it runs in (docs/superpowers/specs/
/// 2026-11-04-mac-viewer-in-sill-app-design.md §4.6). SillMenuBar fills it in (AppModel): the device key's
/// store, the log and the test hooks before any client exists, the rest once the host has started. This
/// target never imports SillHostCore. Main thread.
package struct ClientHostFacts {
    /// The mark on every event this Mac's host posts (PostedEvents.tag): such an event is a device's
    /// input landing here, never this Mac's person, and is not sent on.
    package var postedEventTag: Int64?
    /// The host's launch ID (StreamCoordinator.launchID): a session whose window list carries it reached
    /// this very Mac (ClientPlatform.refusal). Also the clipboard's marker (ClipboardPolicy.ownType).
    package var launchID: String?
    /// The name this host is listed under on the network now (HostStatus's `.advertising`), read each time
    /// the rows are drawn: a rename, or Bonjour's "(2)", can come while Sill runs. Its row is not offered.
    package var serviceName: @MainActor () -> String? = { nil }
    /// Whether the viewer shares this Mac's own clipboard (`NSPasteboard.general`). Only Sill.app's own run sets
    /// it (AppModel.configureViewer); by default a client, whenever it is made and in whatever run, has a named
    /// test pasteboard (MacBoard, plan 3's ruling R7), so the person's clipboard is never the one a test reads
    /// or writes, whatever order the facts are set in.
    package var realPasteboard = false
    /// Whether macOS lets Sill read the pasteboard without asking (MacClipboard.access).
    package var pasteboardAccess: () -> ClipboardPolicy.MacAccess = { .notAsked }
    /// The Settings popover's "Allow in System Settings…" (PermissionsModel.allowClipboard: macOS asked once about
    /// Sill if it never has, then Privacy & Security's Paste from Other Apps), as Settings › General's.
    package var allowPasteboard: @MainActor () -> Void = {}
    /// Where the device key lives (IdentityStorePlan.deviceKey). Memory until SillMenuBar says: by
    /// default nothing reaches a keychain.
    package var deviceKeyStore = DeviceKeyStore.memory
    /// Whether this run offers the viewer at all. Not in Sill.app run with `--synthetic` (AppModel.viewerOffered):
    /// its device key lives in memory for the run (IdentityStorePlan.deviceKey), while its saved Macs are the
    /// real ones in Sill's defaults, which the first client's `startRemote` would clear as Macs paired with
    /// another key. MacViewer then never makes a client.
    package var viewerOffered = true
    /// The bare SillMenuBar binary: the viewer's own TEST ONLY hooks run (MacViewer.startFromLaunchArguments,
    /// ViewerInputScript), never in Sill.app.
    package var testHooks = false
    /// One line in Sill's log (Sill.log and the Log window, through SillMenuBar's print).
    package var log: (String) -> Void = { print($0) }

    package init() {}
}

package enum ClientHost {
    package static var facts = ClientHostFacts() {
        didSet {
            if facts.deviceKeyStore != oldValue.deviceKeyStore { keyFile = DeviceKeyFile(store: facts.deviceKeyStore) }
        }
    }

    /// The key's holder while `facts.deviceKeyStore` keeps it off every keychain; nil for a keychain.
    private(set) static var keyFile = DeviceKeyFile(store: .memory)

    static func log(_ line: String) { facts.log(line) }
}
