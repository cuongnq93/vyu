import Foundation
import Observation
import VyuHostCore

/// The app's settings: the host's knobs (`config`) and a few facts the UI remembers, all in
/// UserDefaults (the bundle's domain, io.github.cuongnq93.vyu.mac; the bare VyuMenuBar binary's is
/// "VyuMenuBar"). Main actor, like everything that shows or changes them.
///
/// One path to the host: the menu, the Settings panes, the debug hooks and connected devices (through
/// the coordinator's `onDeviceSettingsChange`, which the model points here) all assign `config`.
/// Its didSet saves what changed and calls `onChange`, which the model points at
/// `StreamCoordinator.setTarget`, synchronously, so the host's target and `config` never disagree
/// between two main-actor turns. No sliders anywhere: one change is one apply and at most one
/// restart.
///
/// Defaults are registered from `HostConfig.app`: the CLI's (`HostConfig.standard`) with the virtual
/// display and Send Audio on (Noah, 2026-10-27), so a fresh install streams like the CLI with
/// `--virtual-display --audio`.
/// Registered, never written: a key a change saved always wins over them (`virtualDisplay` 0 stays
/// off whatever the default), and launch arguments override for one run without being saved
/// (`-maxFPS 60`, `-virtualDisplay 0`), because a save writes only the keys a change touched. Launch
/// at login is not stored here: SMAppService is its source of truth (LoginItem.swift).
///
/// Remote Access, its port and the internet switch are the Mac's alone: they come from here (the
/// menu, the Remote Access pane, -VyuSetAfter), never from a device. The trust list, the keys and
/// Require pairing never live here: any process of the same user can write these defaults
/// (KeychainIdentityStore; docs/home-pairing-plan.md §6.5). `config.requirePairing` only carries
/// the stored value to the host (AppModel.setRequirePairing), and `save(changedFrom:)` never writes it.
///
/// Away from home (docs/remote-bundle-plan.md §5): the away quality is saved under its own keys,
/// `awayBitrate` and `awayCaptureScale`, never over `bitrate` and `captureScale`; a device away sets
/// it, and so does Settings › Streaming's "Away from home" section. Until the first change the keys do
/// not exist (`defaults read … awayBitrate` says so), which is how Low · Standard reads.
///
/// `updateCheck` (automatic update checks) is here too, outside HostConfig: it moves no listener and
/// no pipeline. What the checks found is UpdateChecker's own (updateLastCheck, updateETag,
/// updateLatestTag, updateLatestURL, updateNotifiedTag, in the same defaults). So is
/// `showPairingWindowToScreenSharing` (Settings › Devices, issue #108): only the pairing window reads
/// it, never the host, and it lives here rather than beside Require pairing because it lets no device
/// in (PairingWindowSharing).
@MainActor @Observable
final class HostSettings {
    enum Key {
        static let maxFPS = "maxFPS", captureScale = "captureScale", bitrate = "bitrate"
        static let awayBitrate = "awayBitrate", awayCaptureScale = "awayCaptureScale"
        static let prioritizeSpeed = "prioritizeSpeed", virtualDisplay = "virtualDisplay", directWireless = "directWireless"
        static let remoteAccess = "remoteAccess", remotePort = "remotePort", internetAccess = "internetAccess"
        static let remoteAddressName = "remoteAddressName", remoteDevicesSeen = "remoteDevicesSeen"
        static let settingsTab = "settingsTab", permissionsOnboardingDismissed = "permissionsOnboardingDismissed"
        static let askedScreenRecording = "askedScreenRecording", askedAccessibility = "askedAccessibility"
        static let logShowsStats = "logShowsStats"
        static let updateCheck = "updateCheck"
        static let shareClipboard = "shareClipboard"
        static let clipboardFileLimit = "clipboardFileLimit"
        static let sendAudio = "sendAudio"
        static let showPairingWindowToScreenSharing = "showPairingWindowToScreenSharing"
        static let oneTimePassword = "oneTimePassword"
    }

    var config: HostConfig {
        didSet {
            guard config != oldValue else { return }
            save(changedFrom: oldValue)
            onChange?()
        }
    }
    /// Called after `config` changed and was saved, on the main actor, before the assignment returns.
    @ObservationIgnored var onChange: (@MainActor () -> Void)?

    /// The Settings tab shown last, reopened next time.
    var settingsTab: SettingsTab { didSet { defaults.set(settingsTab.rawValue, forKey: Key.settingsTab) } }
    /// The user closed the onboarding Settings window while a permission was still missing: later
    /// launches (a login item, say) only mark the status item. Cleared once both are allowed.
    var permissionsOnboardingDismissed: Bool { didSet { defaults.set(permissionsOnboardingDismissed, forKey: Key.permissionsOnboardingDismissed) } }
    /// The system's permission alerts appear once per app; after that, Allow… opens System Settings.
    var askedScreenRecording: Bool { didSet { defaults.set(askedScreenRecording, forKey: Key.askedScreenRecording) } }
    var askedAccessibility: Bool { didSet { defaults.set(askedAccessibility, forKey: Key.askedAccessibility) } }
    /// The Log window shows the once-a-second stats and client lines.
    var logShowsStats: Bool { didSet { defaults.set(logShowsStats, forKey: Key.logShowsStats) } }
    /// The router's dynamic DNS name for the internet switch ("home.example.net", or with ":port"
    /// when the router forwards another outside port); "" for none. Not in HostConfig: it changes
    /// no listener, only the addresses devices learn (`RemoteAccess.setAddressName`).
    var remoteAddressName: String {
        didSet {
            guard remoteAddressName != oldValue else { return }
            defaults.set(remoteAddressName, forKey: Key.remoteAddressName)
            onAddressNameChange?()
        }
    }
    @ObservationIgnored var onAddressNameChange: (@MainActor () -> Void)?
    /// "Check for updates automatically" (Settings › General): once a day, GitHub's releases feed
    /// (UpdateChecker). On by default; `-updateCheck 0` turns it off for one run without saving.
    var updateCheck: Bool {
        didSet {
            guard updateCheck != oldValue else { return }
            defaults.set(updateCheck, forKey: Key.updateCheck)
            print("Update check: automatic checks \(updateCheck ? "on" : "off").")
            onUpdateCheckChange?()
        }
    }
    @ObservationIgnored var onUpdateCheckChange: (@MainActor () -> Void)?
    /// "Show the pairing window to screen sharing" (Settings › Devices; issue #108): Screen Sharing,
    /// Apple Remote Desktop and VNC apps show the pairing window, its QR code and its code, so a Mac
    /// used through them can pair (PairingWindowSharing). Off by default; a window already open
    /// follows a change at once (the app delegate's hook). `-showPairingWindowToScreenSharing 1`
    /// turns it on for one run without saving.
    var showPairingWindowToScreenSharing: Bool {
        didSet {
            guard showPairingWindowToScreenSharing != oldValue else { return }
            defaults.set(showPairingWindowToScreenSharing, forKey: Key.showPairingWindowToScreenSharing)
            print(PairingWindowSharing.line(on: showPairingWindowToScreenSharing))
            onPairingWindowSharingChange?()
        }
    }
    @ObservationIgnored var onPairingWindowSharingChange: (@MainActor () -> Void)?

    /// The one-time password's switch (Settings › Devices, spec §5.1): off by default. The Mac's alone; a
    /// device never sets it. The app hands it to the host as it changes (AppModel). Vyu.app reads it at
    /// launch from its own saved defaults alone: `-oneTimePassword YES`, which any process that starts
    /// Vyu.app could give it, is ignored with a line (AppIdentity.switchAtLaunch); the bare binary takes it.
    var oneTimePassword: Bool {
        didSet {
            guard oneTimePassword != oldValue else { return }
            defaults.set(oneTimePassword, forKey: Key.oneTimePassword)
            onOneTimePasswordChange?()
        }
    }
    @ObservationIgnored var onOneTimePasswordChange: (@MainActor () -> Void)?

    @ObservationIgnored private let defaults: UserDefaults

    /// `bundled`: Vyu.app itself (AppModel.bundled), which takes no launch argument for a setting that bears
    /// on who gets in.
    init(defaults: UserDefaults = .standard, bundled: Bool = AppModel.bundled) {
        self.defaults = defaults
        let base = HostConfig.app
        defaults.register(defaults: [
            Key.maxFPS: base.maxFPS,
            Key.captureScale: Double(base.captureScale),
            Key.bitrate: base.bitrate,
            Key.awayBitrate: base.awayBitrate,
            Key.awayCaptureScale: Double(base.awayCaptureScale),
            Key.prioritizeSpeed: base.prioritizeSpeed,
            // On, unlike the CLI (Noah, 2026-10-27): an install that never set the key streams a picked
            // window from the virtual display; one whose user or device turned it off keeps it off.
            Key.virtualDisplay: base.virtualDisplay,
            // Off, like the CLI: an existing install has no key, so it stops asking for AWDL.
            Key.directWireless: base.directWireless,
            // Off, and the internet switch too: only the Mac's own user widens exposure.
            Key.remoteAccess: base.remoteAccess,
            Key.remotePort: base.remotePort,
            Key.internetAccess: base.internetAccess,
            Key.remoteAddressName: "",
            // On: a Mac told of a new release is a Mac that gets the fixes (UpdatePolicy).
            Key.updateCheck: true,
            // On, like the CLI: each device has its own switch.
            Key.shareClipboard: base.shareClipboard,
            // 64 MB (ClipboardFiles.defaultLimit): modest over a remote link, enough for the documents
            // and pictures a person copies between their own Macs; Settings › General changes it.
            Key.clipboardFileLimit: base.clipboardFileLimit,
            // On, unlike the CLI (Noah, 2026-10-27: "Send Audio should be on by default"); a saved key
            // wins. The Mac keeps playing its own sound too.
            Key.sendAudio: base.sendAudio,
            // Off: whoever can see this Mac's screen remotely could read a code (PairingWindowSharing).
            Key.showPairingWindowToScreenSharing: false,
            // Off: a guest's way in is the Mac's own choice (spec §5.1).
            Key.oneTimePassword: false,
        ])
        config = HostConfig(maxFPS: defaults.integer(forKey: Key.maxFPS),
                            captureScale: CGFloat(defaults.double(forKey: Key.captureScale)),
                            bitrate: defaults.integer(forKey: Key.bitrate),
                            awayBitrate: defaults.integer(forKey: Key.awayBitrate),
                            awayCaptureScale: CGFloat(defaults.double(forKey: Key.awayCaptureScale)),
                            prioritizeSpeed: defaults.bool(forKey: Key.prioritizeSpeed),
                            virtualDisplay: defaults.bool(forKey: Key.virtualDisplay),
                            directWireless: defaults.bool(forKey: Key.directWireless),
                            remoteAccess: defaults.bool(forKey: Key.remoteAccess),
                            remotePort: defaults.integer(forKey: Key.remotePort),
                            internetAccess: defaults.bool(forKey: Key.internetAccess),
                            // Never a default or a launch argument: it lives with the trust list
                            // (the identity store), from which AppModel reads it at launch, before
                            // the host starts, and to which the Devices pane saves it.
                            requirePairing: base.requirePairing,
                            shareClipboard: defaults.bool(forKey: Key.shareClipboard),
                            clipboardFileLimit: defaults.integer(forKey: Key.clipboardFileLimit),
                            sendAudio: defaults.bool(forKey: Key.sendAudio)).validated()
        remoteAddressName = defaults.string(forKey: Key.remoteAddressName) ?? ""
        updateCheck = defaults.bool(forKey: Key.updateCheck)
        showPairingWindowToScreenSharing = defaults.bool(forKey: Key.showPairingWindowToScreenSharing)
        // Its own domain, never the argument domain, in Vyu.app (the security review of 2026-11-08). No
        // bundle identifier (Vyu.app's executable through a link) reads as never saved: off.
        let saved = Bundle.main.bundleIdentifier.flatMap { defaults.persistentDomain(forName: $0) }?[Key.oneTimePassword] as? Bool
        let given = defaults.volatileDomain(forName: UserDefaults.argumentDomain)[Key.oneTimePassword] != nil
        let oneTime = AppIdentity.switchAtLaunch(bundled: bundled, saved: saved, argumentGiven: given,
                                                 merged: defaults.bool(forKey: Key.oneTimePassword))
        oneTimePassword = oneTime.on
        if oneTime.argumentIgnored {
            print("oneTimePassword ignored: Vyu.app takes the one-time password’s switch only from Settings › Devices, never from its arguments.")
        }
        settingsTab = defaults.string(forKey: Key.settingsTab).flatMap(SettingsTab.init(rawValue:)) ?? .general
        permissionsOnboardingDismissed = defaults.bool(forKey: Key.permissionsOnboardingDismissed)
        askedScreenRecording = defaults.bool(forKey: Key.askedScreenRecording)
        askedAccessibility = defaults.bool(forKey: Key.askedAccessibility)
        logShowsStats = defaults.bool(forKey: Key.logShowsStats)
    }

    /// Writes only the keys that changed, so a launch-argument override of another key is not
    /// made permanent by an unrelated change.
    private func save(changedFrom old: HostConfig) {
        if config.maxFPS != old.maxFPS { defaults.set(config.maxFPS, forKey: Key.maxFPS) }
        if config.captureScale != old.captureScale { defaults.set(Double(config.captureScale), forKey: Key.captureScale) }
        if config.bitrate != old.bitrate { defaults.set(config.bitrate, forKey: Key.bitrate) }
        if config.awayBitrate != old.awayBitrate { defaults.set(config.awayBitrate, forKey: Key.awayBitrate) }
        if config.awayCaptureScale != old.awayCaptureScale { defaults.set(Double(config.awayCaptureScale), forKey: Key.awayCaptureScale) }
        if config.prioritizeSpeed != old.prioritizeSpeed { defaults.set(config.prioritizeSpeed, forKey: Key.prioritizeSpeed) }
        if config.virtualDisplay != old.virtualDisplay { defaults.set(config.virtualDisplay, forKey: Key.virtualDisplay) }
        if config.directWireless != old.directWireless { defaults.set(config.directWireless, forKey: Key.directWireless) }
        if config.remoteAccess != old.remoteAccess { defaults.set(config.remoteAccess, forKey: Key.remoteAccess) }
        if config.remotePort != old.remotePort { defaults.set(config.remotePort, forKey: Key.remotePort) }
        if config.internetAccess != old.internetAccess { defaults.set(config.internetAccess, forKey: Key.internetAccess) }
        if config.shareClipboard != old.shareClipboard { defaults.set(config.shareClipboard, forKey: Key.shareClipboard) }
        if config.clipboardFileLimit != old.clipboardFileLimit { defaults.set(config.clipboardFileLimit, forKey: Key.clipboardFileLimit) }
        if config.sendAudio != old.sendAudio { defaults.set(config.sendAudio, forKey: Key.sendAudio) }
    }

    // MARK: Remote devices seen (display only)

    /// When each paired device last connected from away and how, by its key prefix: the Remote
    /// Access pane's "last connected", kept across launches. Display only, never trust.
    func remoteDevicesSeen() -> [String: (at: Date, route: String)] {
        guard let raw = defaults.dictionary(forKey: Key.remoteDevicesSeen) else { return [:] }
        var out: [String: (at: Date, route: String)] = [:]
        for (prefix, value) in raw {
            guard let entry = value as? [String: Any], let at = entry["at"] as? Double, let route = entry["route"] as? String else { continue }
            out[prefix] = (Date(timeIntervalSince1970: at), route)
        }
        return out
    }

    /// Saves one device's record, at most once a minute per device (a device that reconnects every
    /// few seconds must not write defaults every few seconds), and keeps only `keep` (the paired
    /// devices' prefixes).
    func rememberRemoteDevice(_ prefix: String, at: Date, route: String, keep: Set<String>) {
        var raw = defaults.dictionary(forKey: Key.remoteDevicesSeen) ?? [:]
        if let entry = raw[prefix] as? [String: Any], let last = entry["at"] as? Double,
           at.timeIntervalSince1970 - last < 60, entry["route"] as? String == route { return }
        raw[prefix] = ["at": at.timeIntervalSince1970, "route": route]
        raw = raw.filter { keep.contains($0.key) }
        defaults.set(raw, forKey: Key.remoteDevicesSeen)
    }

    /// Drops the record of a device that was removed.
    func forgetRemoteDevice(_ prefix: String) {
        guard var raw = defaults.dictionary(forKey: Key.remoteDevicesSeen), raw[prefix] != nil else { return }
        raw[prefix] = nil
        defaults.set(raw, forKey: Key.remoteDevicesSeen)
    }
}
