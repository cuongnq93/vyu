import AppKit
import SwiftUI
import StreamProtocol

/// The toolbar's Settings popover (docs/superpowers/specs/2026-11-04-mac-viewer-in-sill-app-design.md §7): the
/// other Mac's streaming settings, changed from here as the iPad's Settings panel changes them
/// (iOSClient/HostSettingsPanel.swift), then this Mac's own. The rows the two share keep the panel's words,
/// copied here (that file imports UIKit, so it is not shared); "this iPad" is "this Mac" (ClientPlatform.deviceWord).
/// - The header: the Mac, what streams, how this Mac reaches it (its route word, or from afar the route and the
///   round trip), the away line (AwayCopy), a locked Mac's line.
/// - Callouts: the hardware encoder busy, a pick the Mac did not answer, the link that cannot carry the quality
///   with the Mac's recommendation as a button (AwayCopy), the slow link of an older Mac.
/// - Quality, Resolution, Frame Rate; Prioritize Encoding Speed; Virtual Display; Send Audio with Mute; Direct
///   Wireless Connection; each with its footnote, and a spinner on a pick 300 ms unanswered.
/// - "Update Sill on ‹Mac› to change these from here." for a Mac without settings, "Loading settings…" before.
/// - This Mac: Share Clipboard (while the Mac shares its clipboard), Capture System Shortcuts, and Hide
///   Toolbar and Title Bar (the window's style, ViewerChrome).
/// Every Mac control shows `client.settings.displayed` and sends through `client.changeSettings`, one field per
/// control, from its action only. The iPad panel's Away from home group (Pair This iPad…) and Take the Tour
/// have no place on the Mac: it pairs from the connect window, and has no tour.
struct ViewerSettingsView: View {
    @ObservedObject var client: StreamClient
    /// Capture System Shortcuts changed (SystemShortcutCapture.isOn holds the new value).
    let onCaptureChange: () -> Void
    /// Hide Toolbar and Title Bar changed (ViewerChrome.isFullWindow holds the new value).
    let onChromeChange: () -> Void

    @State private var olderMac = false
    @AppStorage(StreamClient.clipboardKey) private var clipboardOn = true
    @AppStorage(StreamClient.clipboardFileLimitKey) private var fileLimit = ClipboardFiles.defaultLimit
    @AppStorage(SystemShortcutCapture.defaultsKey) private var captureOn = false
    /// Read as the popover opens, which it does anew each time: a launch argument's "0" counts, as
    /// ViewerChrome.isFullWindow reads it and @AppStorage would not.
    @State private var fullWindowOn = ViewerChrome.isFullWindow

    private var mac: String { client.macName.isEmpty ? "the Mac" : client.macName }
    private var device: String { ClientPlatform.deviceWord }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                header
                middle
                thisMac
            }
            .padding(14)
        }
        .frame(width: 380)
        .frame(minHeight: 200, maxHeight: 620)
        .onChange(of: client.settingsRefusals) { _, _ in ClientPlatform.warn(announcing: "\(mac) kept its setting") }
        .onChange(of: client.settingsProblem) { _, problem in if let problem { ClientPlatform.announce(problem) } }
        .task(id: client.connectedAt) {
            olderMac = false
            let elapsed = client.connectedAt.map { Date().timeIntervalSince($0) } ?? 0
            if elapsed < 2 { try? await Task.sleep(for: .seconds(2 - elapsed)) }
            if !Task.isCancelled { olderMac = true }
        }
    }

    // MARK: Header

    private var header: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(client.macName.isEmpty ? "Mac" : client.macName)
                .font(.headline)
                .lineLimit(1)
                .truncationMode(.middle)
                .accessibilityAddTraits(.isHeader)
            if let state = client.settings.host {
                VStack(alignment: .leading, spacing: 1) {
                    Text(ViewerSettingsCopy.readout(state.stream, route: client.route))
                        .fixedSize(horizontal: false, vertical: true)
                    if state.stream?.onVirtualDisplay == true { Text("On the virtual display") }
                    if let r = client.remoteRoute {
                        Text("Connected \(r.phrase.replacingOccurrences(of: " ", with: "\u{00A0}"))\u{00A0}· \(ViewerSettingsCopy.rttText(client.linkStats))")
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    if let line = AwayCopy.headerLine(state.away) {
                        Text(line.text).fixedSize(horizontal: false, vertical: true)
                    }
                }
                .font(.footnote.monospacedDigit())
                .foregroundStyle(.secondary)
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(ViewerSettingsCopy.spokenReadout(state.stream, route: client.route, remote: client.remoteRoute,
                                                                     rttMs: client.linkStats?.rtt?.median)
                                    + (AwayCopy.headerLine(state.away)?.spoken ?? ""))
            }
            if let why = client.lockWhy {
                Text(LockedMac.line(mac: client.macName, why: why))
                    .font(.footnote)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 2)
            }
        }
        .padding(.bottom, 12)
    }

    // MARK: The Mac's settings

    @ViewBuilder private var middle: some View {
        if let state = client.settings.host, let shown = client.settings.displayed {
            if state.softwareEncoder {
                Callout(text: "\(mac)’s hardware encoder is busy or not responding, so for now streams run at up to 60 fps at Standard.")
            }
            if let problem = client.settingsProblem {
                Callout(text: problem)
            }
            if let callout = AwayCopy.callout(link: state.link, away: state.away, mac: mac) {
                Callout(text: callout.text, button: callout.button.map { b in
                    Callout.Action(title: b.title, spoken: b.spoken) { client.changeSettings(b.change) }
                })
            } else if AwayCopy.showsRttCallout(away: state.away, remote: client.remoteRoute != nil, slowLink: client.slowLink) {
                Callout(text: "The picture is arriving slowly from \(mac). Choose Low quality or Standard resolution.")
            }
            Group {
                Row(title: "Quality", since: client.settings.pendingSince(.bitrate)) {
                    Picker("Quality", selection: binding(shown.bitrate) { HostSettingsChange(bitrate: $0) }) {
                        ForEach(QualityPreset.allCases) { Text($0.title).tag($0.rawValue) }
                        if QualityPreset(rawValue: shown.bitrate) == nil {
                            Text(QualityPreset.title(forBitrate: shown.bitrate)).tag(shown.bitrate)
                        }
                    }
                    .pickerStyle(.menu)
                    .labelsHidden()
                    .fixedSize()
                }
                Row(title: "Resolution", since: client.settings.pendingSince(.captureScale)) {
                    Picker("Resolution", selection: binding(shown.captureScale) { HostSettingsChange(captureScale: $0) }) {
                        Text("Retina").tag(2.0)
                        Text("Standard").tag(1.0)
                    }
                    .pickerStyle(.segmented)
                    .labelsHidden()
                    .fixedSize()
                }
                Row(title: "Frame Rate", since: client.settings.pendingSince(.maxFPS)) {
                    Picker("Frame Rate", selection: binding(shown.maxFPS) { HostSettingsChange(maxFPS: $0) }) {
                        Text("60 fps").tag(60)
                        Text("120 fps").tag(120)
                    }
                    .pickerStyle(.segmented)
                    .labelsHidden()
                    .fixedSize()
                }
            }
            Note(text: ViewerSettingsCopy.streamFooter(away: client.awayCapsFrameRate, device: device))
            if let note = AwayCopy.footnote(state.away, mac: mac, remoteAccessOn: client.macInfo?.remoteAccess == true) {
                Note(text: note)
            }
            Switch(title: "Prioritize Encoding Speed", since: client.settings.pendingSince(.prioritizeSpeed),
                   isOn: binding(shown.prioritizeSpeed) { HostSettingsChange(prioritizeSpeed: $0) })
            Note(text: "Lower latency when \(mac) is busy, at a softer picture.")
            Switch(title: "Virtual Display", since: client.settings.pendingSince(.virtualDisplay),
                   isOn: binding(shown.virtualDisplay) { HostSettingsChange(virtualDisplay: $0) })
                .disabled(!state.virtualDisplayAvailable && !shown.virtualDisplay)
            if let note = state.virtualDisplayNote {
                Note(text: note, warning: true)
            } else {
                Note(text: "The window you pick moves onto an invisible display on \(mac) while it streams, so it keeps updating when covered.")
            }
            Note(text: "Applies to every device streaming from \(mac). The stream restarts for a moment.")
            let send = shown.sendAudio
            Switch(title: "Send Audio", beta: true, since: client.settings.pendingSince(.sendAudio),
                   isOn: binding(send ?? false) { HostSettingsChange(sendAudio: $0) })
                .disabled(send == nil)
                .accessibilityLabel("Send Audio, beta")
                .accessibilityInputLabels(["Send Audio"])
                .accessibilityHint(send == nil ? "Update Sill on \(mac) to use this." : "")
            if client.macHasSound {
                Switch(title: "Mute", since: nil, isOn: Binding(get: { client.soundMuted }, set: { client.setSoundMuted($0) }))
                    .accessibilityLabel("Mute sound from \(mac)")
                    .accessibilityInputLabels(["Mute", "Mute sound from \(mac)"])
            }
            if send == true, let note = state.audioNote {
                Note(text: note, warning: true)
            }
            Note(text: ViewerSettingsCopy.sendAudioFooter(send, muted: client.soundMuted, mac: mac, device: device))
            if let direct = shown.directWireless {
                let locked = ViewerSettingsCopy.directWirelessLock(remote: client.remoteRoute != nil, takes: state.takesDirectWireless, mac: mac)
                Switch(title: "Direct Wireless Connection", since: client.settings.pendingSince(.directWireless),
                       isOn: binding(direct) { HostSettingsChange(directWireless: $0) })
                    .disabled(locked != nil)
                Note(text: locked ?? ViewerSettingsCopy.directFooter(on: direct, connectedDirectly: client.connectedDirectly, mac: mac, device: device))
            }
            if !state.persistent {
                Note(text: "SillHost keeps these until it quits.")
            }
        } else if olderMac {
            Label("Update Sill on \(mac) to change these from here.", systemImage: "arrow.down.circle")
                .fixedSize(horizontal: false, vertical: true)
                .padding(.vertical, 8)
        } else {
            HStack(spacing: 8) {
                ProgressView().controlSize(.small)
                Text("Loading settings…")
            }
            .font(.footnote)
            .foregroundStyle(.secondary)
            .padding(.vertical, 8)
        }
    }

    /// Shows the value displayed; moving the control sends that one field. Nothing else ever sends.
    private func binding<V>(_ value: V, _ change: @escaping (V) -> HostSettingsChange) -> Binding<V> {
        Binding(get: { value }, set: { client.changeSettings(change($0)) })
    }

    // MARK: This Mac

    @ViewBuilder private var thisMac: some View {
        Text("This \(device)")
            .font(.footnote.weight(.medium))
            .foregroundStyle(.secondary)
            .padding(.top, 10)
            .padding(.bottom, 4)
            .accessibilityAddTraits(.isHeader)
        if ClipboardPolicy.hostTakes(client.clipboardHost) {
            Switch(title: ClipboardPolicy.Copy.switchTitle, since: nil, isOn: $clipboardOn)
                .onChange(of: clipboardOn) { _, _ in client.clipboardSwitchChanged() }
            if clipboardOn, let warning = ClipboardPolicy.Copy.macAccessWarning(MacBoard.shared.access()) {
                Note(text: warning, warning: true)
                Button(ClipboardPolicy.Copy.macAccessButton) { ClientHost.facts.allowPasteboard() }
                    .padding(.bottom, 8)
            }
            Note(text: ViewerSettingsCopy.clipboardFooter(on: clipboardOn, mac: mac))
            // Files on the clipboard (ClipboardFiles, issue #5): only with a Mac that takes them, and
            // only while this Mac shares its clipboard at all.
            if clipboardOn, ClipboardPolicy.hostTakesFiles(client.clipboardHost) {
                Row(title: ClipboardFiles.Copy.settingTitle, since: nil) {
                    Picker(ClipboardFiles.Copy.settingTitle, selection: $fileLimit) {
                        ForEach(ClipboardFiles.limitSteps, id: \.self) { Text(ClipboardFiles.limitWord($0)).tag($0) }
                        if !ClipboardFiles.limitSteps.contains(fileLimit) {
                            Text(ClipboardFiles.limitWord(fileLimit)).tag(fileLimit)
                        }
                    }
                    .pickerStyle(.menu)
                    .labelsHidden()
                    .fixedSize()
                    .onChange(of: fileLimit) { _, _ in client.clipboardFileLimitChanged() }
                }
                if let transfer = client.clipboardTransfer {
                    HStack(spacing: 8) {
                        ProgressView(value: transfer.fraction)
                            .controlSize(.small)
                            .accessibilityLabel(ViewerSettingsCopy.transferLabel(transfer, mac: mac))
                        Button("Cancel") { client.stopClipboardFiles(tell: true) }
                            .controlSize(.small)
                    }
                    .padding(.bottom, 4)
                    Note(text: ViewerSettingsCopy.transferLabel(transfer, mac: mac))
                } else {
                    Note(text: ClipboardFiles.Copy.settingFootnote(fileLimit, peerWord: mac))
                }
            }
        }
        Switch(title: "Capture System Shortcuts", since: nil, isOn: $captureOn)
            .onChange(of: captureOn) { _, _ in onCaptureChange() }
        Note(text: ViewerSettingsCopy.captureFooter(mac: mac))
        Switch(title: ViewerChrome.switchTitle, since: nil, isOn: $fullWindowOn)
            .onChange(of: fullWindowOn) { _, on in
                ViewerChrome.isFullWindow = on
                onChromeChange()
            }
        Note(text: ViewerChrome.footnote(on: fullWindowOn))
    }
}

/// The popover's words that are functions of their inputs: the iPad panel's (HostSettingsPanel), copied with
/// "this Mac" for "this iPad", and this Mac's own rows'.
enum ViewerSettingsCopy {
    /// "1512×948 · 60 fps · 15 Mbps · Wi‑Fi": what runs, then how this Mac reaches the other (no-break spaces
    /// before each "·", so a wrap never starts a line with one).
    static func readout(_ stream: RunningStream?, route: DiscoveryPolicy.Method?) -> String {
        let values = stream.map { ["\($0.width)×\($0.height)", "\($0.fps)\u{00A0}fps", "\($0.mbps)\u{00A0}Mbps"] } ?? ["Not streaming"]
        return (values + [route?.word].compactMap { $0 }).joined(separator: "\u{00A0}· ")
    }

    /// "48 ms", the last second's median round trip; "–" for a second without a pong.
    static func rttText(_ stats: StreamClient.LinkStats?) -> String {
        stats?.rtt.map { "\($0.median)\u{00A0}ms" } ?? "–"
    }

    /// The readout as VoiceOver says it.
    static func spokenReadout(_ stream: RunningStream?, route: DiscoveryPolicy.Method?, remote: RemoteRoute?, rttMs: Int?) -> String {
        var link = ""
        switch route {
        case .wired?: link = ", connected by cable"
        case .wifi?: link = ", connected over Wi-Fi"
        case .direct?: link = ", connected directly"
        case nil: break
        }
        if let remote {
            link = ", connected \(remote.phrase)" + (rttMs.map { ", \($0) millisecond round trip" } ?? "")
        }
        guard let s = stream else { return "Not streaming" + link }
        return "Streaming \(s.width) by \(s.height), \(s.fps) frames per second, \(s.mbps) megabits per second"
            + (s.onVirtualDisplay ? ", on the virtual display" : "") + link
    }

    /// Under the stream rows: what Quality counts and what its top presets need, and what this Mac asks for.
    static func streamFooter(away: Bool, device: String) -> String {
        var text = "Quality is per 60 fps; a 120 fps stream gets twice as much. " + QualityPreset.fastLinkNote
        let wanted = StreamClient.wantedFPS(remote: away)
        guard wanted < 120 else { return text }
        if away, StreamClient.wantedFPS() > wanted {
            text += " Away from home, this \(device) asks for \(wanted) fps, which halves the data your Mac sends."
        } else if ProcessInfo.processInfo.isLowPowerModeEnabled, StreamClient.screenMaximumFPS() >= 120 {
            text += " Low Power Mode holds this \(device) to \(wanted) fps."
        } else {
            text += " This \(device) shows up to \(wanted) fps."
        }
        return text
    }

    /// Under Send Audio and Mute (each starts with "Beta.").
    static func sendAudioFooter(_ send: Bool?, muted: Bool, mac: String, device: String) -> String {
        let mute = " Mute silences it on this \(device) alone; \(mac) keeps sending and playing it."
            + (muted ? " This \(device) is muted." : "")
        switch send {
        case true?: return "Beta. Every connected device hears what streams, and \(mac) keeps playing it too." + mute
        case false?: return "Beta. Turn this on to hear what streams on every connected device; \(mac) keeps playing it too." + mute
        case nil: return "Beta. Update Sill on \(mac) to hear its sound on this \(device)."
        }
    }

    /// Why the Direct Wireless Connection switch is disabled, or nil while this Mac may change it.
    static func directWirelessLock(remote: Bool, takes: Bool, mac: String) -> String? {
        if remote { return "Change this on \(mac), or from a device near it." }
        if !takes { return "Change this on \(mac), or from a device paired with it." }
        return nil
    }

    /// Under the Direct Wireless Connection row.
    static func directFooter(on: Bool, connectedDirectly: Bool, mac: String, device: String) -> String {
        var text = "Lets devices reach \(mac) without a shared Wi\u{2011}Fi network, the way AirDrop does. While it’s on, streaming over Wi\u{2011}Fi can stutter."
        if on, connectedDirectly { text += " This \(device) is connected directly: turning this off disconnects it." }
        return text
    }

    /// Under the files' progress: how far a copy has got, each way.
    static func transferLabel(_ p: ClipboardFiles.Progress, mac: String) -> String {
        let what = "\(ClipboardFiles.Copy.fileCount(p.files)), \(ClipboardFiles.limitWord(p.done)) of \(ClipboardFiles.limitWord(p.total))"
        return p.way == .sending ? "Sending \(what) to \(mac)…" : "Receiving \(what) from \(mac)…"
    }

    /// Under Share Clipboard: what goes which way, and when (StreamClient+MacClipboard).
    static func clipboardFooter(on: Bool, mac: String) -> String {
        on ? "Text you copy on \(mac) is ready to paste on this Mac. Text you copy here goes to \(mac) when its window becomes the one you type in."
           : "Nothing you copy goes between this Mac and \(mac) while this is off."
    }

    /// Under Capture System Shortcuts (SystemShortcutCapture).
    static func captureFooter(mac: String) -> String {
        "⌘Tab, ⌘Space, Mission Control and the other keys macOS keeps for itself go to \(mac) while its window is the one you type in. ⌃⌥⌘ gives them back to this Mac until the window is clicked again. Needs Accessibility for Sill."
    }
}

// MARK: - Rows

/// A title with its control beside it, and the pending spinner after the title.
private struct Row<Control: View>: View {
    let title: String
    let since: Double?
    let control: Control
    init(title: String, since: Double?, @ViewBuilder control: () -> Control) {
        self.title = title; self.since = since; self.control = control()
    }
    var body: some View {
        HStack(spacing: 8) {
            HStack(spacing: 6) {
                Text(title)
                PendingSpinner(since: since)
            }
            .accessibilityHidden(true)
            Spacer(minLength: 8)
            control
        }
        .frame(minHeight: 30)
    }
}

/// A switch with its title, a "Beta" tag after it when `beta`, and the pending spinner.
private struct Switch: View {
    let title: String
    var beta = false
    let since: Double?
    @Binding var isOn: Bool
    var body: some View {
        Toggle(isOn: $isOn) {
            HStack(spacing: 6) {
                Text(title)
                if beta {
                    Text("Beta")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(.secondary)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .overlay(Capsule().strokeBorder(Color.secondary.opacity(0.6), lineWidth: 1))
                        .accessibilityHidden(true)
                }
                PendingSpinner(since: since)
            }
        }
        .toggleStyle(.switch)
        .frame(minHeight: 30)
    }
}

/// A small spinner shown once a pick has waited 300 ms for its answer: a quick Mac never makes it flicker.
private struct PendingSpinner: View {
    let since: Double?
    @State private var shown = false
    var body: some View {
        ZStack {
            if shown { ProgressView().controlSize(.mini) }
        }
        .frame(width: shown ? nil : 0)
        .accessibilityHidden(true)
        .task(id: since) {
            shown = false
            guard let since else { return }
            let wait = 0.3 - (ProcessInfo.processInfo.systemUptime - since)
            if wait > 0 { try? await Task.sleep(for: .seconds(wait)) }
            if !Task.isCancelled { shown = true }
        }
    }
}

/// A row's footnote: small and secondary; orange with a warning sign for a problem.
private struct Note: View {
    let text: String
    var warning = false
    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 6) {
            if warning { Image(systemName: "exclamationmark.triangle.fill").accessibilityHidden(true) }
            Text(text)
        }
        .font(.footnote)
        .foregroundStyle(warning ? Color.orange : Color.secondary)
        .fixedSize(horizontal: false, vertical: true)
        .padding(.top, 2)
        .padding(.bottom, 10)
    }
}

/// Something to know before touching anything, with a button that picks what the Mac recommends.
private struct Callout: View {
    struct Action {
        let title: String
        let spoken: String
        let perform: () -> Void
    }
    let text: String
    var button: Action? = nil
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.orange).accessibilityHidden(true)
                Text(text).fixedSize(horizontal: false, vertical: true)
            }
            .accessibilityElement(children: .combine)
            if let button {
                Button(button.title, action: button.perform)
                    .accessibilityLabel(button.spoken)
            }
        }
        .font(.footnote)
        .padding(10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 8).fill(Color.orange.opacity(0.14)))
        .padding(.bottom, 10)
    }
}
