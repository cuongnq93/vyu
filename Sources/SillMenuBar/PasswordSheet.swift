import AppKit
import SwiftUI
import SillHostCore

/// Set (or Change) the Unattended Password (spec §5.7, the approved mockup): the password and its
/// confirmation, the meter, the rules ticking as they hold, Suggest Strong Password, and Save only once
/// every rule holds. The password never leaves this sheet but through `save`, which derives K and keeps
/// only that.
struct PasswordSheet: View {
    let changing: Bool
    let macName: String
    let save: (String) async -> PasswordAccess.SaveProblem?
    let done: () -> Void

    @State private var password = ""
    @State private var confirm = ""
    /// A suggestion shows in the clear, so it can be written down.
    @State private var suggested: String?
    @State private var problem: String?
    @State private var saving = false

    /// `initial`: both fields filled (the previews draw each step of the meter with it).
    init(changing: Bool, macName: String, initial: String = "", save: @escaping (String) async -> PasswordAccess.SaveProblem?,
         done: @escaping () -> Void) {
        self.changing = changing
        self.macName = macName
        self.save = save
        self.done = done
        _password = State(initialValue: initial)
        _confirm = State(initialValue: initial)
    }

    private var report: PasswordPolicy.Report { PasswordPolicy.check(password, macName: macName) }
    private var matches: Bool { !password.isEmpty && password == confirm }
    private var canSave: Bool { report.passes && matches && !saving }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(changing ? "Change the Unattended Password" : "Set an Unattended Password").font(.headline)
            Text("A device that types it pairs with this Mac without anyone here.")
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
            SecureField("Password", text: $password)
                .onChange(of: password) { _, new in if new != suggested { suggested = nil } }
            SecureField("Confirm Password", text: $confirm)
            if let suggested {
                HStack {
                    Text(suggested).font(.system(.body, design: .monospaced)).textSelection(.enabled)
                    Button {
                        NSPasteboard.general.clearContents()
                        NSPasteboard.general.setString(suggested, forType: .string)
                    } label: { Image(systemName: "doc.on.doc") }
                        .buttonStyle(.borderless)
                        .help("Copy")
                }
            }
            meter
            VStack(alignment: .leading, spacing: 3) {
                rule("12 or more characters", report.holds(.length) && !password.isEmpty)
                rule("Three of: lowercase, uppercase, number, symbol", report.holds(.kinds) && !password.isEmpty)
                rule("Not a common password, not the Mac’s name", report.holds(.common) && !password.isEmpty)
                rule("The two fields match", matches)
                if !password.isEmpty && !report.holds(.shape) {
                    rule("Too much like a one-time password", false)
                }
            }
            if let problem {
                Text(problem).foregroundStyle(.red).fixedSize(horizontal: false, vertical: true)
            }
            HStack {
                Button("Suggest Strong Password") {
                    if let s = PasswordPolicy.suggest(macName: macName) {
                        suggested = s; password = s; confirm = s
                    }
                }
                Spacer()
                Button("Cancel", role: .cancel) { done() }
                    .keyboardShortcut(.cancelAction)
                Button("Save") {
                    saving = true
                    let text = password
                    Task {
                        let p = await save(text)
                        saving = false
                        if let p { problem = Self.line(p) } else { done() }
                    }
                }
                .keyboardShortcut(.defaultAction)
                .disabled(!canSave)
            }
        }
        .padding(20)
        .frame(width: 420)
    }

    /// The line under the fields when Save kept nothing: the keychain's failure in spec §7.2's words, any
    /// other in its own ("It doesn’t follow the rules.", "Sill isn’t ready yet.").
    static func line(_ p: PasswordAccess.SaveProblem) -> String {
        switch p {
        case .store(let reason): return "The keychain didn’t keep the password: \(reason)"
        case .other(let words): return words
        }
    }

    private var meter: some View {
        let level: Int, word: String, color: Color
        switch password.isEmpty ? .weak : report.strength {
        case .weak: (level, word, color) = (password.isEmpty ? 0 : 1, "Weak", .red)
        case .fair: (level, word, color) = (2, "Fair", .orange)
        case .strong: (level, word, color) = (3, "Strong", .green)
        }
        return VStack(alignment: .leading, spacing: 3) {
            HStack(spacing: 4) {
                ForEach(0..<3) { i in
                    Capsule().fill(i < level ? color : Color.secondary.opacity(0.25)).frame(height: 4)
                }
            }
            if !password.isEmpty { Text(word).font(.caption.weight(.semibold)).foregroundStyle(color) }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(password.isEmpty ? "Password strength" : "Password strength: \(word)")
    }

    private func rule(_ text: String, _ holds: Bool) -> some View {
        Label(text, systemImage: holds ? "checkmark.circle.fill" : "circle")
            .foregroundStyle(holds ? Color.green : Color.secondary)
            .font(.callout)
            .accessibilityLabel("\(text): \(holds ? "met" : "not met")")
    }
}
