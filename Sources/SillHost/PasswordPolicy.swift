import Foundation
import Security
import StreamProtocol

/// The unattended password's rules (docs/superpowers/specs/2026-11-06-password-access-and-connect-window-design.md
/// §5.2, decision D3). A device that knows the password pairs with this Mac with nobody here, and whoever
/// stands in the middle of a first pairing at an address not yet pinned can take its proof and guess offline
/// (§11), so the password must be long and hard to guess: 12 characters or more, three of the four kinds,
/// not a common password or one built on the Mac's name, never the one-time password's shape. Pure but for
/// `suggest()`'s random source, so it is checked on its own (Tests/checks/password-policy).
package enum PasswordPolicy {
    static let minimumLength = 12
    /// Of lowercase, uppercase, number and symbol (anything else, a space included).
    static let kindsNeeded = 3
    /// The longest run of one character a password may have.
    static let longestRun = 4
    /// A word of the Mac's name counts from this many letters ("Pro", "Air" and "Mac" never do).
    static let nameWordLength = 4
    /// The meter's Strong, from the password's length times log2 of its kinds' sizes (26, 26, 10, 33).
    /// The rules alone give at least 71 bits (12 characters of three kinds), so Fair is a password that
    /// passes, Strong one with room to spare.
    static let strongBits = 80.0

    package enum Rule: Equatable, Sendable { case length, kinds, common, shape }
    package enum Strength: Equatable, Sendable { case weak, fair, strong }

    package struct Report: Equatable, Sendable {
        /// The rules it breaks, in the order `Rule` lists them.
        package var broken: [Rule]
        package var strength: Strength
        package var passes: Bool { broken.isEmpty }
        package func holds(_ rule: Rule) -> Bool { !broken.contains(rule) }
    }

    package static func check(_ password: String, macName: String) -> Report {
        var broken: [Rule] = []
        if password.count < minimumLength { broken.append(.length) }
        if kinds(password).count < kindsNeeded { broken.append(.kinds) }
        if isCommon(password, macName: macName) { broken.append(.common) }
        if case .oneTime = PasswordPairing.classify(password) { broken.append(.shape) }
        guard broken.isEmpty else { return Report(broken: broken, strength: .weak) }
        return Report(broken: [], strength: bits(password) >= strongBits ? .strong : .fair)
    }

    enum Kind: Hashable, Sendable { case lower, upper, number, symbol }

    /// The kinds of character `password` has.
    static func kinds(_ password: String) -> Set<Kind> {
        var found: Set<Kind> = []
        for c in password {
            if c.isLowercase { found.insert(.lower) } else if c.isUppercase { found.insert(.upper) }
            else if c.isNumber { found.insert(.number) } else { found.insert(.symbol) }
        }
        return found
    }

    /// Its length times log2 of the sum of its kinds' sizes.
    static func bits(_ password: String) -> Double {
        let size = kinds(password).reduce(0) { sum, k in
            switch k { case .lower, .upper: return sum + 26; case .number: return sum + 10; case .symbol: return sum + 33 }
        }
        return size == 0 ? 0 : Double(password.count) * log2(Double(size))
    }

    /// A common password: lowercased, or lowercased without the non-letters at either end
    /// ("Password123!" is "password"), it is on `CommonPasswords.list`; it contains "password", "sill" or
    /// a word of the Mac's name of `nameWordLength` letters or more; or one character runs more than
    /// `longestRun` times.
    static func isCommon(_ password: String, macName: String) -> Bool {
        let lower = password.lowercased()
        let core = lower.trimmingCharacters(in: CharacterSet.letters.inverted)
        if CommonPasswords.list.contains(lower) || CommonPasswords.list.contains(core) { return true }
        if lower.contains("password") || lower.contains("sill") { return true }
        let words = macName.lowercased().split { !$0.isLetter }.filter { $0.count >= nameWordLength }
        if words.contains(where: { lower.contains($0) }) { return true }
        var run = 0
        var last: Character?
        for c in password {
            run = c == last ? run + 1 : 1
            last = c
            if run > longestRun { return true }
        }
        return false
    }

    /// Settings' Suggest Strong Password: four groups of four letters and digits joined by "-"
    /// ("kV7q-3Lm9-xP2a-Wt8e"), drawn again until it passes with all three of lowercase, uppercase and
    /// a number. Nil only if the system's random source fails.
    package static func suggest(macName: String = "", random: (inout [UInt8]) -> Bool = systemRandom) -> String? {
        let alphabet = Array("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789")
        for _ in 0..<100 {
            var chars: [Character] = []
            while chars.count < 16 {
                var bytes = [UInt8](repeating: 0, count: 32)
                guard random(&bytes) else { return nil }
                for b in bytes where b < 248 && chars.count < 16 { chars.append(alphabet[Int(b) % alphabet.count]) }
            }
            let text = stride(from: 0, to: 16, by: 4).map { String(chars[$0..<$0 + 4]) }.joined(separator: "-")
            if kinds(text).isSuperset(of: [.lower, .upper, .number]), check(text, macName: macName).passes { return text }
        }
        return nil
    }

    package static func systemRandom(_ bytes: inout [UInt8]) -> Bool {
        SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes) == errSecSuccess
    }
}
