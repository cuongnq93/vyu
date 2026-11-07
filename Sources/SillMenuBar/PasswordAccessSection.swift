import AppKit
import SwiftUI
import SillHostCore
import StreamProtocol

/// Settings › Devices' "Connect with a Password" (docs/superpowers/specs/2026-11-06-password-access-and-connect-window-design.md
/// §5.7, the approved mockup host-password.html): the unattended password (Set Password…, or Change… and
/// Remove), the one-time password's switch, and while it is on the password itself with Copy and New. Values
/// in, actions out, as DevicesPane, so the previews draw every state. Errors show inline, never in alerts.
struct PasswordAccessSection: View {
    struct Actions {
        /// Save: nil when kept, else why not (the sheet words it: PasswordSheet.line).
        var setPassword: (String) async -> PasswordAccess.SaveProblem? = { _ in nil }
        /// Remove: nil when done, else why not.
        var removePassword: () -> String? = { nil }
        var setOneTime: (Bool) -> Void = { _ in }
        var renewOneTime: () -> Void = {}
    }

    let status: PasswordStatus
    /// The Mac's name, for the rule against it (PasswordPolicy).
    let macName: String
    /// Require pairing off: devices at home connect without a password anyway.
    let requirePairing: Bool
    let actions: Actions

    @State private var sheet = false
    @State private var removeProblem: String?

    var body: some View {
        Section {
            LabeledContent {
                switch status.unattended {
                case .notSet, .newKey:
                    Button("Set Password…") { sheet = true }
                case .set:
                    HStack {
                        Button("Change…") { sheet = true }
                        Button("Remove") { removeProblem = actions.removePassword() }
                    }
                }
            } label: {
                Text("Unattended password")
                Text(Self.unattendedDetail(status.unattended))
            }
            if let removeProblem { Warning("The password is still set: \(removeProblem)") }
            Toggle("Allow a one-time password", isOn: Binding(get: { status.oneTimeOn }, set: { actions.setOneTime($0) }))
            if status.oneTimeOn, let oneTime = status.oneTime {
                LabeledContent("One-time password") {
                    HStack(spacing: 6) {
                        Text(PasswordPairing.display(oneTime))
                            .font(.system(.body, design: .monospaced).weight(.semibold))
                            .textSelection(.enabled)
                        Button {
                            NSPasteboard.general.clearContents()
                            NSPasteboard.general.setString(oneTime, forType: .string)
                        } label: { Image(systemName: "doc.on.doc") }
                            .buttonStyle(.borderless)
                            .help("Copy")
                            .accessibilityLabel("Copy the one-time password")
                        Button { actions.renewOneTime() } label: { Image(systemName: "arrow.clockwise") }
                            .buttonStyle(.borderless)
                            .help("New Password")
                            .accessibilityLabel("New one-time password")
                    }
                }
            }
        } header: {
            Text("Connect with a Password")
        } footer: {
            VStack(alignment: .leading, spacing: 4) {
                Footnote("A device that types the unattended password is paired with this Mac and connects from then on, with nobody here. The one-time password lets one guest in for one session; it changes when used, after five wrong tries and when Sill opens.")
                if !requirePairing {
                    Footnote("Require pairing is off, so devices at home connect without a password.")
                }
            }
        }
        .sheet(isPresented: $sheet) {
            PasswordSheet(changing: Self.isSet(status.unattended), macName: macName, save: actions.setPassword) { sheet = false }
        }
    }

    static func isSet(_ u: PasswordStatus.Unattended) -> Bool {
        if case .set = u { return true }
        return false
    }

    /// "Not set", "Set Nov 6, 2026", "Set it again: this Mac has a new key."
    static func unattendedDetail(_ u: PasswordStatus.Unattended) -> String {
        switch u {
        case .notSet: return "Not set"
        case .set(let at): return "Set \(at.formatted(.dateTime.month(.abbreviated).day().year()))"
        case .newKey: return "Set it again: this Mac has a new key."
        }
    }
}
