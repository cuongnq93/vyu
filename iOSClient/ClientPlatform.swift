import CoreGraphics
import Foundation
#if canImport(UIKit)
import UIKit
#else
import AppKit
import Security
import SystemConfiguration
#endif

/// The few things the session code (StreamClient and its extensions, AudioOutput, ClientStatsReporter)
/// needs from the platform, so the same files build the iOS app and Sill.app's client
/// (Sources/SillClient, whose Shared folder links to these files; docs/superpowers/specs/
/// 2026-11-04-mac-viewer-in-sill-app-design.md §4.3). On iOS each member is exactly what those files
/// called before. On the Mac, sleep is the background: StreamClient's `cameForward` makes the browsers
/// again only after one, and the automatic reconnect dials nothing while the Mac sleeps. Main thread
/// unless a member says otherwise.
enum ClientPlatform {
    #if canImport(UIKit)
    typealias Image = UIImage
    typealias View = UIView
    #else
    typealias Image = NSImage
    typealias View = NSView
    #endif

    // MARK: Images

    /// A thumbnail's JPEG, an icon's PNG, the Mac's cursor or a kept tile. Any thread.
    static func image(data: Data) -> Image? { Image(data: data) }

    /// A decoded picture at `scale` pixels a point: a saved Mac's tile.
    static func image(cgImage: CGImage, scale: CGFloat) -> Image {
        #if canImport(UIKit)
        return UIImage(cgImage: cgImage, scale: scale, orientation: .up)
        #else
        return NSImage(cgImage: cgImage, size: NSSize(width: CGFloat(cgImage.width) / scale,
                                                      height: CGFloat(cgImage.height) / scale))
        #endif
    }

    /// The image as JPEG at `quality` (0…1): a tile kept on disk.
    static func jpegData(_ image: Image, quality: CGFloat) -> Data? {
        #if canImport(UIKit)
        return image.jpegData(compressionQuality: quality)
        #else
        guard let cg = image.cgImage(forProposedRect: nil, context: nil, hints: nil) else { return nil }
        return NSBitmapImageRep(cgImage: cg).representation(using: .jpeg, properties: [.compressionFactor: quality])
        #endif
    }

    // MARK: This device

    /// The name its owner gave it: "Noah's iPad", or this Mac's computer name.
    static var deviceName: String {
        #if canImport(UIKit)
        return UIDevice.current.name
        #else
        // The computer name from System Settings › General › Sharing, from the dynamic store:
        // Host.current() resolves names through DNS and can stall the network queue that builds a
        // pairing request (StreamClient+Remote).
        // An empty name (one cleared in Sharing) is no name: "Mac", as for none.
        let name = (SCDynamicStoreCopyComputerName(nil, nil) as String?)?.trimmingCharacters(in: .whitespacesAndNewlines)
        return name.flatMap { $0.isEmpty ? nil : $0 } ?? "Mac"
        #endif
    }

    /// The status line while a Mac shows its code for this device's ask (StreamClient+Home, the ask's
    /// `shown`). iOS: "‹Mac› is showing a code. Point this ‹iPad› at it.": the home card scans it. The Mac has
    /// no camera for it: the connect window's sheet asks for the code typed, and the line says so
    /// (DiscoveryPolicy.HomeCopy.typeCode).
    static func askShownLine(mac: String, device: String) -> String {
        #if canImport(UIKit)
        return DiscoveryPolicy.HomeCopy.showing(mac: mac, device: device)
        #else
        return DiscoveryPolicy.HomeCopy.typeCode(mac: mac)
        #endif
    }

    /// What the words call this device: "iPhone", "iPad" or "Mac".
    static var deviceWord: String {
        #if canImport(UIKit)
        return UIDevice.current.userInterfaceIdiom == .phone ? "iPhone" : "iPad"
        #else
        return "Mac"
        #endif
    }

    /// "iPad14,1", "iPad16,6 simulator" or "Mac14,9": also what a pairing request gives as the model.
    /// Any thread.
    static var hardwareIdentifier: String {
        #if canImport(UIKit)
        if let simulated = ProcessInfo.processInfo.environment["SIMULATOR_MODEL_IDENTIFIER"] {
            return "\(simulated) simulator"
        }
        var info = utsname()
        uname(&info)
        return withUnsafeBytes(of: &info.machine) { raw in
            String(decoding: raw.prefix(while: { $0 != 0 }), as: UTF8.self)
        }
        #else
        var size = 0
        sysctlbyname("hw.model", nil, &size, nil, 0)
        guard size > 0 else { return "" }
        var bytes = [CChar](repeating: 0, count: size)
        sysctlbyname("hw.model", &bytes, &size, nil, 0)
        return String(cString: bytes)
        #endif
    }

    // MARK: Feedback

    /// A choice the Mac refused: the warning haptic (an iPhone; an iPad has no Taptic Engine) or, on the
    /// Mac, the alert sound; then VoiceOver's announcement.
    static func warn(announcing text: String) {
        #if canImport(UIKit)
        UINotificationFeedbackGenerator().notificationOccurred(.warning)
        #else
        NSSound.beep()
        #endif
        announce(text)
    }

    /// VoiceOver says `text`.
    static func announce(_ text: String) {
        #if canImport(UIKit)
        UIAccessibility.post(notification: .announcement, argument: text)
        #else
        // The key window, else the main one, else the app itself: a session that ends while no window of
        // Sill's is open is still spoken.
        guard let app = NSApp else { return }
        let element: Any = app.keyWindow ?? app.mainWindow ?? app
        NSAccessibility.post(element: element, notification: .announcementRequested,
                             userInfo: [.announcement: text, .priority: NSAccessibilityPriorityLevel.high.rawValue])
        #endif
    }

    // MARK: The app and the picture's window

    /// iOS may suspend the app now. Never on the Mac, where an app runs whether in front or not.
    static var inBackground: Bool {
        #if canImport(UIKit)
        return UIApplication.shared.applicationState == .background
        #else
        return false
        #endif
    }

    /// The app is the active one.
    static var isActive: Bool {
        #if canImport(UIKit)
        return UIApplication.shared.applicationState == .active
        #else
        return NSApp?.isActive ?? false
        #endif
    }

    /// The picture can be seen: its window's scene is in the foreground and active (iOS), or its window
    /// shows and is not minimised (Mac); in no window, the app is active. A covered Mac window still
    /// counts: `.pictureActivated` fires only on deminiaturise and unhide, never when a window is
    /// uncovered, and KeyframeRecovery asks for nothing while the picture is inactive and does not
    /// reschedule, so a picture interrupted under a covering window would stay frozen once uncovered.
    static func isActive(_ view: View) -> Bool {
        #if canImport(UIKit)
        if let scene = view.window?.windowScene { return scene.activationState == .foregroundActive }
        return UIApplication.shared.applicationState == .active
        #else
        guard let window = view.window else { return NSApp?.isActive ?? false }
        return isShown(window)
        #endif
    }

    /// The picture's window is in front: a tile's picture is taken only then (ConnectionList). On the Mac
    /// that includes not being covered, since a picture taken of a covered window shows what covers it.
    static func isInFront(_ view: View) -> Bool {
        #if canImport(UIKit)
        return view.window?.windowScene?.activationState == .foregroundActive
        #else
        guard let window = view.window else { return false }
        return isShown(window) && window.occlusionState.contains(.visible)
        #endif
    }

    #if !canImport(UIKit)
    private static func isShown(_ window: NSWindow) -> Bool {
        window.isVisible && !window.isMiniaturized
    }
    #endif

    /// Whether a `.pictureActivated` or `.pictureDeactivated` notification is about `view`'s window: one
    /// about a scene or a window counts only for that view's (any, while the view is in none); one about
    /// the app counts for every view.
    static func note(_ note: Notification, isAbout view: View) -> Bool {
        #if canImport(UIKit)
        guard let scene = note.object as? UIScene, let own = view.window?.windowScene else { return true }
        return scene === own
        #else
        guard let window = note.object as? NSWindow, let own = view.window else { return true }
        return window === own
        #endif
    }

    /// What the session code watches for.
    enum Event {
        /// Back from the background (iOS) or from sleep (Mac).
        case cameForward
        /// Into the background (iOS) or to sleep (Mac).
        case wentToBackground
        /// The app became the active one.
        case becameActive
        /// The picture's window can be seen again (iOS: the app or its scene active; Mac: the window back
        /// from the Dock, the app unhidden), or no longer.
        case pictureActivated, pictureDeactivated
    }

    /// One observer. An owner that goes away before the app does cancels its own.
    struct Observation {
        let center: NotificationCenter
        let token: NSObjectProtocol
        func cancel() { center.removeObserver(token) }
    }

    /// Calls `block` for every notification that means `event`, on `queue` (nil: the poster's thread),
    /// registered on the center that posts it (the Mac's sleep and wake come on NSWorkspace's own).
    @preconcurrency @discardableResult
    static func observe(_ event: Event, queue: OperationQueue? = .main,
                        _ block: @escaping @Sendable (Notification) -> Void) -> [Observation] {
        sources(of: event).map { center, name in
            Observation(center: center, token: center.addObserver(forName: name, object: nil, queue: queue, using: block))
        }
    }

    private static func sources(of event: Event) -> [(NotificationCenter, Notification.Name)] {
        let center = NotificationCenter.default
        #if canImport(UIKit)
        switch event {
        case .cameForward: return [(center, UIApplication.willEnterForegroundNotification)]
        case .wentToBackground: return [(center, UIApplication.didEnterBackgroundNotification)]
        case .becameActive: return [(center, UIApplication.didBecomeActiveNotification)]
        case .pictureActivated:
            return [(center, UIApplication.didBecomeActiveNotification), (center, UIScene.didActivateNotification)]
        case .pictureDeactivated:
            return [(center, UIApplication.willResignActiveNotification), (center, UIScene.willDeactivateNotification)]
        }
        #else
        let workspace = NSWorkspace.shared.notificationCenter
        switch event {
        case .cameForward: return [(workspace, NSWorkspace.didWakeNotification)]
        case .wentToBackground: return [(workspace, NSWorkspace.willSleepNotification)]
        case .becameActive: return [(center, NSApplication.didBecomeActiveNotification)]
        case .pictureActivated:
            return [(center, NSWindow.didDeminiaturizeNotification), (center, NSApplication.didUnhideNotification)]
        case .pictureDeactivated:
            return [(center, NSWindow.didMiniaturizeNotification), (center, NSApplication.didHideNotification)]
        }
        #endif
    }

    // MARK: The screen

    /// The fastest rate this device's screen shows: 120 on ProMotion, 60 elsewhere.
    static func screenMaximumFPS() -> Int {
        #if canImport(UIKit)
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        // `connectedScenes` is unordered: prefer the scene the user is looking at.
        let screen = (scenes.first { $0.activationState == .foregroundActive } ?? scenes.first)?.screen
        return max(30, screen?.maximumFramesPerSecond ?? 60)
        #else
        let screen = pictureScreen() ?? NSApp?.keyWindow?.screen ?? NSScreen.main
        return max(30, screen?.maximumFramesPerSecond ?? 60)
        #endif
    }

    #if !canImport(UIKit)
    /// The screen the picture's window is on (the viewer sets it, ViewerWindowController): a viewport asks
    /// for that screen's rate, not the key window's, which may be another app's on another display.
    static var pictureScreen: () -> NSScreen? = { nil }
    #endif

    // MARK: Files

    /// Where the session code keeps its caches (a saved Mac's tile picture: StreamClient+Remote). iOS: the
    /// app's own Caches. The Mac: a folder in the user's Caches named for this bundle (the bare test
    /// binary's for its process), so Sill.app and a test run never share, or prune, each other's files.
    static var cachesDirectory: URL? {
        #if canImport(UIKit)
        return FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first
        #else
        let name = Bundle.main.bundleIdentifier ?? ProcessInfo.processInfo.processName
        return FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first?
            .appendingPathComponent(name, isDirectory: true)
        #endif
    }

    /// How a kept picture is written. iOS: with complete protection (unreadable while the device is
    /// locked). The Mac: atomically, with no protection class; whether macOS applies one to a file outside
    /// an app's container was never measured here, a write it refused would vanish in the caller's `try?`,
    /// and FileVault protects the disk.
    static var keptFileOptions: Data.WritingOptions {
        #if canImport(UIKit)
        return [.atomic, .completeFileProtection]
        #else
        return [.atomic]
        #endif
    }

    /// The attributes of the folder a kept picture goes in, as `keptFileOptions`.
    static var keptFolderAttributes: [FileAttributeKey: Any] {
        #if canImport(UIKit)
        return [.protectionKey: FileProtectionType.complete]
        #else
        return [:]
        #endif
    }

    // MARK: Discovery

    /// The Macs whose Direct Wireless Connection was on when this device last saw them, as the connect
    /// screen's discovery weighs them (DiscoveryPolicy.decide's `remembered`): one missing from the network
    /// for 3 s starts the nearby (peer-to-peer) browser by itself, until a connection is ready. iOS: every
    /// one remembered. The Mac: none, so it never searches nearby by itself. Its client lives from the first
    /// Connect to Another Mac… until Quit, with every window closed too, and a peer-to-peer browse turns AWDL
    /// on in this Mac's process, whose radio then leaves its Wi-Fi channel (stalls up to ~97 ms) under this
    /// Mac's own host's devices; iOS ends the browse when it suspends the app, macOS never would. The viewer
    /// spec's §1 keeps the Mac client's discovery to Bonjour on the network, and its connect window offers no
    /// Search Nearby.
    static func nearbyLookouts(_ remembered: [String]) -> Set<String> {
        #if canImport(UIKit)
        return Set(remembered)
        #else
        return []
        #endif
    }

    // MARK: Pairing and the Mac a session reached

    /// Whether a pairing may say it came over the USB cable (DiscoveryPolicy.onCable, docs/home-pairing-
    /// plan.md §7.5): an iPhone's or iPad's, which the Mac's host knows by its NCM interface. Never a Mac's:
    /// no host pairs a Mac over a cable (the viewer spec's §1), and a link-local Thunderbolt Bridge or
    /// Ethernet link between two Macs would look like one.
    static var claimsCable: Bool {
        #if canImport(UIKit)
        return true
        #else
        return false
        #endif
    }

    /// The words a session ends with when this client must not view the Mac it reached, by the launch ID
    /// in that Mac's window list; nil to go on. Never on iOS. On the Mac, the Mac itself: Sill.app's own
    /// host, reached by its own address or name (the viewer spec's §8). StreamClient ends the session as a
    /// Mac's notice would, with these words and no reconnect.
    static func refusal(ofHost launchID: String?) -> String? {
        #if canImport(UIKit)
        return nil
        #else
        guard let launchID, launchID == ClientHost.facts.launchID else { return nil }
        return "This is this Mac."
        #endif
    }

    #if !canImport(UIKit)
    // MARK: The device key (DeviceIdentity)

    /// The key's holder while this run keeps it off every keychain (the bare test binary), else nil.
    static var deviceKeyFile: DeviceKeyFile? { ClientHost.keyFile }

    /// What every query and add of the device key carries: the data-protection keychain and its group in
    /// an entitled Sill.app; nothing for the login keychain.
    static var keychainAttributes: [String: Any] {
        guard case .keychain(let group?) = ClientHost.facts.deviceKeyStore else { return [:] }
        return [kSecUseDataProtectionKeychain as String: true, kSecAttrAccessGroup as String: group]
    }

    /// The key's accessibility: iOS's in the data-protection keychain; none in the login keychain, which
    /// keeps no such class (the host's own items there set none either, KeychainIdentityStore).
    static var deviceKeyAccessible: CFString? {
        guard case .keychain(_?) = ClientHost.facts.deviceKeyStore else { return nil }
        return kSecAttrAccessibleWhenUnlockedThisDeviceOnly
    }
    #endif
}
