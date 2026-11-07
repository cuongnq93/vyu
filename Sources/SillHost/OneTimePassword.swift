import Foundation
import Security
import StreamProtocol

/// The one-time password (spec §5.3): 8 characters of `PasswordPairing.oneTimeAlphabet`, shown in the Sill
/// menu and Settings › Devices, good for one guest session. PasswordAccess makes a new one when a guest
/// uses it, after five wrong tries, when Sill opens, on New and when the switch comes back on. Pure but for
/// the random source, which a check replaces.
enum OneTimePassword {
    /// A fresh one, folded (no separator: `PasswordPairing.display` adds it). Every character equally
    /// likely: a byte of 248 or more (8 × 31) is drawn again. Nil only if the random source fails.
    static func generate(random: (inout [UInt8]) -> Bool = PasswordPolicy.systemRandom) -> String? {
        let alphabet = Array(PasswordPairing.oneTimeAlphabet)
        let limit = (256 / alphabet.count) * alphabet.count
        var chars: [Character] = []
        while chars.count < PasswordPairing.oneTimeLength {
            var bytes = [UInt8](repeating: 0, count: 16)
            guard random(&bytes) else { return nil }
            for b in bytes where Int(b) < limit && chars.count < PasswordPairing.oneTimeLength {
                chars.append(alphabet[Int(b) % alphabet.count])
            }
        }
        return String(chars)
    }
}
