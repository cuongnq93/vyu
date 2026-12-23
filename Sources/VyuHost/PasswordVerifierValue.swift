import Foundation
import StreamProtocol

/// The unattended password's stored record (spec §5.1): K, never the password, beside the trust list in the
/// identity store, signed by the Mac's key as Require pairing's "off" is. A login keychain item another
/// process planted before Vyu ran has no signature this Mac's key made, so it reads as no password and
/// nobody pairs with a password the planter chose. Pure: signing and checking are passed in, so it is
/// checked on its own (Tests/checks/password-verifier).
///
/// The record: "v1." + base64url(K) + "." + setAt + "." + Mac ID + "." + base64url(signature), where
/// setAt is whole seconds since 1970 and the signature is over `message`.
enum PasswordVerifierValue {
    enum Read: Equatable, Sendable {
        /// No record, or one that cannot stand: no unattended password.
        case none
        /// The password's K and when it was set.
        case set(key: Data, setAt: Int)
        /// Signed for another Mac ID: this Mac has a new key since (its K, salted with the old key's
        /// fingerprint, fits no device's proof now). Settings says to set it again.
        case newKey
    }

    static func message(key: Data, setAt: Int, macID: String) -> Data {
        // A protocol constant kept from Sill byte for byte: renaming it would make every saved
        // unattended password unreadable (NOTICE).
        Data("sill-password-verifier-v1\n\(macID)\n\(Base64URL.encode(key))\n\(setAt)".utf8)
    }

    /// The record for `key` (32 bytes); nil when the key is not 32 bytes or `sign` gives nothing (then
    /// nothing is saved).
    static func encode(key: Data, setAt: Int, macID: String, sign: (Data) -> Data?) -> Data? {
        guard key.count == 32, let signature = sign(message(key: key, setAt: setAt, macID: macID)), !signature.isEmpty else { return nil }
        return Data("v1.\(Base64URL.encode(key)).\(setAt).\(macID).\(Base64URL.encode(signature))".utf8)
    }

    /// What a stored record says for the Mac `macID`.
    static func decode(_ data: Data?, macID: String, verify: (_ message: Data, _ signature: Data) -> Bool) -> Read {
        guard let data, let text = String(data: data, encoding: .utf8) else { return .none }
        let parts = text.split(separator: ".", omittingEmptySubsequences: false).map(String.init)
        guard parts.count == 5, parts[0] == "v1", let key = Base64URL.decode(parts[1]), key.count == 32,
              let setAt = Int(parts[2]), let signature = Base64URL.decode(parts[4]), !signature.isEmpty else { return .none }
        guard parts[3] == macID else { return .newKey }
        return verify(message(key: key, setAt: setAt, macID: macID), signature) ? .set(key: key, setAt: setAt) : .none
    }
}
