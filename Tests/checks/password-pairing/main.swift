// password-pairing (docs/superpowers/specs/2026-11-06-password-access-and-connect-window-design.md §4): kind 19's
// second generation. What a typed password is (PasswordPairing.classify, fold), its keys and proofs against
// vectors computed in Python (hashlib.pbkdf2_hmac, hmac), the first generation's proofs unchanged, and the
// wire: PairRequest's `v` from its method, PairResult's `access` and reasons, Goodbye's guestEnded,
// MacInfo's `form`, the TXT key `w`. Compiled with StreamProtocol's sources as one module (../module.py).
import Foundation
import CryptoKit
var fails = 0, passes = 0
func check(_ name: String, _ ok: Bool) { if ok { passes += 1; print("ok   \(name)") } else { fails += 1; print("FAIL \(name)") }; fflush(stdout) }
func hex(_ d: Data) -> String { d.map { String(format: "%02x", $0) }.joined() }
func hex(_ k: SymmetricKey?) -> String { k.map { $0.withUnsafeBytes { hex(Data($0)) } } ?? "nil" }
typealias P = PasswordPairing

// MARK: Fold and classify

check("fold: dashes and spaces go, ASCII letters go up", P.fold("k7m2-x9pq") == "K7M2X9PQ" && P.fold(" K7M2 X9PQ ") == "K7M2X9PQ")
for dash in ["\u{2010}", "\u{2011}", "\u{2012}", "\u{2013}", "\u{2014}", "\u{2212}", "\u{00A0}", "\t"] {
    check("fold: U+\(String(dash.unicodeScalars.first!.value, radix: 16, uppercase: true)) is dropped", P.fold("K7M2\(dash)X9PQ") == "K7M2X9PQ")
}
check("fold: other characters stay", P.fold("ab_cd.é") == "AB_CD.é")
check("classify: the one-time shape", P.classify("k7m2-x9pq") == .oneTime("K7M2X9PQ"))
check("classify: the one-time shape, spaced", P.classify("K7M2 X9PQ") == .oneTime("K7M2X9PQ"))
check("classify: 7 characters are a password", P.classify("K7M2X9P") == .password("K7M2X9P"))
check("classify: 9 characters are a password", P.classify("K7M2X9PQR") == .password("K7M2X9PQR"))
for c in ["0", "1", "I", "L", "O"] {
    check("classify: \(c) is not in the one-time alphabet", P.classify("K7M2X9P\(c)") == .password("K7M2X9P\(c)"))
}
check("classify: lower-case l is not either", P.classify("k7m2x9pl") == .password("k7m2x9pl"))
check("classify: empty and spaces are empty", P.classify("") == .empty && P.classify("   ") == .empty && P.classify("\u{00A0}") == .empty)
check("classify: a password keeps its case and spaces", P.classify("Correct Horse 9 Battery") == .password("Correct Horse 9 Battery"))
let decomposed = "Cafe\u{0301}-Lungo-42x", composed = "Caf\u{00E9}-Lungo-42x"
check("classify: a password in NFC", P.classify(decomposed) == .password(composed))
check("methods", P.Typed.empty.method == nil && P.Typed.password("x").method == "password" && P.Typed.oneTime("x").method == "oneTime")
check("alphabet: 31 characters, none alike", P.oneTimeAlphabet.count == 31 && Set(P.oneTimeAlphabet).count == 31
      && !P.oneTimeAlphabet.contains { "01ILO".contains($0) })
check("display", P.display("K7M2X9PQ") == "K7M2\u{2011}X9PQ" && P.display("K7M") == "K7M")

// MARK: Keys and proofs (vectors from Python: fp_mac = bytes(0..<32), fp_device = bytes(32..<64))

let fpMac = Data((0..<32).map { UInt8($0) }), fpDev = Data((32..<64).map { UInt8($0) })
let kp = P.key(.password("Correct-Horse-9-Battery"), macFingerprint: fpMac)
check("password K", hex(kp) == "a898efe082805a0abe7e928f4fbe54ef08696e6635cf8ebab73add2a1e868cf6")
let gen2 = PairingProof.generation(forMethod: PairRequest.password)
if let kp {
    let d = PairingProof.deviceProof(key: kp, deviceFingerprint: fpDev, macFingerprint: fpMac, generation: gen2)
    let m = PairingProof.macProof(key: kp, macFingerprint: fpMac, deviceFingerprint: fpDev, generation: gen2)
    check("password proof_D", hex(d) == "7689756ef0621ce94c85dfeebb445276dba5d0788edba4bb300978f754e6c01c")
    check("password proof_M", hex(m) == "8ac9d5c28c56a5eac7a276bab1ef6fa1a0db47bed08d7c89afa421f2ca3047cc")
    check("proof_D base64url", Base64URL.encode(d) == "dol1bvBiHOlMhd_uu0RSdtul0HiO26S7MAl491TmwBw")
    check("the Mac checks proof_D", PairingProof.isValidDeviceProof(d, key: kp, deviceFingerprint: fpDev, macFingerprint: fpMac, generation: gen2))
    check("the device checks proof_M", PairingProof.isValidMacProof(m, key: kp, macFingerprint: fpMac, deviceFingerprint: fpDev, generation: gen2))
    check("a second-generation proof is no first-generation one",
          !PairingProof.isValidDeviceProof(d, key: kp, deviceFingerprint: fpDev, macFingerprint: fpMac))
    check("the fingerprints are bound", !PairingProof.isValidDeviceProof(d, key: kp, deviceFingerprint: fpMac, macFingerprint: fpDev, generation: gen2))
}
let ko = P.key(.oneTime("K7M2X9PQ"), macFingerprint: fpMac)
check("one-time K", hex(ko) == "e43178ac24d2eb3975fc2a7683687281741406ffb5cc145f00fc9612dd5b419e")
if let ko {
    let d = PairingProof.deviceProof(key: ko, deviceFingerprint: fpDev, macFingerprint: fpMac, generation: PairingProof.generation(forMethod: PairRequest.oneTime))
    let m = PairingProof.macProof(key: ko, macFingerprint: fpMac, deviceFingerprint: fpDev, generation: PairingProof.generation(forMethod: PairRequest.oneTime))
    check("one-time proof_D", hex(d) == "150151f0eede1a9fdb2b8d36412012ea30e209ad55ede46b38a954a0956d4a9d")
    check("one-time proof_M", hex(m) == "62c0c2b53d3d0432e07cd19fd6c9bf5c27da297c37a747ff33a9674789f2dc0b")
}
check("the same text, password or one-time, makes two keys",
      hex(P.key(.password("K7M2X9PQ"), macFingerprint: fpMac)) != hex(ko))
check("NFC: decomposed and composed make one key",
      hex(P.key(P.classify(decomposed), macFingerprint: fpMac)) == "e8c1ca1fb5bb42bd5c4560daa46cb27c478028a17f5e26dd6f7021b6130e8e78"
      && hex(P.key(P.classify(composed), macFingerprint: fpMac)) == hex(P.key(P.classify(decomposed), macFingerprint: fpMac)))
check("another Mac, another key", hex(P.key(.password("Correct-Horse-9-Battery"), macFingerprint: fpDev)) != hex(kp))
check("empty has no key", P.key(.empty, macFingerprint: fpMac) == nil)
check("generations", PairingProof.generation(forMethod: "password") == "sill-pair-v2" && PairingProof.generation(forMethod: "oneTime") == "sill-pair-v2"
      && ["qr", "code", "ask", "cancel", "other"].allSatisfy { PairingProof.generation(forMethod: $0) == "sill-pair-v1" })
// The first generation's proof made with the default and with its label named: the same bytes.
let k1 = PairingProof.codeKey(code: "482913557208", macFingerprint: fpMac)!
check("first generation unchanged by the parameter",
      PairingProof.deviceProof(key: k1, deviceFingerprint: fpDev, macFingerprint: fpMac)
          == PairingProof.deviceProof(key: k1, deviceFingerprint: fpDev, macFingerprint: fpMac, generation: "sill-pair-v1"))

// MARK: The wire

func json<T: Encodable>(_ v: T) -> [String: Any] { (try? JSONSerialization.jsonObject(with: Wire.encode(v))) as? [String: Any] ?? [:] }
check("a password request is v 2", json(PairRequest(method: PairRequest.password, proof: "p", name: "Mac", model: nil))["v"] as? Int == 2)
check("a one-time request is v 2", json(PairRequest(method: PairRequest.oneTime, proof: "p", name: "Mac", model: nil))["v"] as? Int == 2)
check("the first generation's methods stay v 1", ["qr", "code", "ask", "cancel"].allSatisfy {
    json(PairRequest(method: $0, proof: "", name: "Mac", model: nil))["v"] as? Int == 1 })
check("an explicit v wins", json(PairRequest(v: 7, method: PairRequest.password, proof: "", name: "Mac", model: nil))["v"] as? Int == 7)
check("version(for:)", PairRequest.version(for: "password") == 2 && PairRequest.version(for: "oneTime") == 2 && PairRequest.version(for: "code") == 1)
let guestOK = PairResult(ok: true, proof: "x", macID: "m", name: "n", recognitionKey: "r", access: PairResult.guest)
check("a guest's ok says access guest", json(guestOK)["access"] as? String == "guest")
check("no access, no key", json(PairResult(ok: true, proof: "x"))["access"] == nil)
check("the reasons", PairResult.wrongPassword == "password" && PairResult.paused == "paused" && PairResult.off == "off")
check("the first public build's reasons are as they were",
      PairResult.knownReasons == ["code", "closed", "expired", "stopped", "busy", "shown", "openOnMac", "locked"])
let paused = PairResult(ok: false, reason: PairResult.paused, retryAfter: 60, message: "Too many wrong passwords.")
check("a new reason reaches an older device as its message", paused.unknownReasonMessage == "Too many wrong passwords.")
check("guestEnded", Goodbye.guestEnded == "guestEnded")
let info = MacInfo(macID: "m", name: "n", issuedAt: 1, remoteAccess: false, remotePort: 7455, internet: false, addresses: [], form: "mini")
check("MacInfo's form goes out", json(info)["form"] as? String == "mini")
check("and comes back", Wire.decode(MacInfo.self, from: Wire.encode(info))?.form == "mini")
check("no form, no key", json(MacInfo(macID: "m", name: "n", issuedAt: 1, remoteAccess: false, remotePort: 7455, internet: false, addresses: []))["form"] == nil)
check("an older MacInfo decodes", Wire.decode(MacInfo.self, from: Data(#"{"v":1,"macID":"m","name":"n","issuedAt":1,"remoteAccess":false,"remotePort":7455,"internet":false,"addresses":[]}"#.utf8))?.form == nil)
check("TXT w", PasswordTXT.takesPassword(["w": "1"]) && PasswordTXT.takesPassword(["W": "1"])
      && !PasswordTXT.takesPassword(["w": "0"]) && !PasswordTXT.takesPassword(["p": "1"]))

print("\(passes) passed, \(fails) failed")
exit(fails == 0 ? 0 : 1)
