import AppKit
import SwiftUI
import VyuClient
import VyuHostCore
import StreamProtocol

/// Test hooks, read from the launch arguments like the iOS app's -VyuLayout harness. Each does
/// nothing unless it is passed, so they stay in release builds, where the tests run.
///
///     --synthetic                              the Desktop is a test pattern and nothing is
///                                              advertised, as with the CLI (test clients connect
///                                              to the port in the "Status: Test Pattern Mode" line)
///     -VyuLogFile <path>                      log file instead of ~/Library/Logs/Vyu/Vyu.log
///     -VyuSetAfter '<s> key=value[,key=value][; <s> …]'
///                                              change settings s seconds after launch, exactly as
///                                              a control would (maxFPS, captureScale, bitrate,
///                                              awayBitrate, awayCaptureScale,
///                                              prioritizeSpeed, virtualDisplay, directWireless,
///                                              sendAudio, remoteAccess, remotePort, internetAccess,
///                                              shareClipboard, remoteAddressName=host[:port],
///                                              updateCheck, showPairingWindowToScreenSharing=0|1,
///                                              oneTimePassword=0|1,
///                                              requirePairing=0|1). Saved like any change
///                                              (requirePairing in the identity store: memory, or
///                                              VYU_TEST_REMOTE_DIR)
///     -requirePairing YES|NO                   Require pairing at launch, saved in the identity
///                                              store as the Devices pane saves it
///     -VyuPairAfter <s>                       open a pairing window (Pair iPhone or iPad…) s
///                                              seconds after launch. With --synthetic and
///                                              VYU_TEST_REMOTE_DIR the link and the code are
///                                              also left there as pairing.url and pairing.code
///                                              (0600), never printed (the log copies stdout)
///     -VyuCancelPairingAfter '<s>[; <s> …]'   close the pairing window as its Cancel does (a
///                                              window a device opened quiets its asker), s
///                                              seconds after launch
///     -VyuUnpairAfter <s>                     remove every paired device s seconds after launch
///     -VyuPasswordAfter '<s> TEXT|remove[; …]' set the unattended password to TEXT (or remove it) s
///                                              seconds after launch, as Settings › Devices' sheet
///                                              does; one line says whether it was kept, never TEXT
///     -VyuCableNoticeAfter <s>                show the notice for a device paired over the USB
///                                              cable (a sample one) s seconds after launch
///     -VyuMenuAfter '<s>[; <s> …]'            print the status menu as menu.txt shows it, one
///                                              "VyuMenuAfter <s> s: " line per line, s seconds
///                                              after launch (the "‹device› Wants to Pair",
///                                              older-device and "Devices Can’t Connect" items);
///                                              the macOS firewall is asked again first, as the
///                                              menu does when it opens, its answer shown by the
///                                              next print
///     -VyuQuitAfter <s>                       Quit (NSApp.terminate) s seconds after launch
///     -VyuUpdateFeed <url>                    the update check asks this feed instead of GitHub:
///                                              a feed on this Mac only (http or https to
///                                              127.0.0.1, ::1 or localhost; anything else is
///                                              ignored with one line). With it any http or https
///                                              release page counts, and test pattern mode checks
///     -VyuUpdateNow 1                         one check right after the host starts, as Check Now
///     -VyuUpdateVersion <v>                   the version the check compares (the bare binary has
///                                              none, so it never checks without this)
///     -VyuUpdateInterval <s>                  the check's 24 hours become s seconds (the hour's
///                                              retry s/24, at least 1 s; the launch delay at most
///                                              s; no jitter)
///     -VyuPrintMenuAfter <s>                  print the status menu as it would open (as menu.txt
///                                              draws it, "menu: " before each line) and Settings ›
///                                              General's update and firewall lines, s seconds
///                                              after launch
///     -VyuSettingsAfter '<s> <tab>[; <s> <tab> …]'
///                                              open Settings on that tab s seconds after launch,
///                                              as the menu does, and 0.6 s later print the window's
///                                              frame, its pane's whole height and how much shows,
///                                              the visible frame it fits and the cap (issue #59).
///                                              A tab by its name or the start of one (remote,
///                                              general, virtual); close closes the window; report
///                                              prints it as it stands; end scrolls the pane to its
///                                              last row; height=<points> sets
///                                              -VyuTestScreenHeight (0: the screen's own) and
///                                              posts the screens' change, as the Dock or a
///                                              display would
///     -VyuMainWindowAfter '<s>[; <s> …]'      open the main window (the status menu's Open Vyu) s
///                                              seconds after launch and print what it lists: the
///                                              header, what needs the user, each device and guest
///                                              row, and whether the Macs group shows
///     -VyuMainWindowShot <dir>                each -VyuMainWindowAfter step also writes the window
///                                              (title bar, toolbar, both groups) to
///                                              <dir>/main-<s>s.png
///     -VyuTailnetStatus <path>                the Discovered tab's Tailscale source reads that file in
///                                              place of running `tailscale status --json`, and the pane
///                                              opens on Discovered (whose appearing asks for a scan); the
///                                              probe itself is the real one. It also lets a run with
///                                              -VyuViewerNoBrowse look on the tailnet (loopback.sh's
///                                              tailnet run)
///     -VyuTestScreenHeight <points>           the Settings window fits the top <points> of its
///                                              screen's visible frame, as if the screen were that
///                                              short with the Dock at its bottom
///     -VyuSettingsShot <dir>                  each -VyuSettingsAfter step also writes the window
///                                              (title bar, toolbar, pane) to <dir>/settings-<s>s-<tab>.png
///     -VyuRenderPreviews <dir>                write the Settings panes (the Devices and Remote
///                                              Access panes in each of their states, General's
///                                              update section in each of its, General with
///                                              the macOS firewall's line and that line alone in
///                                              each of its verdicts), the pairing
///                                              window's states and the cable notice,
///                                              status cards, glyphs and menu.txt to <dir>, then
///                                              exit (no Screen Recording needed: views render
///                                              offscreen; no identity is loaded, no listener)
///     -VyuReadmeShots <dir>                   write the four pictures the README shows, light and
///                                              dark, each window with its title bar, then exit;
///                                              made-up Macs, devices and desktop, nothing of this
///                                              Mac's (Scripts/make-readme-shots.sh runs it)
///
/// These are the bare VyuMenuBar binary's (defaults domain "VyuMenuBar"; delete it after). Vyu.app
/// itself (`AppModel.bundled`: Vyu's own code wherever it runs from, AppIdentity) ignores every
/// `-Vyu…After` hook and `-requirePairing`, each with one line (docs/home-pairing-plan.md §6.6):
/// they open, answer or remove pairings, or change what the doors admit, and any process of this
/// user can start Vyu.app, or a copy of it, with arguments, which then runs with Vyu's Screen
/// Recording and Accessibility grants. `-VyuTestScreenHeight` and
/// `-VyuSettingsShot` go with `-VyuSettingsAfter` and are ignored the same way: Vyu.app has no
/// use for them. `--synthetic`, `-VyuLogFile`,
/// `-VyuRenderPreviews` and the update check's `-VyuUpdateFeed`, `-VyuUpdateNow`,
/// `-VyuUpdateVersion` and `-VyuUpdateInterval` stay: they bear on no door and no pairing (a feed
/// on this Mac only). A test host shows no macOS notification: it has no bundle for
/// UNUserNotificationCenter to answer about (UpdateChecker.Configuration.notifications).
///
/// The bare binary (and any --synthetic run) never touches the login keychain: its identity lives
/// in VYU_TEST_REMOTE_DIR or in memory (AppModel.makeRemoteAccess).
///
/// The timers are run-loop Timers, never Tasks: NSApp.terminate may run a modal loop, which from
/// a Task would stall the main queue (see AppDelegate).
@MainActor
enum DebugHooks {
    /// Where the log file goes. Read before the app starts (main.swift).
    nonisolated static var logFileURL: URL {
        if let path = UserDefaults.standard.string(forKey: "VyuLogFile"), !path.isEmpty {
            return URL(fileURLWithPath: (path as NSString).expandingTildeInPath)
        }
        let library = FileManager.default.urls(for: .libraryDirectory, in: .userDomainMask).first
            ?? FileManager.default.homeDirectoryForCurrentUser.appendingPathComponent("Library")
        return library.appendingPathComponent("Logs/Vyu/Vyu.log")
    }

    /// The timed hooks, which Vyu.app itself ignores.
    static let timedHooks = ["VyuSetAfter", "VyuPairAfter", "VyuCancelPairingAfter", "VyuUnpairAfter",
                             "VyuCableNoticeAfter", "VyuPasswordAfter", "VyuMenuAfter", "VyuPrintMenuAfter",
                             "VyuSettingsAfter", "VyuMainWindowAfter", "VyuQuitAfter"]
    /// The Settings and main windows' test arguments (issue #59), which Vyu.app itself ignores too.
    static let windowHooks = ["VyuTestScreenHeight", "VyuSettingsShot", "VyuMainWindowShot",
                              "VyuTailnetStatus"]

    /// TEST ONLY (-VyuTestScreenHeight <points>, and -VyuSettingsAfter's height=): the Settings
    /// window fits the top <points> of its screen's visible frame (SettingsWindowFit.visible). Nil in
    /// Vyu.app itself, and without it.
    static var testScreenHeight: CGFloat? = {
        guard !AppModel.bundled else { return nil }
        let h = UserDefaults.standard.double(forKey: "VyuTestScreenHeight")
        return h > 0 ? CGFloat(h) : nil
    }()

    /// The update check's configuration: GitHub and the plan's schedule, with the running version
    /// from the bundle, unless the test arguments above say otherwise. Read once, when the model is
    /// made; nothing here makes a request. `notifications` is Vyu.app's alone.
    static func updateConfiguration(testPattern: Bool, notifications: Bool) -> UpdateChecker.Configuration {
        let defaults = UserDefaults.standard
        var c = UpdateChecker.Configuration()
        c.testPattern = testPattern
        c.notifications = notifications
        c.running = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String
        if let v = defaults.string(forKey: "VyuUpdateVersion"), !v.isEmpty { c.running = v }
        if let raw = defaults.string(forKey: "VyuUpdateFeed"), !raw.isEmpty {
            if let url = URL(string: raw), UpdatePolicy.isLocalFeed(url) {
                c.feed = url
                c.testFeed = true
            } else {
                print("VyuUpdateFeed ignored: only a feed on this Mac (127.0.0.1, ::1 or localhost) is allowed.")
            }
        }
        c.checkAtStart = defaults.bool(forKey: "VyuUpdateNow")
        let interval = defaults.double(forKey: "VyuUpdateInterval")
        if interval > 0 {
            c.period = interval
            c.retry = max(1, interval / 24)
            c.launchDelay = min(UpdatePolicy.launchDelay, interval)
            c.jitter = 0
        }
        return c
    }

    /// The timed hooks, counted from now (launch). In Vyu.app, one line for each that was given.
    static func schedule(model: AppModel) {
        let defaults = UserDefaults.standard
        if AppModel.bundled {
            for name in timedHooks + windowHooks where defaults.object(forKey: name) != nil {
                print("-\(name) ignored: Vyu.app itself takes no test hook (use the bare VyuMenuBar binary).")
            }
            return
        }
        if let spec = defaults.string(forKey: "VyuSetAfter") {
            for step in spec.split(separator: ";") {
                let parts = step.trimmingCharacters(in: .whitespaces).split(separator: " ", maxSplits: 1)
                guard parts.count == 2, let delay = Double(parts[0]) else {
                    print("VyuSetAfter: can’t read “\(step)”; expected '<seconds> key=value[,key=value]'")
                    continue
                }
                let changes = parts[1].split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }
                after(delay) {
                    var config = model.settings.config
                    var addressName: String?
                    var requirePairing: Bool?
                    var updateCheck: Bool?
                    var pairingSharing: Bool?
                    var oneTime: Bool?
                    for change in changes {
                        apply(change, to: &config, addressName: &addressName, requirePairing: &requirePairing, updateCheck: &updateCheck,
                              pairingSharing: &pairingSharing, oneTime: &oneTime)
                    }
                    print("VyuSetAfter \(parts[0]) s: \(changes.joined(separator: ", "))")
                    model.settings.config = config    // one assignment: several keys, one apply
                    if let addressName { model.settings.remoteAddressName = addressName }
                    if let updateCheck { model.settings.updateCheck = updateCheck }
                    if let pairingSharing { model.settings.showPairingWindowToScreenSharing = pairingSharing }
                    if let oneTime { model.settings.oneTimePassword = oneTime }
                    // Through the identity store first, as the Devices pane's switch goes.
                    if let requirePairing { model.setRequirePairing(requirePairing) }
                }
            }
        }
        // -VyuPasswordAfter '<s> TEXT|remove[; …]': what Settings › Devices' sheet and Remove do. The
        // text is split at the first space only and never printed.
        if let spec = defaults.string(forKey: "VyuPasswordAfter") {
            for step in spec.split(separator: ";") {
                let parts = step.trimmingCharacters(in: .whitespaces).split(separator: " ", maxSplits: 1)
                guard parts.count == 2, let delay = Double(parts[0]) else {
                    print("VyuPasswordAfter: can’t read a step; expected '<seconds> TEXT|remove'")
                    continue
                }
                let text = String(parts[1])
                after(delay) {
                    if text == "remove" {
                        let why = model.removeUnattendedPassword()
                        print(why.map { "Settings: unattended password not removed: \($0)" } ?? "Settings: unattended password removed")
                    } else {
                        // The sheet's own call: a task off the timer (the host's key derivation awaits).
                        Task { @MainActor in
                            let why = await model.setUnattendedPassword(text)
                            print(why.map { "Settings: unattended password not set: \($0.reason)" } ?? "Settings: unattended password set")
                        }
                    }
                }
            }
        }
        let pairAfter = defaults.double(forKey: "VyuPairAfter")
        if pairAfter > 0 {
            after(pairAfter) {
                print("VyuPairAfter \(pairAfter) s: opening a pairing window")
                model.pairDevice()
            }
        }
        for delay in times(defaults.string(forKey: "VyuCancelPairingAfter")) {
            after(delay) {
                let wasShown = model.closePairingWindow?() ?? false
                if !wasShown { model.cancelPairing() }
                print("VyuCancelPairingAfter \(delay) s: \(wasShown ? "closed the pairing window" : "no pairing window on screen; cancelled")")
            }
        }
        let unpairAfter = defaults.double(forKey: "VyuUnpairAfter")
        if unpairAfter > 0 {
            after(unpairAfter) {
                let ids = model.coordinator?.status.snapshot.remote?.paired.map(\.id) ?? []
                print("VyuUnpairAfter \(unpairAfter) s: removing \(ids.count) paired device\(ids.count == 1 ? "" : "s")")
                for id in ids { model.removeDevice(id) }
            }
        }
        let noticeAfter = defaults.double(forKey: "VyuCableNoticeAfter")
        if noticeAfter > 0 {
            after(noticeAfter) {
                print("VyuCableNoticeAfter \(noticeAfter) s: showing the cable notice for a sample device")
                model.showCableNotice?(CableNotice(name: "iPad (iPad14,1)", fingerprint: "sample"))
            }
        }
        for delay in times(defaults.string(forKey: "VyuMenuAfter")) {
            after(delay) {
                model.permissions.refresh()
                model.coordinator?.checkFirewall()   // as the menu does when it opens; the answer shows at the next
                for line in MenuBuilder.dump(MenuBuilder.entries(for: model)).split(separator: "\n") {
                    print("VyuMenuAfter \(delay) s: \(line)")
                }
            }
        }
        let printAfter = defaults.double(forKey: "VyuPrintMenuAfter")
        if printAfter > 0 {
            after(printAfter) {
                model.permissions.refresh()
                model.loginItem.refresh()
                model.coordinator?.checkFirewall()   // as the menu does when it opens
                print("VyuPrintMenuAfter \(printAfter) s:")
                let text = MenuBuilder.dump(MenuBuilder.entries(for: model))
                for line in text.split(separator: "\n", omittingEmptySubsequences: false) where !line.isEmpty { print("menu: \(line)") }
                print("Settings › General's update line: \(model.updates.pane.line)")
                // The macOS firewall's line as the pane shows it (FirewallRule), with its command.
                let firewall = model.coordinator?.status.snapshot.firewall
                if let firewall, let line = FirewallRule.Copy.paneLine(firewall) {
                    print("Settings › General's firewall line: \(line)\(FirewallRule.Copy.command(firewall).map { " \($0)" } ?? "")")
                } else {
                    print("Settings › General's firewall line: none (\(firewall.map { String(describing: $0) } ?? "not asked yet"))")
                }
            }
        }
        let shots = defaults.string(forKey: "VyuSettingsShot").flatMap { $0.isEmpty ? nil : $0 }
            .map { URL(fileURLWithPath: ($0 as NSString).expandingTildeInPath, isDirectory: true) }
        if let shots { try? FileManager.default.createDirectory(at: shots, withIntermediateDirectories: true) }
        for (label, delay, step) in settingsSteps(defaults.string(forKey: "VyuSettingsAfter")) {
            after(delay) {
                // Once the layout pass has sized the window.
                @MainActor func report(_ name: String) {
                    after(0.6) {
                        let controller = model.settingsWindowForTests?()
                        print("VyuSettingsAfter \(label) s: \(controller?.fitReport() ?? "no Settings window")")
                        if let shots, let controller {
                            let url = shots.appendingPathComponent("settings-\(label)s-\(name).png")
                            print("VyuSettingsAfter \(label) s: \(controller.writeShot(to: url) ? "wrote" : "couldn’t write") \(url.path)")
                        }
                    }
                }
                switch step {
                case .close:
                    model.settingsWindowForTests?()?.close()
                    print("VyuSettingsAfter \(label) s: closed Settings")
                case .tab(let tab):
                    model.showSettings?(tab)
                    report(tab.rawValue)
                case .report:
                    report("report")
                case .end:
                    let scrolled = model.settingsWindowForTests?()?.scrollPaneToEnd() ?? false
                    print("VyuSettingsAfter \(label) s: \(scrolled ? "scrolled the pane to its end" : "no pane to scroll")")
                    report("end")
                case .height(let h):
                    testScreenHeight = h > 0 ? h : nil
                    print("VyuSettingsAfter \(label) s: the test screen height is \(h > 0 ? "\(Int(h)) pt" : "the screen's own") now; posting the screens' change")
                    NotificationCenter.default.post(name: NSApplication.didChangeScreenParametersNotification, object: NSApp)
                    report("height\(Int(h))")
                }
            }
        }
        // The main window (the status menu's Open Vyu), and what it lists. It is drawn on this Mac's
        // screen, so a test that wants none should not pass this.
        let mainShots = defaults.string(forKey: "VyuMainWindowShot").flatMap { $0.isEmpty ? nil : $0 }
            .map { URL(fileURLWithPath: ($0 as NSString).expandingTildeInPath, isDirectory: true) }
        if let mainShots { try? FileManager.default.createDirectory(at: mainShots, withIntermediateDirectories: true) }
        for delay in times(defaults.string(forKey: "VyuMainWindowAfter")) {
            after(delay) {
                model.showMainWindow?(true)
                // Once the layout pass has sized the window and its list has made its rows.
                after(0.6) {
                    let controller = model.mainWindowForTests?()
                    for line in (controller?.report() ?? "no main window").split(separator: "\n") {
                        print("VyuMainWindowAfter \(delay) s: \(line)")
                    }
                    if let mainShots, let controller {
                        let url = mainShots.appendingPathComponent("main-\(delay)s.png")
                        print("VyuMainWindowAfter \(delay) s: \(controller.writeShot(to: url) ? "wrote" : "couldn’t write") \(url.path)")
                    }
                }
            }
        }
        let quitAfter = defaults.double(forKey: "VyuQuitAfter")
        if quitAfter > 0 {
            after(quitAfter) {
                print("VyuQuitAfter \(quitAfter) s: quitting")
                NSApp.terminate(nil)
            }
        }
    }

    /// A run-loop Timer `delay` seconds from now (the modal-loop rule: never a Task).
    private static func after(_ delay: Double, _ body: @escaping @MainActor () -> Void) {
        let timer = Timer(timeInterval: delay, repeats: false) { _ in
            MainActor.assumeIsolated { body() }
        }
        RunLoop.main.add(timer, forMode: .common)
    }

    private enum SettingsStep { case tab(SettingsTab), close, report, end, height(CGFloat) }

    /// "2 remote; 4 report; 6 height=700; 8 close" (-VyuSettingsAfter): each step's seconds as
    /// written, as a number, and what it does. A tab by its raw value or title, or the start of one,
    /// without spaces and in any case; a bad step is skipped with a line.
    private static func settingsSteps(_ spec: String?) -> [(String, Double, SettingsStep)] {
        guard let spec else { return [] }
        return spec.split(separator: ";").compactMap { raw in
            let parts = raw.trimmingCharacters(in: .whitespaces).split(separator: " ", maxSplits: 1).map(String.init)
            guard parts.count == 2, let delay = Double(parts[0]), delay > 0 else {
                print("VyuSettingsAfter: can’t read “\(raw)”; expected '<seconds> <tab or step>'")
                return nil
            }
            let word = parts[1].lowercased().replacingOccurrences(of: " ", with: "")
            if word == "close" { return (parts[0], delay, .close) }
            if word == "report" { return (parts[0], delay, .report) }
            if word == "end" { return (parts[0], delay, .end) }
            if word.hasPrefix("height=") {
                guard let h = Double(word.dropFirst("height=".count)), h >= 0 else {
                    print("VyuSettingsAfter: can’t read “\(parts[1])”; expected height=<points>")
                    return nil
                }
                return (parts[0], delay, .height(CGFloat(h)))
            }
            let matches = SettingsTab.allCases.filter {
                $0.rawValue.lowercased().hasPrefix(word) || $0.title.lowercased().replacingOccurrences(of: " ", with: "").hasPrefix(word)
            }
            guard matches.count == 1, let tab = matches.first else {
                print("VyuSettingsAfter: “\(parts[1])” is no step: a tab (general, devices, streaming, virtual display, permissions, remote access, or the start of one), close, report, end or height=<points>")
                return nil
            }
            return (parts[0], delay, .tab(tab))
        }
    }

    /// "3; 9.5; 15" (or "3, 9.5"): the times a hook fires; a bad entry is skipped with a line.
    private static func times(_ spec: String?) -> [Double] {
        guard let spec else { return [] }
        return spec.split(whereSeparator: { $0 == ";" || $0 == "," }).compactMap { part in
            let text = part.trimmingCharacters(in: .whitespaces)
            guard let t = Double(text), t > 0 else { print("Debug hook: can’t read “\(text)” as seconds"); return nil }
            return t
        }
    }

    private static func apply(_ change: String, to config: inout HostConfig, addressName: inout String?, requirePairing: inout Bool?,
                              updateCheck: inout Bool?, pairingSharing: inout Bool?, oneTime: inout Bool?) {
        let kv = change.split(separator: "=", maxSplits: 1).map(String.init)
        guard kv.count == 2 else { print("VyuSetAfter: can’t read “\(change)”"); return }
        let (key, value) = (kv[0], kv[1])
        let flag = ["1", "true", "yes", "on"].contains(value.lowercased())
        switch key {
        case "maxFPS": if let v = Int(value) { config.maxFPS = v }
        case "captureScale": if let v = Double(value) { config.captureScale = CGFloat(v) }
        case "bitrate": if let v = Int(value) { config.bitrate = v }
        case "awayBitrate": if let v = Int(value) { config.awayBitrate = v }
        case "awayCaptureScale": if let v = Double(value) { config.awayCaptureScale = CGFloat(v) }
        case "prioritizeSpeed": config.prioritizeSpeed = flag
        case "virtualDisplay": config.virtualDisplay = flag
        case "directWireless": config.directWireless = flag
        case "sendAudio": config.sendAudio = flag
        case "remoteAccess": config.remoteAccess = flag
        case "remotePort": if let v = Int(value) { config.remotePort = v }
        case "internetAccess": config.internetAccess = flag
        case "shareClipboard": config.shareClipboard = flag
        case "remoteAddressName": addressName = value
        case "requirePairing": requirePairing = flag
        case "updateCheck": updateCheck = flag
        case "showPairingWindowToScreenSharing": pairingSharing = flag
        case "oneTimePassword": oneTime = flag
        default: print("VyuSetAfter: no setting called \(key)")
        }
    }

    // MARK: The README's pictures

    /// -VyuReadmeShots <dir>: writes the four pictures the README shows, light and dark, and exits.
    /// Called before anything else starts, beside the previews.
    ///
    /// They are the real windows, each laid out and drawn with its title bar, with made-up Macs,
    /// devices and a made-up desktop: `Scripts/make-readme-shots.sh` runs this and copies what it
    /// writes into design/screenshots. Nothing here reads this Mac's screen, its windows, its name
    /// or its tailnet, and no window is ever ordered in.
    static func renderReadmeShotsIfAsked(model: AppModel) {
        guard let dir = UserDefaults.standard.string(forKey: "VyuReadmeShots"), !dir.isEmpty else { return }
        let out = URL(fileURLWithPath: (dir as NSString).expandingTildeInPath, isDirectory: true)
        try? FileManager.default.createDirectory(at: out, withIntermediateDirectories: true)

        // The main window as a Mac that is streaming to one device and has three Macs of its own.
        let streaming = samples().first { $0.name == "streaming" }?.snapshot ?? HostStatusSnapshot()
        let presentation = StatusText.present(snapshot: streaming,
                                              permissions: PermissionState(screenRecording: true, accessibility: true),
                                              startupError: nil, hasCoordinator: true, now: previewNow)
        let samples = pairingSamples()
        let pairing = samples.first { $0.name == "waiting" } ?? samples[0]

        for (name, appearance) in [("light", NSAppearance.Name.aqua), ("dark", .darkAqua)] {
            let main = hostingWindow(mainWindow(presentation, snapshot: streaming),
                                     size: NSSize(width: 1_000, height: 660), fullSize: true,
                                     title: MainWindowContent.windowTitle)
            shoot(main, appearance: appearance, to: out.appendingPathComponent("vyu-main-window-\(name).jpg"))

            let viewer = ViewerPreview.window(mac: "Studio Mac", showing: "Desktop",
                                              size: NSSize(width: 960, height: 600))
            shoot(viewer, appearance: appearance, to: out.appendingPathComponent("vyu-viewer-\(name).jpg"))

            let code = hostingWindow(PairDeviceView(offer: pairing.offer, status: pairing.status,
                                                    remoteAccess: pairing.remoteAccess,
                                                    actions: PairDeviceView.Actions(), now: previewNow)
                                        .environment(\.displayScale, 2),
                                     size: nil, fullSize: false, title: "Pair iPhone or iPad")
            shoot(code, appearance: appearance, to: out.appendingPathComponent("vyu-pairing-\(name).jpg"))

            let settings = SettingsWindowController(model: model)
            settings.selectForTests(.streaming)
            if let window = settings.window {
                shoot(window, appearance: appearance, to: out.appendingPathComponent("vyu-settings-\(name).jpg"))
            }
        }
        print("README pictures written to \(out.path)")
        exit(0)
    }

    /// A window around a SwiftUI view, shaped like the one Vyu opens for it.
    private static func hostingWindow<V: View>(_ view: V, size: NSSize?, fullSize: Bool, title: String) -> NSWindow {
        let hosting = NSHostingController(rootView: view)
        if fullSize { hosting.safeAreaRegions = [] }
        let window = NSWindow(contentViewController: hosting)
        window.styleMask = fullSize ? [.titled, .closable, .miniaturizable, .resizable, .fullSizeContentView]
                                    : [.titled, .closable]
        if fullSize {
            window.titlebarAppearsTransparent = true
            window.titleVisibility = .hidden
        }
        window.title = title
        window.isReleasedWhenClosed = false
        if let size { window.setContentSize(size) }
        return window
    }

    /// One window's picture, its title bar and toolbar included, as `cacheDisplay` draws them. The
    /// window is never ordered in: AppKit lays out and draws a window that was never shown, and
    /// nothing of this appears on anyone's screen.
    private static func shoot(_ window: NSWindow, appearance: NSAppearance.Name, to url: URL) {
        window.appearance = NSAppearance(named: appearance)
        window.contentView?.layoutSubtreeIfNeeded()
        RunLoop.main.run(until: Date().addingTimeInterval(0.6))
        window.contentView?.layoutSubtreeIfNeeded()
        window.displayIfNeeded()
        // Always at 2×, whatever this Mac's screens are, so every picture is the same Retina size.
        guard let frame = window.contentView?.superview, frame.bounds.width > 0,
              let rep = NSBitmapImageRep(bitmapDataPlanes: nil, pixelsWide: Int(frame.bounds.width * 2),
                                         pixelsHigh: Int(frame.bounds.height * 2), bitsPerSample: 8,
                                         samplesPerPixel: 4, hasAlpha: true, isPlanar: false,
                                         colorSpaceName: .deviceRGB, bytesPerRow: 0, bitsPerPixel: 0) else {
            print("README picture \(url.lastPathComponent): nothing to draw")
            return
        }
        rep.size = frame.bounds.size
        frame.cacheDisplay(in: frame.bounds, to: rep)
        // JPEG: the viewer's made-up desktop is a gradient, which PNG keeps at a megabyte a picture
        // and JPEG at a tenth of that with nothing to see between them, looked at side by side.
        let jpeg = rep.representation(using: .jpeg, properties: [.compressionFactor: 0.9])
        if (try? jpeg?.write(to: url)) == nil {
            print("README picture \(url.lastPathComponent): could not write it")
        }
        window.orderOut(nil)
    }

    // MARK: Previews

    /// -VyuRenderPreviews <dir>: renders and exits. Called before anything else starts.
    static func renderPreviewsIfAsked(model: AppModel) {
        guard let dir = UserDefaults.standard.string(forKey: "VyuRenderPreviews"), !dir.isEmpty else { return }
        let out = URL(fileURLWithPath: (dir as NSString).expandingTildeInPath, isDirectory: true)
        try? FileManager.default.createDirectory(at: out, withIntermediateDirectories: true)
        let appearances: [(String, NSAppearance.Name)] = [("light", .aqua), ("dark", .darkAqua)]

        // The Devices and Remote Access panes are drawn in each of their states below instead of
        // live (the model has no host here, so they would only ever show "off" and nothing paired).
        // General's update section is fixed at "Not checked yet.", whatever an earlier run stored;
        // its states are drawn alone below.
        let neverChecked = updatePaneSamples()[0].pane
        for tab in SettingsTab.allCases where tab != .remoteAccess && tab != .devices {
            for (name, appearance) in appearances {
                render(SettingsPane(tab: tab, model: model, previewUpdates: neverChecked, previewClipboardAccess: .allowed)
                        .background(Color(nsColor: .windowBackgroundColor)),
                       appearance: appearance, to: out.appendingPathComponent("pane-\(tab.rawValue)-\(name).png"))
            }
        }
        for sample in devicesPaneSamples() {
            let pane = DevicesPane(status: sample.status, requirePairing: .constant(sample.requirePairing),
                                   showPairingWindowToScreenSharing: .constant(sample.showPairingWindowToScreenSharing),
                                   requirePairingProblem: nil, actions: DevicesPane.Actions(), now: previewNow,
                                   password: sample.password, macName: "Mac mini")
                .formStyle(.grouped)
                .frame(width: 520)
                .background(Color(nsColor: .windowBackgroundColor))
            for (name, appearance) in appearances {
                render(pane, appearance: appearance, to: out.appendingPathComponent("pane-devices-\(sample.name)-\(name).png"))
            }
        }
        // General while the macOS firewall blocks Vyu's executable (the report's Mac), and the line alone
        // in each verdict that shows one (FirewallRule).
        for (name, appearance) in appearances {
            render(SettingsPane(tab: .general, model: model, previewUpdates: neverChecked, previewClipboardAccess: .allowed,
                                previewFirewall: firewallSamples[0].verdict)
                    .background(Color(nsColor: .windowBackgroundColor)),
                   appearance: appearance, to: out.appendingPathComponent("pane-general-firewall-\(name).png"))
        }
        for (sampleName, verdict) in firewallSamples {
            let section = Form { FirewallSection(verdict: verdict) }
                .formStyle(.grouped)
                .frame(width: 520)
                .background(Color(nsColor: .windowBackgroundColor))
            for (name, appearance) in appearances {
                render(section, appearance: appearance, to: out.appendingPathComponent("pane-firewall-\(sampleName)-\(name).png"))
            }
        }
        // General's clipboard section in each of macOS's answers (ClipboardPolicy.MacAccess), and with
        // the switch off, when it says nothing of them.
        // The last of each is the files' limit (ClipboardFiles, issue #5): its steps, and Off.
        let clipboardSamples: [(String, Bool, ClipboardPolicy.MacAccess, Int)] = [
            ("allowed", true, .allowed, ClipboardFiles.defaultLimit), ("notasked", true, .notAsked, ClipboardFiles.defaultLimit),
            ("asks", true, .asks, ClipboardFiles.defaultLimit), ("denied", true, .denied, ClipboardFiles.defaultLimit),
            ("off-denied", false, .denied, ClipboardFiles.defaultLimit),
            ("files-off", true, .allowed, 0), ("files-max", true, .allowed, ClipboardFiles.maxLimit),
        ]
        for (sampleName, on, access, limit) in clipboardSamples {
            let section = Form { ClipboardSection(shareClipboard: .constant(on), fileLimit: .constant(limit), access: access) }
                .formStyle(.grouped)
                .frame(width: 520)
                .background(Color(nsColor: .windowBackgroundColor))
            for (name, appearance) in appearances {
                render(section, appearance: appearance, to: out.appendingPathComponent("pane-clipboard-\(sampleName)-\(name).png"))
            }
        }
        for sample in updatePaneSamples() {
            let section = Form { UpdatesSection(pane: sample.pane, automatic: .constant(sample.automatic)) }
                .formStyle(.grouped)
                .frame(width: 520)
                .background(Color(nsColor: .windowBackgroundColor))
            for (name, appearance) in appearances {
                render(section, appearance: appearance, to: out.appendingPathComponent("pane-updates-\(sample.name)-\(name).png"))
            }
        }
        for sample in remotePaneSamples() {
            let pane = RemoteAccessPane(status: sample.status, remoteAccess: .constant(sample.status.remoteAccess),
                                        internetAccess: .constant(sample.status.internetAccess), port: 7455,
                                        addressName: sample.status.addressName, actions: RemoteAccessPane.Actions())
                .formStyle(.grouped)
                .frame(width: 520)
                .background(Color(nsColor: .windowBackgroundColor))
            for (name, appearance) in appearances {
                render(pane, appearance: appearance, to: out.appendingPathComponent("pane-remote-\(sample.name)-\(name).png"))
            }
        }
        for sample in pairingSamples() {
            // A view with no window reads a display scale of 1 while the bitmap is 2×: the QR code
            // would be made for 1× and smoothed on the way up. A Retina window gets 2 by itself.
            let view = PairDeviceView(offer: sample.offer, status: sample.status, remoteAccess: sample.remoteAccess,
                                      actions: PairDeviceView.Actions(), now: previewNow)
                .environment(\.displayScale, 2)
                .background(Color(nsColor: .windowBackgroundColor))
            for (name, appearance) in appearances {
                render(view, appearance: appearance, to: out.appendingPathComponent("pairing-\(sample.name)-\(name).png"))
            }
        }
        // The password sheet at each step of its meter (spec §5.7): empty, weak, fair, strong, and a
        // password shaped like a one-time one.
        for (step, text) in [("empty", ""), ("weak", "short"), ("fair", "Tq7vx2Lp9zWm"), ("strong", "Tq7vx2Lp9zWmKr"),
                             ("shape", "A-b-C-d-2-f-G-h")] {
            let sheet = PasswordSheet(changing: false, macName: "Mac mini", initial: text, save: { _ in nil }, done: {})
                .background(Color(nsColor: .windowBackgroundColor))
            for (name, appearance) in appearances {
                render(sheet, appearance: appearance, to: out.appendingPathComponent("password-sheet-\(step)-\(name).png"))
            }
        }
        let notice = CableNoticeView(name: "iPad (iPad14,1)", actions: CableNoticeView.Actions(), still: true)
            .background(Color(nsColor: .windowBackgroundColor))
        for (name, appearance) in appearances {
            render(notice, appearance: appearance, to: out.appendingPathComponent("pairing-cablenotice-\(name).png"))
        }

        // The main window (MainWindowView) in every state the status card used to be drawn in, and the
        // compact status menu for each. The Macs group is MacViewer's live list, which no preview has:
        // `macs` stands in for it with the connect window's own list of made-up rows, so the window is
        // drawn whole, and `main-nomacs-…` is the window without the group (Vyu.app run with
        // --synthetic, where the viewer is not offered).
        let window = NSSize(width: 1_000, height: 660)
        var menuText = ""
        for sample in samples() + linkSamples() {
            let p = StatusText.present(snapshot: sample.snapshot, permissions: sample.permissions,
                                       startupError: sample.startupError, hasCoordinator: true, now: previewNow)
            for (name, appearance) in appearances {
                renderInWindow(mainWindow(p, snapshot: sample.snapshot).frame(width: window.width, height: window.height),
                               size: window, appearance: appearance,
                               to: out.appendingPathComponent("main-\(sample.name)-\(name).png"))
            }
            menuText += "=== \(sample.name) (glyph: \(p.glyph), tooltip: \(p.tooltip))\n"
            menuText += MenuBuilder.dump(MenuBuilder.entries(presentation: p)) + "\n"
        }
        // A newer release found (0.8.0 against the 0.7.1 that runs): the idle window with its quiet
        // sidebar line, and the idle menu with its item. The glyph stays.
        if let idle = samples().first(where: { $0.name == "idle" }) {
            let p = StatusText.present(snapshot: idle.snapshot, permissions: idle.permissions, startupError: nil, hasCoordinator: true,
                                       now: previewNow)
            for (name, appearance) in appearances {
                renderInWindow(mainWindow(p, snapshot: idle.snapshot, update: previewOffer).frame(width: window.width, height: window.height),
                               size: window, appearance: appearance,
                               to: out.appendingPathComponent("main-update-available-\(name).png"))
            }
            let entries = MenuBuilder.entries(presentation: p, update: (offer: previewOffer, running: previewRunning))
            menuText += "=== update-available (glyph: \(p.glyph), tooltip: \(p.tooltip))\n"
            menuText += MenuBuilder.dump(entries) + "\n"
        }
        // The window's own cases: a Mac being viewed, the Discovered tab, an address typed, no Mac
        // listed yet, and a run with no pane at all (Vyu.app with --synthetic).
        let viewed = samples().first { $0.name == "streaming" }?.snapshot ?? HostStatusSnapshot()
        let shown = StatusText.present(snapshot: viewed, permissions: PermissionState(screenRecording: true, accessibility: true),
                                       startupError: nil, hasCoordinator: true, now: previewNow)
        let paneCases: [(String, MainWindowView)] = [
            ("viewing", mainWindow(shown, snapshot: viewed, viewing: "MacBook Pro")),
            ("discovered", mainWindow(shown, snapshot: viewed, pane: connectPane(tab: .discovered))),
            ("typed", mainWindow(shown, snapshot: viewed, pane: connectPane(address: "mac-mini.tail1234.ts.net"))),
            ("nomac", mainWindow(shown, snapshot: viewed, pane: connectPane(empty: true))),
            ("nomacs", mainWindow(shown, snapshot: viewed, macs: false)),
            // The Discovered tab's two switches: looking on the local network off (the Bonjour rows go, the
            // tailnet's cards stay), the tailnet off, both off, a scan under way, and a Mac with no
            // Tailscale (its switch dimmed, the line saying why).
            ("discovered-localoff", mainWindow(shown, snapshot: viewed,
                                               pane: connectPane(tab: .discovered, empty: true,
                                                                 discovery: tailnet(localNetwork: false)))),
            ("discovered-tailnetoff", mainWindow(shown, snapshot: viewed,
                                                 pane: connectPane(tab: .discovered, discovery: tailnet(on: false)))),
            ("discovered-bothoff", mainWindow(shown, snapshot: viewed,
                                              pane: connectPane(tab: .discovered, empty: true,
                                                                discovery: tailnet(localNetwork: false, on: false)))),
            ("discovered-looking", mainWindow(shown, snapshot: viewed,
                                              pane: connectPane(tab: .discovered,
                                                                discovery: tailnet(state: .looking, cards: false)))),
            ("discovered-notailscale", mainWindow(shown, snapshot: viewed,
                                                  pane: connectPane(tab: .discovered,
                                                                    discovery: tailnet(state: .unready(.noTailscale),
                                                                                       cards: false)))),
        ]
        for (caseName, view) in paneCases {
            for (name, appearance) in appearances {
                renderInWindow(view.frame(width: window.width, height: window.height), size: window, appearance: appearance,
                               to: out.appendingPathComponent("main-\(caseName)-\(name).png"))
            }
        }
        // The connect window in layout C (docs/superpowers/specs/2026-11-06-password-access-and-connect-window-design.md
        // §6.2): the same ConnectRows rule the check runs, drawn in each state without a client.
        for sample in connectSamples() {
            for (name, appearance) in appearances {
                renderInWindow(sample.view().frame(width: 460, height: 520).background(Color(nsColor: .windowBackgroundColor)),
                               appearance: appearance, to: out.appendingPathComponent("\(sample.name)-\(name).png"))
            }
        }
        try? menuText.write(to: out.appendingPathComponent("menu.txt"), atomically: true, encoding: .utf8)
        renderGlyphSheet(to: out.appendingPathComponent("glyphs.png"))
        print("Previews written to \(out.path)")
        exit(0)
    }

    /// One main-window preview: the host's presentation, its password access and its guests through the
    /// window's own rules, with a made-up list of Macs standing in for MacViewer's live pane (`macs`:
    /// false draws the window without one, as Vyu.app run with --synthetic has none).
    private static func mainWindow(_ p: StatusPresentation, snapshot: HostStatusSnapshot, viewing: String? = nil,
                                   macs: Bool = true, pane: ConnectPaneView? = nil,
                                   update: UpdatePolicy.Offer? = nil) -> MainWindowView {
        let password = snapshot.remote?.password ?? PasswordStatus()
        return MainWindowView(presentation: p,
                              thisMac: MainWindowContent.thisMac(name: "Alex’s MacBook Pro", advertisedName: p.advertisedName,
                                                                 remoteAccess: p.remoteAccessNote, synthetic: snapshot.synthetic),
                              devices: MainWindowGroup.of(p, guests: password.guests, now: previewNow),
                              password: password,
                              update: update,
                              macs: macs ? AnyView(pane ?? connectPane(viewing: viewing)) : nil)
    }

    /// The main window's right pane with made-up Macs (ConnectRows' own rule), in each of its states.
    private static func connectPane(viewing: String? = nil, tab: ConnectPaneView.Tab = .recent,
                                    empty: Bool = false, address: String = "",
                                    discovery: ConnectPaneView.Discovery = tailnet(),
                                    edit: (inout ConnectListModel) -> Void = { _ in }) -> ConnectPaneView {
        let rows = connectRows()
        var model = ConnectListModel(mine: empty ? [] : rows.mine, network: empty ? [] : rows.network,
                                     status: viewing == nil ? "Not connected" : "Viewing \(viewing!)")
        edit(&model)
        return ConnectPaneView(model: model, actions: ConnectListView.Actions(), viewing: viewing,
                               discovery: discovery, tab: tab, address: address)
    }

    /// The Discovered tab's two switches and what the tailnet found, made up: a preview never runs
    /// Tailscale's own tool and never probes a Mac (TailnetScan.allowed refuses a preview run too).
    /// Every name and address here is invented, as the pairing window's long-name preview learned to be
    /// (CLAUDE.md, "Before going public"): this file is compiled into Vyu.app, so no address of the
    /// Mac it was written on belongs in it.
    private nonisolated static func tailnet(localNetwork: Bool = true, on: Bool = true,
                                            state: TailnetDiscovery.State = .listed(macs: 2, of: 3),
                                            cards: Bool = true) -> ConnectPaneView.Discovery {
        let made = [
            TailnetDiscovery.Card(id: "tailnet:nA", name: "mac-pro-loft", address: "100.72.19.4",
                                  subtitle: "Tailscale · 100.72.19.4"),
            TailnetDiscovery.Card(id: "tailnet:nB", name: "mac-mini-shed", address: "mac-mini-shed.tail1234.ts.net",
                                  subtitle: "Tailscale · mac-mini-shed.tail1234.ts.net"),
        ]
        return ConnectPaneView.Discovery(localNetwork: .constant(localNetwork), tailnet: .constant(on),
                                         found: TailnetDiscovery.Pane(state: state, cards: cards && on ? made : []))
    }

    /// The Macs the main window's pane and the connect window's list are drawn with: saved Macs and
    /// rows made up, through ConnectRows' own rule.
    static func connectRows() -> (mine: [ConnectRows.Row], network: [ConnectRows.Row]) {
        let now = Date(timeIntervalSince1970: 1_800_000_000)
        let saved = [
            ConnectRows.Saved(macID: "M1", name: "Mac mini (Office)", form: "mini", lastConnected: now.addingTimeInterval(-7200)),
            ConnectRows.Saved(macID: "M2", name: "MacBook Pro", form: "laptop", lastConnected: nil),
            ConnectRows.Saved(macID: "M3", name: "iMac (Home)", form: "imac", lastConnected: nil),
        ]
        func found(_ id: String, _ name: String, remote: Bool = false, macID: String? = nil, word: ConnectRows.Word = .method,
                   route: String? = "Wi\u{2011}Fi", password: Bool = true) -> ConnectRows.Found {
            ConnectRows.Found(id: id, name: name, remote: remote, macID: macID, savedByName: nil, word: word, route: route,
                              takesPassword: password)
        }
        return ConnectRows.rows(found: [
            found("network:mini", "Mac mini (Office)", macID: "M1"),
            found("remote:M2", "MacBook Pro", remote: true, macID: "M2", route: nil),
            found("network:studio", "Studio-M2", word: .notPaired),
            found("network:old", "Old iMac", word: .updateVyu, route: "Wired", password: false),
            found("network:open", "Open Mac", word: .openDoor),
        ], saved: saved, own: nil, now: now)
    }

    /// The connect window's previews: a clock, saved Macs and rows made up, ConnectRows' own rule.
    private static func connectSamples() -> [(name: String, view: () -> ConnectListView)] {
        let wifi = "Wi\u{2011}Fi"
        let now = Date(timeIntervalSince1970: 1_800_000_000)
        let saved = [
            ConnectRows.Saved(macID: "M1", name: "Mac mini (Office)", form: "mini", lastConnected: now.addingTimeInterval(-7200)),
            ConnectRows.Saved(macID: "M2", name: "MacBook Pro", form: "laptop", lastConnected: nil),
            ConnectRows.Saved(macID: "M3", name: "iMac (Home)", form: "imac", lastConnected: nil),
        ]
        func found(_ id: String, _ name: String, remote: Bool = false, macID: String? = nil, word: ConnectRows.Word = .method,
                   route: String? = wifi, password: Bool = true) -> ConnectRows.Found {
            ConnectRows.Found(id: id, name: name, remote: remote, macID: macID, savedByName: nil, word: word, route: route, takesPassword: password)
        }
        let list = ConnectRows.rows(found: [
            found("network:mini", "Mac mini (Office)", macID: "M1"),
            found("remote:M2", "MacBook Pro", remote: true, macID: "M2", route: nil),
            found("network:studio", "Studio-M2", word: .notPaired),
            found("network:old", "Old iMac", word: .updateVyu, route: "Wired", password: false),
            found("network:open", "Open Mac", word: .openDoor),
        ], saved: saved, own: nil, now: now)
        let older = ConnectRows.rows(found: [found("network:studio", "Studio-M2", word: .notPaired, password: false)], saved: [], own: nil, now: now)
        // A saved Mac that answered with a new key: its Password tab says why, with no field (the security review of 2026-11-08).
        let newKey = ConnectRows.rows(found: [ConnectRows.Found(id: "network:imac", name: "iMac (Home)", remote: false, macID: "M3", savedByName: nil,
                                                                word: .notPaired, route: wifi, takesPassword: true, codeOnly: .newKey)],
                                      saved: saved, own: nil, now: now)
        func model(_ rows: (mine: [ConnectRows.Row], network: [ConnectRows.Row]), _ edit: (inout ConnectListModel) -> Void = { _ in }) -> ConnectListModel {
            var m = ConnectListModel(mine: rows.mine, network: rows.network, status: "Not connected")
            edit(&m)
            return m
        }
        let actions = ConnectListView.Actions()
        return [
            ("connect-list", { ConnectListView(model: model(list), actions: actions) }),
            ("connect-selected", { ConnectListView(model: model(list), actions: actions, selection: "network:mini") }),
            ("connect-password-error", { ConnectListView(model: model(list) { $0.error = "Wrong password. 4 tries left." }, actions: actions,
                                                         selection: "network:studio", tab: .password, password: "wrong") }),
            ("connect-code-shown", { ConnectListView(model: model(list) { $0.codeShown = true; $0.askLine = "Studio-M2 is showing a code now." },
                                                     actions: actions, selection: "network:studio", tab: .code) }),
            ("connect-older", { ConnectListView(model: model(older), actions: actions, selection: "network:studio", tab: .password) }),
            ("connect-newkey", { ConnectListView(model: model(newKey), actions: actions, selection: "network:imac", tab: .password) }),
            ("connect-empty", { ConnectListView(model: model((mine: [], network: [])), actions: actions) }),
        ]
    }

    /// `render` for a view with a List: its rows are made lazily, only in a view that has a window, and
    /// only once the run loop has turned. The window is never ordered in, so nothing shows on screen.
    private static func renderInWindow<V: View>(_ view: V, size: NSSize = NSSize(width: 460, height: 520),
                                                appearance: NSAppearance.Name, to url: URL) {
        let host = NSHostingView(rootView: view)
        let window = NSWindow(contentRect: NSRect(origin: .zero, size: size), styleMask: [.titled], backing: .buffered, defer: false)
        window.isReleasedWhenClosed = false
        window.appearance = NSAppearance(named: appearance)
        window.contentView = host
        host.layoutSubtreeIfNeeded()
        RunLoop.main.run(until: Date().addingTimeInterval(0.4))
        host.layoutSubtreeIfNeeded()
        guard let rep = host.bitmapImageRepForCachingDisplay(in: host.bounds) else {
            print("Preview \(url.lastPathComponent): nothing to render")
            return
        }
        host.cacheDisplay(in: host.bounds, to: rep)
        try? rep.representation(using: .png, properties: [:])?.write(to: url)
    }

    private static func render<V: View>(_ view: V, appearance: NSAppearance.Name, to url: URL) {
        let host = NSHostingView(rootView: view)
        host.appearance = NSAppearance(named: appearance)
        host.frame = NSRect(origin: .zero, size: host.fittingSize)
        host.layoutSubtreeIfNeeded()
        guard host.bounds.width > 0, host.bounds.height > 0,
              let rep = host.bitmapImageRepForCachingDisplay(in: host.bounds) else {
            print("Preview \(url.lastPathComponent): nothing to render")
            return
        }
        host.cacheDisplay(in: host.bounds, to: rep)
        try? rep.representation(using: .png, properties: [:])?.write(to: url)
    }

    /// Every glyph state on a light and a dark menu bar at real size, then 6× for review, and the
    /// SF Symbol fallback for comparison.
    private static func renderGlyphSheet(to url: URL) {
        let states = StatusGlyph.State.allCases
        let zoom: CGFloat = 6
        let zoomed = CGFloat(states.count) * (StatusGlyph.size.width * zoom + 10) + 10
        let size = NSSize(width: max(60 * CGFloat(states.count + 1) + 20, zoomed), height: 100 + StatusGlyph.size.height * zoom + 20)
        let scale: CGFloat = 2
        guard let rep = NSBitmapImageRep(bitmapDataPlanes: nil, pixelsWide: Int(size.width * scale), pixelsHigh: Int(size.height * scale),
                                         bitsPerSample: 8, samplesPerPixel: 4, hasAlpha: true, isPlanar: false,
                                         colorSpaceName: .deviceRGB, bytesPerRow: 0, bitsPerPixel: 0) else { return }
        rep.size = size
        NSGraphicsContext.saveGraphicsState()
        NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep: rep)
        NSColor.white.setFill()
        NSRect(origin: .zero, size: size).fill()
        func tinted(_ image: NSImage, _ ink: NSColor) -> NSImage {
            NSImage(size: image.size, flipped: false) { r in
                image.draw(in: r)
                ink.set()
                r.fill(using: .sourceAtop)
                return true
            }
        }
        for (row, dark) in [false, true].enumerated() {
            let bar = NSRect(x: 0, y: size.height - 40 - CGFloat(row) * 40, width: size.width, height: 30)
            (dark ? NSColor(white: 0.14, alpha: 1) : NSColor(white: 0.92, alpha: 1)).setFill()
            bar.fill()
            let ink: NSColor = dark ? .white : .black
            let images = states.map { StatusGlyph.image($0) } + [StatusGlyph.symbolFallback].compactMap { $0 }
            for (i, image) in images.enumerated() {
                let s = image.size.height > 0 ? image.size : StatusGlyph.size
                tinted(image, ink).draw(in: NSRect(x: 20 + CGFloat(i) * 60, y: bar.minY + (30 - s.height) / 2, width: s.width, height: s.height))
            }
        }
        for (i, state) in states.enumerated() {
            let g = StatusGlyph.size
            StatusGlyph.image(state).draw(in: NSRect(x: 10 + CGFloat(i) * (g.width * zoom + 10), y: 10,
                                                     width: g.width * zoom, height: g.height * zoom))
        }
        NSGraphicsContext.restoreGraphicsState()
        try? rep.representation(using: .png, properties: [:])?.write(to: url)
    }

    // MARK: Canned states

    /// Stand-ins for connections: a device's id is its connection's ObjectIdentifier.
    private static let tokens = [NSObject(), NSObject()]

    private struct Sample {
        var name: String
        var snapshot: HostStatusSnapshot
        var permissions = PermissionState(screenRecording: true, accessibility: true)
        var startupError: String?
    }

    private static func samples() -> [Sample] {
        var list = localSamples()
        // Vyu.app always has remote access: every menu shows its two items (off here).
        for i in list.indices { list[i].snapshot.remote = RemoteStatus() }
        // One device from away: its card names the remote route, never a link word.
        var remote = list.first { $0.name == "streaming" }?.snapshot ?? HostStatusSnapshot()
        remote.devices = [HostStatusSnapshot.Device(id: ObjectIdentifier(tokens[0]), endpoint: "100.84.3.2:61022",
                                                    name: "iPad (iPad14,1)", fps: 60, frameAgeMs: 41, rttMs: 48,
                                                    remoteRoute: "through Tailscale")]
        remote.remote = RemoteStatus(remoteAccess: true, listener: .listening(7455), addresses: tailscaleAddresses,
                                     lanAddress: "192.168.1.20")
        var taken = list.first { $0.name == "idle" }?.snapshot ?? HostStatusSnapshot()
        taken.remote = RemoteStatus(remoteAccess: true, listener: .portInUse(7455), lanAddress: "192.168.1.20")
        list.append(Sample(name: "remote-device", snapshot: remote))
        list.append(Sample(name: "remote-port-in-use", snapshot: taken))
        // The same device while the away quality runs (docs/remote-bundle-plan.md §5.7): the menu's
        // Quality subtitle says so, and the stream runs at Low · Standard.
        list.append(Sample(name: "remote-away", snapshot: remoteAway()))
        // The same device with the Mac's sound: the widest source row there is with it, ending in
        // "through Tailscale · virtual display · sound".
        var remoteSound = remote
        remoteSound.audio = HostStatusSnapshot.Audio(source: "Safari", devices: 1)
        list.append(Sample(name: "remote-sound", snapshot: remoteSound))
        // Pairing at home (docs/home-pairing-plan.md §6.4): a device's ask while its window shows
        // the code, while the limits kept one from opening, and while this Mac was locked; an older
        // device refused at the home door; the keychain unusable, so no home door at all.
        let idle = list.first { $0.name == "idle" }?.snapshot ?? HostStatusSnapshot()
        func home(_ change: (inout RemoteStatus) -> Void) -> HostStatusSnapshot {
            var snapshot = idle
            var r = RemoteStatus(homeDoor: .pairingRequired)
            change(&r)
            snapshot.remote = r
            return snapshot
        }
        let asked = previewNow.addingTimeInterval(-20)
        list.append(Sample(name: "wants-to-pair", snapshot: home {
            $0.pairingRequest = RemoteStatus.PairingRequest(name: "iPad (iPad14,1)", at: asked, reason: "showing")
            $0.pairing = .open(requestedBy: "iPad (iPad14,1)", expiresAt: previewNow.addingTimeInterval(280), triesLeft: 5,
                               lastWrongFrom: nil, byDevice: true)
        }))
        list.append(Sample(name: "wants-to-pair-limit", snapshot: home {
            $0.pairingRequest = RemoteStatus.PairingRequest(name: "iPhone (iPhone17,1)", at: asked, reason: "limit")
        }))
        list.append(Sample(name: "wants-to-pair-locked", snapshot: home {
            $0.pairingRequest = RemoteStatus.PairingRequest(name: "iPad (iPad14,1)", at: asked, reason: "locked")
        }))
        // Password access (spec §5.5, §5.7): the one-time password on, a guest watching, and password pairing
        // paused after five wrong passwords from 192.0.2.4 (the pause still running at `previewNow`).
        list.append(Sample(name: "onetime", snapshot: home { $0.password = PasswordStatus(oneTimeOn: true, oneTime: "K7M2X9PQ") }))
        list.append(Sample(name: "guest", snapshot: home {
            $0.password = PasswordStatus(oneTimeOn: true, oneTime: "K7M2X9PQ", guests: [
                PasswordStatus.Guest(id: "AbCdEf", name: "Lan’s iPhone (iPhone16,1)", joinedAt: previewNow.addingTimeInterval(-7 * 60), inSession: true)])
        }))
        list.append(Sample(name: "paused", snapshot: home {
            $0.password = PasswordStatus(pausedUntil: previewNow.addingTimeInterval(240), pausedAfter: 5, pausedFrom: "192.0.2.4",
                                         pausedTitle: "Password Pairing Paused for Remote Access")
        }))
        list.append(Sample(name: "older-device", snapshot: home { $0.olderDeviceAt = previewNow.addingTimeInterval(-90) }))
        var closed = HostStatusSnapshot()
        closed.remote = RemoteStatus(identityProblem: keychainProblem,
                                     homeDoor: .unavailable("Vyu couldn’t use its key in the keychain (\(keychainProblem))"))
        list.append(Sample(name: "devices-cant-connect", snapshot: closed))
        // The macOS firewall blocks Vyu's executable (the report's Mac), and blocks every incoming
        // connection: "Devices Can’t Connect", which opens Settings › General.
        var blocked = idle
        blocked.remote = RemoteStatus(homeDoor: .pairingRequired)
        blocked.firewall = firewallSamples[0].verdict
        list.append(Sample(name: "firewall-blocked", snapshot: blocked))
        var blocksAll = blocked
        blocksAll.firewall = firewallSamples.first { $0.name == "all" }?.verdict
        list.append(Sample(name: "firewall-blocks-all", snapshot: blocksAll))
        return list
    }

    /// The macOS firewall's verdicts that Settings › General shows a line for (pane-firewall-<name>),
    /// each FirewallRule's own verdict on the answers VYU_TEST_FIREWALL's word gives (as macOS 27
    /// prints them) for Vyu.app in Applications: the report's Mac first (its executable blocked), its
    /// bundle, both, every incoming connection, and a copy whose path a shell needs quoted.
    static let firewallSamples: [(name: String, verdict: FirewallRule.Verdict)] = {
        let installed = FirewallRule.paths(executable: "/Applications/Vyu.app/Contents/MacOS/Vyu")
        let spaced = FirewallRule.paths(executable: "/Applications/Vyu Beta.app/Contents/MacOS/Vyu")
        func judged(_ word: String, _ paths: FirewallRule.Paths) -> FirewallRule.Verdict {
            FirewallRule.verdict(FirewallRule.testAnswers(.word(word), fileText: nil, paths: paths), paths: paths)
        }
        return [("executable", judged("executable", installed)), ("bundle", judged("bundle", installed)),
                ("both", judged("both", installed)), ("all", judged("all", installed)), ("quoted", judged("executable", spaced))]
    }()

    /// The remote device of `remote-device`, every connected device away: the away quality runs.
    private static func remoteAway() -> HostStatusSnapshot {
        var s = samples_remoteBase()
        s.away = true
        s.stream = HostStatusSnapshot.Stream(kind: .desktop, title: "Whole Desktop", width: 1512, height: 982, fps: 60, mbps: 4,
                                             onVirtualDisplay: false, softwareEncoder: false)
        s.encodedFPS = 58
        return s
    }

    /// `remote-device`'s snapshot: one device through Tailscale, streaming.
    private static func samples_remoteBase() -> HostStatusSnapshot {
        var s = localSamples().first { $0.name == "streaming" }?.snapshot ?? HostStatusSnapshot()
        s.devices = [HostStatusSnapshot.Device(id: ObjectIdentifier(tokens[0]), endpoint: "100.84.3.2:61022",
                                               name: "iPad (iPad14,1)", fps: 60, frameAgeMs: 41, rttMs: 48,
                                               remoteRoute: "through Tailscale")]
        s.remote = RemoteStatus(remoteAccess: true, listener: .listening(7455), addresses: tailscaleAddresses,
                                lanAddress: "192.168.1.20")
        return s
    }

    /// card-link-behind and card-link-stalled: the remote device at Pro on a link that cannot carry
    /// it (3 fps, a 531 ms round trip), and on a path gone dead both ways.
    private static func linkSamples() -> [Sample] {
        var behind = samples_remoteBase()
        behind.devices[0].fps = 3
        behind.devices[0].frameAgeMs = 1_840
        behind.devices[0].rttMs = 531
        behind.devices[0].link = HostStatusSnapshot.LinkStatus(state: .behind, withheld: 52, bitrate: 40_000_000, carriedKbps: 6_400,
                                                               suggestedBitrate: 4_000_000, suggestedCaptureScale: 1)
        behind.stream?.mbps = 40
        var stalled = behind
        stalled.devices[0].fps = 0
        stalled.devices[0].rttMs = -1
        stalled.devices[0].link = HostStatusSnapshot.LinkStatus(state: .stalled, withheld: 60, bitrate: 40_000_000)
        return [Sample(name: "link-behind", snapshot: behind), Sample(name: "link-stalled", snapshot: stalled)]
    }

    private static func localSamples() -> [Sample] {
        // Each word once or more: the iPad on Wi-Fi, on the USB cable ("connected" and the software
        // encoder sample), the iPhone over peer-to-peer Wi-Fi (with the iPad, and alone on a still
        // window); the test pattern's loopback client has none.
        let ipad = HostStatusSnapshot.Device(id: ObjectIdentifier(tokens[0]), endpoint: "192.168.1.23:52344",
                                             name: "iPad (iPad14,1)", fps: 118, frameAgeMs: 9, rttMs: 7, route: .wifi)
        var cabledIPad = ipad
        cabledIPad.endpoint = "fe80::1%anri0.61390"
        cabledIPad.route = .wired
        let iphone = HostStatusSnapshot.Device(id: ObjectIdentifier(tokens[1]), endpoint: "fe80::2%awdl0.63101",
                                               name: "iPhone (iPhone17,1)", fps: 60, frameAgeMs: 11, rttMs: 8, route: .direct)
        let window = HostStatusSnapshot.Stream(kind: .window, title: "Safari — Apple Developer Documentation: ScreenCaptureKit",
                                               width: 3024, height: 1898, fps: 120, mbps: 30,
                                               onVirtualDisplay: true, softwareEncoder: false)
        var idle = HostStatusSnapshot()
        idle.network = .advertising("Alex’s MacBook Pro")
        var registering = HostStatusSnapshot()
        registering.network = .registering
        var connected = idle
        connected.devices = [cabledIPad]
        var streaming = connected
        streaming.devices = [ipad]
        streaming.stream = window
        streaming.encodedFPS = 118
        streaming.virtualDisplayOn = true
        var two = streaming
        two.devices = [ipad, iphone]
        // The Mac's sound going to the one device (Send Audio on), on the virtual display over Wi-Fi,
        // ending in "sound" (`remote-sound` is the same from away).
        var sound = streaming
        sound.audio = HostStatusSnapshot.Audio(source: "Safari", devices: 1)
        // A still window on the Mac's own screen (virtual display off) to one device, at the most the
        // menu offers (Maximum at 120 fps: 80 Mbps) over the widest word: the source row stays on one
        // line, as it does while the picture changes, so the open menu keeps its height. The device
        // gets no frames, so its row reads "0 fps · frame age –".
        var stillIPhone = iphone
        stillIPhone.fps = 0
        stillIPhone.frameAgeMs = -1
        var still = idle
        still.devices = [stillIPhone]
        still.stream = window
        still.stream?.onVirtualDisplay = false
        still.stream?.mbps = 80
        var software = connected
        software.softwareEncoder = true
        software.stream = HostStatusSnapshot.Stream(kind: .desktop, title: "Whole Desktop", width: 1512, height: 982, fps: 60,
                                                    mbps: 15, onVirtualDisplay: false, softwareEncoder: true)
        software.encodedFPS = 0
        var stuck = software
        stuck.hardwareEncoderStuck = true
        var fallback = streaming
        fallback.stream?.onVirtualDisplay = false
        fallback.lastStageFailure = "needs Accessibility"
        var test = HostStatusSnapshot()
        test.synthetic = true
        test.network = .notAdvertised(port: 56192)
        test.devices = [HostStatusSnapshot.Device(id: ObjectIdentifier(tokens[0]), endpoint: "127.0.0.1:49538")]
        test.stream = HostStatusSnapshot.Stream(kind: .testPattern, title: "Test Pattern", width: 3024, height: 1898, fps: 60,
                                                mbps: 15, onVirtualDisplay: false, softwareEncoder: false)
        test.encodedFPS = 60
        var waiting = HostStatusSnapshot()
        waiting.network = .waiting("POSIXErrorCode(rawValue: 50): Network is down")
        var failed = HostStatusSnapshot()
        failed.network = .failed("POSIXErrorCode(rawValue: 48): Address already in use")
        return [
            Sample(name: "idle", snapshot: idle),
            Sample(name: "registering", snapshot: registering),
            Sample(name: "connected", snapshot: connected),
            Sample(name: "streaming", snapshot: streaming),
            Sample(name: "still-window", snapshot: still),
            Sample(name: "two-devices", snapshot: two),
            Sample(name: "sound", snapshot: sound),
            Sample(name: "software-encoder", snapshot: software),
            Sample(name: "software-encoder-stuck", snapshot: stuck),
            Sample(name: "virtual-display-fallback", snapshot: fallback),
            Sample(name: "permissions-missing", snapshot: idle,
                   permissions: PermissionState(screenRecording: false, accessibility: false)),
            Sample(name: "test-pattern", snapshot: test,
                   permissions: PermissionState(screenRecording: false, accessibility: true)),
            Sample(name: "waiting", snapshot: waiting),
            Sample(name: "failed", snapshot: failed),
            Sample(name: "startup-error", snapshot: HostStatusSnapshot(), startupError: "POSIXErrorCode(rawValue: 22): Invalid argument"),
        ]
    }
}

// MARK: Update check previews

extension DebugHooks {
    /// Vyu 0.8.0, found by a check, against the 0.7.1 that runs.
    static let previewOffer = UpdatePolicy.Offer(version: VyuVersion("0.8.0")!, tag: "v0.8.0",
                                                 url: URL(string: "https://github.com/cuongnq93/vyu/releases/tag/v0.8.0")!)
    static let previewRunning = VyuVersion("0.7.1")!

    struct UpdatePaneSample {
        var name: String
        var pane: UpdatePolicy.Pane
        var automatic = true
    }

    /// pane-updates-{never,last,checking,uptodate,available,norelease,limited,offline,noversion,
    /// testpattern}: the section in each state, at the previews' clock (`previewNow`).
    static func updatePaneSamples() -> [UpdatePaneSample] {
        func pane(checking: Bool = false, result: UpdatePolicy.Outcome? = nil, offer: UpdatePolicy.Offer? = nil,
                  lastCheck: Date? = nil, hasVersion: Bool = true, testPatternOnly: Bool = false) -> UpdatePolicy.Pane {
            UpdatePolicy.pane(checking: checking, result: result, resultID: result == nil ? 0 : 1, offer: offer, lastCheck: lastCheck,
                              hasVersion: hasVersion, testPatternOnly: testPatternOnly,
                              time: UpdateChecker.time, date: UpdateChecker.date)
        }
        let lastCheck = previewNow.addingTimeInterval(-3 * 3600)
        return [
            UpdatePaneSample(name: "never", pane: pane()),
            UpdatePaneSample(name: "last", pane: pane(lastCheck: lastCheck)),
            UpdatePaneSample(name: "checking", pane: pane(checking: true, lastCheck: lastCheck)),
            UpdatePaneSample(name: "uptodate", pane: pane(result: .upToDate(tag: "v0.7.1"), lastCheck: previewNow)),
            UpdatePaneSample(name: "available", pane: pane(offer: previewOffer, lastCheck: lastCheck)),
            UpdatePaneSample(name: "norelease", pane: pane(result: .noRelease, lastCheck: previewNow)),
            UpdatePaneSample(name: "limited", pane: pane(result: .limited(status: 403, reset: previewNow.addingTimeInterval(42 * 60)), lastCheck: previewNow)),
            UpdatePaneSample(name: "offline", pane: pane(result: .noConnection(code: -1009, description: "The Internet connection appears to be offline."),
                                                         lastCheck: lastCheck), automatic: false),
            UpdatePaneSample(name: "noversion", pane: pane(hasVersion: false)),
            UpdatePaneSample(name: "testpattern", pane: pane(testPatternOnly: true)),
        ]
    }
}

// MARK: Remote access previews

extension DebugHooks {
    /// The previews' clock: 2026-09-24 16:00 UTC, so "last connected 2 minutes ago" and the
    /// countdown come out the same every run.
    static let previewNow = Date(timeIntervalSince1970: 1_790_265_600)

    static let tailscaleAddresses = [
        MacAddress(host: "mac-mini.tail1234.ts.net", kind: MacAddress.vpn, via: "Tailscale"),
        MacAddress(host: "100.101.102.103", kind: MacAddress.vpn, via: "Tailscale"),
        MacAddress(host: "fd7a:115c:a1e0::1234", kind: MacAddress.vpn, via: "Tailscale"),
        MacAddress(host: "192.168.1.20", kind: MacAddress.lan, via: "Wi\u{2011}Fi"),
    ]

    /// The keychain's refusal the unusable samples show.
    static let keychainProblem = "the key couldn’t be read: The user name or passphrase you entered is not correct."

    struct DevicesPaneSample {
        var name: String
        var status: RemoteStatus
        var requirePairing = true
        var showPairingWindowToScreenSharing = false
        var password = PasswordStatus()
    }

    /// pane-devices-{required,off,empty,screensharing,unavailable}: three devices, one paired over
    /// the USB cable and seen over Wi-Fi at home, one by QR code and seen through Tailscale
    /// yesterday, one by code and never connected; Require pairing off (its warning); nothing paired
    /// yet; nothing paired yet with the pairing window shown to screen sharing (a Mac used through
    /// Screen Sharing, issue #108); the keychain unusable (no home door).
    static func devicesPaneSamples() -> [DevicesPaneSample] {
        let now = previewNow
        let ipad = PairedDeviceSummary(id: "ipad", keyPrefix: "5KD2Q7", name: "iPad (iPad14,1)", model: "iPad14,1",
                                       pairedAt: now.addingTimeInterval(-2 * 86_400), method: PairResult.cable,
                                       lastSeen: now.addingTimeInterval(-120), lastRoute: "over Wi\u{2011}Fi")
        let iphone = PairedDeviceSummary(id: "iphone", keyPrefix: "9XQ3M1", name: "iPhone (iPhone17,1)", model: "iPhone17,1",
                                         pairedAt: now.addingTimeInterval(-3 * 86_400), method: PairRequest.qr,
                                         lastSeen: now.addingTimeInterval(-86_400), lastRoute: "through Tailscale")
        let pro = PairedDeviceSummary(id: "ipadpro", keyPrefix: "H4MZ8T", name: "iPad (iPad17,4)", model: "iPad17,4",
                                      pairedAt: now.addingTimeInterval(-3_600), method: PairRequest.code)
        return [
            DevicesPaneSample(name: "required", status: RemoteStatus(paired: [ipad, iphone, pro], homeDoor: .pairingRequired)),
            DevicesPaneSample(name: "off", status: RemoteStatus(paired: [ipad, iphone], homeDoor: .open), requirePairing: false),
            DevicesPaneSample(name: "empty", status: RemoteStatus(homeDoor: .pairingRequired)),
            DevicesPaneSample(name: "screensharing", status: RemoteStatus(homeDoor: .pairingRequired),
                              showPairingWindowToScreenSharing: true),
            // Connect with a Password (spec §5.7): the unattended password not set, set, and stale after a
            // new key; the one-time password on; Require pairing off beside it.
            DevicesPaneSample(name: "password-notset", status: RemoteStatus(homeDoor: .pairingRequired)),
            DevicesPaneSample(name: "password-set", status: RemoteStatus(homeDoor: .pairingRequired),
                              password: PasswordStatus(unattended: .set(now.addingTimeInterval(-2 * 86_400)))),
            DevicesPaneSample(name: "password-newkey", status: RemoteStatus(homeDoor: .pairingRequired),
                              password: PasswordStatus(unattended: .newKey)),
            DevicesPaneSample(name: "onetime-on", status: RemoteStatus(homeDoor: .pairingRequired),
                              password: PasswordStatus(unattended: .set(now.addingTimeInterval(-2 * 86_400)), oneTimeOn: true,
                                                       oneTime: "K7M2X9PQ")),
            DevicesPaneSample(name: "pairing-off", status: RemoteStatus(homeDoor: .open), requirePairing: false,
                              password: PasswordStatus(unattended: .set(now.addingTimeInterval(-2 * 86_400)))),
            DevicesPaneSample(name: "unavailable",
                              status: RemoteStatus(identityProblem: keychainProblem,
                                                   homeDoor: .unavailable("Vyu couldn’t use its key in the keychain (\(keychainProblem))"))),
        ]
    }

    struct RemotePaneSample {
        var name: String
        var status: RemoteStatus
    }

    /// pane-remote-{off,tailscale,notconnected,novpn,internet,cgnat,doublenat,inuse,keychain}.
    static func remotePaneSamples() -> [RemotePaneSample] {
        let now = previewNow
        let ipad = PairedDeviceSummary(id: "ipad", keyPrefix: "5KD2Q7", name: "iPad (iPad14,1)", model: "iPad14,1",
                                       pairedAt: now.addingTimeInterval(-3 * 86_400), method: PairRequest.qr,
                                       lastSeen: now.addingTimeInterval(-120), lastRoute: "through Tailscale")
        let iphone = PairedDeviceSummary(id: "iphone", keyPrefix: "9XQ3M1", name: "iPhone (iPhone17,1)", model: "iPhone17,1",
                                         pairedAt: now.addingTimeInterval(-86_400), method: PairRequest.code)
        let wifi = [MacAddress(host: "192.168.1.20", kind: MacAddress.lan, via: "Wi\u{2011}Fi")]
        let internetAddresses = tailscaleAddresses + [
            MacAddress(host: "home.example.net", port: 17455, kind: MacAddress.internet, via: "Address name"),
            MacAddress(host: "203.0.113.9", kind: MacAddress.internet, via: "Router"),
            MacAddress(host: "2001:db8::20", kind: MacAddress.internet, via: "IPv6"),
        ]
        func on(_ addresses: [MacAddress], listener: RemoteStatus.Listener = .listening(7455), vpnDown: [String] = [],
                paired: [PairedDeviceSummary] = [ipad, iphone]) -> RemoteStatus {
            RemoteStatus(remoteAccess: true, listener: listener, addresses: addresses, vpnDown: vpnDown,
                         lanAddress: "192.168.1.20", paired: paired)
        }
        func internet(_ router: RemoteStatus.Router, _ addresses: [MacAddress]) -> RemoteStatus {
            var s = on(addresses)
            s.internetAccess = true
            s.router = router
            s.addressName = "home.example.net:17455"
            return s
        }
        return [
            RemotePaneSample(name: "off", status: RemoteStatus(lanAddress: "192.168.1.20", paired: [ipad])),
            RemotePaneSample(name: "tailscale", status: on(tailscaleAddresses)),
            RemotePaneSample(name: "notconnected", status: on(wifi, vpnDown: ["Tailscale"], paired: [ipad])),
            RemotePaneSample(name: "novpn", status: on(wifi, paired: [])),
            RemotePaneSample(name: "internet", status: internet(.address("203.0.113.9"), internetAddresses)),
            RemotePaneSample(name: "cgnat", status: internet(.carrierNAT("100.72.14.3"), tailscaleAddresses)),
            RemotePaneSample(name: "doublenat", status: internet(.doubleNAT, tailscaleAddresses)),
            RemotePaneSample(name: "inuse", status: on(tailscaleAddresses, listener: .portInUse(7455))),
            RemotePaneSample(name: "keychain",
                             status: RemoteStatus(identityProblem: "the key couldn’t be read: The user name or passphrase you entered is not correct.")),
        ]
    }

    struct PairingSample {
        var name: String
        var offer: RemoteAccess.PairingOffer
        var status: RemoteStatus
        var remoteAccess = true
    }

    /// pairing-{waiting,requested,wrong,paired,stopped,expired,remoteoff,novpn,othervpn,longname,asked,
    /// askednearby} (pairing-cablenotice is drawn on its own). A stand-in Mac key (the plan's
    /// SHA-256("mac") vector) and the plan's example code: nothing here pairs anything. The address to
    /// type is Tailscale's name with its IPv4 under it; `novpn` has no VPN, so this network's address;
    /// `othervpn` has a VPN that is not Tailscale, so this network's address with that VPN's IPv4
    /// under it; `longname` has a long MagicDNS name, 40 characters, on a port other than 7455. Not the
    /// longest there can be: LocalHostName allows 63 characters, and from about 46 with a port (52
    /// without) a name wraps after a hyphen, never cut. `asked` and `askednearby` are windows a device
    /// opened by asking at the home door.
    static func pairingSamples() -> [PairingSample] {
        let fingerprint = Data((0..<32).map { UInt8(truncatingIfNeeded: $0 &* 37 &+ 11) })
        func makeLink(port: Int, _ addresses: [String]) -> PairLink {
            let parsed = addresses.compactMap { text -> ParsedAddress? in
                if case .success(let a) = AddressParser.parse(text) { return a }
                return nil
            }
            return PairLink(fingerprint: fingerprint, secret: Data(repeating: 0x16, count: 16), name: "Mac mini", port: port, addresses: parsed)
        }
        let standard = makeLink(port: 7455, ["192.168.1.20", "mac-mini.tail1234.ts.net", "100.101.102.103"])
        let expires = previewNow.addingTimeInterval(298)
        func offer(_ requestedBy: String? = nil, link: PairLink? = nil) -> RemoteAccess.PairingOffer {
            let link = link ?? standard
            return RemoteAccess.PairingOffer(url: link.url, code: "482913557208", expiresAt: expires, requestedBy: requestedBy,
                                             port: link.port, again: false)
        }
        func status(_ pairing: RemoteStatus.Pairing, addresses: [MacAddress]? = nil, port: Int = 7455) -> RemoteStatus {
            RemoteStatus(remoteAccess: true, listener: .listening(port), addresses: addresses ?? tailscaleAddresses,
                         lanAddress: "192.168.1.20", pairing: pairing)
        }
        let open = RemoteStatus.Pairing.open(requestedBy: nil, expiresAt: expires, triesLeft: 5, lastWrongFrom: nil, byDevice: false)
        let wifi = [MacAddress(host: "192.168.1.20", kind: MacAddress.lan, via: "Wi\u{2011}Fi")]
        let otherVPN = [MacAddress(host: "10.8.0.6", kind: MacAddress.vpn, via: "WireGuard")] + wifi
        let longName = "studio-macbook-pro-16-in.tail1234.ts.net"
        let long = [MacAddress(host: longName, kind: MacAddress.vpn, via: "Tailscale")] + tailscaleAddresses.dropFirst()
        let longLink = makeLink(port: 17455, [longName, "100.101.102.103", "fd7a:115c:a1e0::1234", "192.168.1.20"])
        // A window a device opened by asking at the home door: its link names no address.
        func askedOffer(_ who: String, from: String) -> RemoteAccess.PairingOffer {
            let link = makeLink(port: 7455, [])
            return RemoteAccess.PairingOffer(url: link.url, code: "482913557208", expiresAt: expires, requestedBy: who,
                                             port: link.port, again: false, byDevice: true, askedFrom: from)
        }
        func askedStatus(_ who: String) -> RemoteStatus {
            RemoteStatus(lanAddress: "192.168.1.20",
                         pairing: .open(requestedBy: who, expiresAt: expires, triesLeft: 5, lastWrongFrom: nil, byDevice: true),
                         homeDoor: .pairingRequired)
        }
        return [
            PairingSample(name: "waiting", offer: offer(), status: status(open)),
            PairingSample(name: "requested", offer: offer("iPad (iPad14,1)"),
                          status: status(.open(requestedBy: "iPad (iPad14,1)", expiresAt: expires, triesLeft: 5, lastWrongFrom: nil, byDevice: false))),
            PairingSample(name: "wrong", offer: offer(),
                          status: status(.open(requestedBy: nil, expiresAt: expires, triesLeft: 4, lastWrongFrom: "203.0.113.9", byDevice: false))),
            PairingSample(name: "paired", offer: offer(), status: status(.paired("iPad (iPad14,1)"))),
            PairingSample(name: "stopped", offer: offer(), status: status(.stopped)),
            PairingSample(name: "expired", offer: offer(), status: status(.expired)),
            PairingSample(name: "remoteoff", offer: offer(), status: status(open), remoteAccess: false),
            PairingSample(name: "novpn", offer: offer(link: makeLink(port: 7455, ["192.168.1.20"])), status: status(open, addresses: wifi)),
            PairingSample(name: "othervpn", offer: offer(link: makeLink(port: 7455, ["10.8.0.6", "192.168.1.20"])),
                          status: status(open, addresses: otherVPN)),
            PairingSample(name: "longname", offer: offer(link: longLink), status: status(open, addresses: long, port: 17455)),
            // Windows a device opened by asking at the home door: its link has no address, the
            // window no Address row and no Remote Access line (Remote Access off here, as it is at
            // most homes); over this network, and nearby (peer-to-peer Wi-Fi).
            PairingSample(name: "asked", offer: askedOffer("iPad (iPad14,1)", from: "on this network"),
                          status: askedStatus("iPad (iPad14,1)"), remoteAccess: false),
            PairingSample(name: "askednearby", offer: askedOffer("iPhone (iPhone17,1)", from: "nearby"),
                          status: askedStatus("iPhone (iPhone17,1)"), remoteAccess: false),
        ]

    }
}
