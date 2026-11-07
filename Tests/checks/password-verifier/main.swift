// password-verifier (docs/superpowers/specs/2026-11-06-password-access-and-connect-window-design.md §5.1):
// the unattended password's stored record (PasswordVerifierValue: signed, for one Mac, anything else reads as
// no password) The signature is a real P-256 one (CryptoKit).
// Compiled with StreamProtocol's sources, and PasswordVerifierValue as one module (../module.py).
import Foundation
import CryptoKit
var fails = 0, passes = 0
func check(_ name: String, _ ok: Bool) { if ok { passes += 1; print("ok   \(name)") } else { fails += 1; print("FAIL \(name)") }; fflush(stdout) }
typealias V = PasswordVerifierValue
let mine = P256.Signing.PrivateKey(), other = P256.Signing.PrivateKey()
func signer(_ k: P256.Signing.PrivateKey) -> (Data) -> Data? { { try? k.signature(for: $0).derRepresentation } }
func verifier(_ k: P256.Signing.PrivateKey) -> (Data, Data) -> Bool {
    { m, s in (try? P256.Signing.ECDSASignature(derRepresentation: s)).map { k.publicKey.isValidSignature($0, for: m) } ?? false }
}
let key = Data((0..<32).map { UInt8($0 * 7 % 256) })
let macID = "ABCDEFGHJKMNPQRS"
let record = V.encode(key: key, setAt: 1_793_900_000, macID: macID, sign: signer(mine))!
check("the record's shape", String(data: record, encoding: .utf8)!.hasPrefix("v1.") && String(data: record, encoding: .utf8)!.split(separator: ".").count == 5)
check("read back by its Mac", V.decode(record, macID: macID, verify: verifier(mine)) == .set(key: key, setAt: 1_793_900_000))
check("signed by another key: no password", V.decode(record, macID: macID, verify: verifier(other)) == .none)
check("for another Mac ID: a new key", V.decode(record, macID: "ZZZZZZZZZZZZZZZZ", verify: verifier(mine)) == .newKey)
let planted = V.encode(key: key, setAt: 1, macID: macID, sign: signer(other))!
check("planted by another process, signed by its own key: no password", V.decode(planted, macID: macID, verify: verifier(mine)) == .none)
var text = String(data: record, encoding: .utf8)!
var parts = text.split(separator: ".").map(String.init)
parts[2] = "1793900001"
check("a changed date breaks the signature", V.decode(Data(parts.joined(separator: ".").utf8), macID: macID, verify: verifier(mine)) == .none)
parts = text.split(separator: ".").map(String.init)
parts[1] = Base64URL.encode(Data(repeating: 9, count: 32))
check("a changed key breaks it", V.decode(Data(parts.joined(separator: ".").utf8), macID: macID, verify: verifier(mine)) == .none)
for damaged in ["", "v1", "v2.\(parts[1]).1.\(macID).AA", "v1.AA.1.\(macID).AA", "v1.\(Base64URL.encode(key)).x.\(macID).AA",
                "v1.\(Base64URL.encode(key)).1.\(macID).", "v1.\(Base64URL.encode(key)).1.\(macID).AA.extra"] {
    check("damaged \"\(damaged.prefix(12))…\": no password", V.decode(Data(damaged.utf8), macID: macID, verify: { _, _ in true }) == .none)
}
check("nothing stored: no password", V.decode(nil, macID: macID, verify: verifier(mine)) == .none)
check("a key not 32 bytes is never written", V.encode(key: Data(count: 31), setAt: 1, macID: macID, sign: signer(mine)) == nil)
check("a key that cannot sign writes nothing", V.encode(key: key, setAt: 1, macID: macID, sign: { _ in nil }) == nil
      && V.encode(key: key, setAt: 1, macID: macID, sign: { _ in Data() }) == nil)
text = ""

print("\(passes) passed, \(fails) failed")
exit(fails == 0 ? 0 : 1)
