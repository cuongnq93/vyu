// password-policy (docs/superpowers/specs/2026-11-06-password-access-and-connect-window-design.md §5.2, §5.3):
// the unattended password's rules at their edges, the meter, Suggest Strong Password, and the one-time
// password's drawing (OneTimePassword). Compiled with StreamProtocol's sources, PasswordPolicy,
// CommonPasswords and OneTimePassword as one module (../module.py).
import Foundation
var fails = 0, passes = 0
func check(_ name: String, _ ok: Bool) { if ok { passes += 1; print("ok   \(name)") } else { fails += 1; print("FAIL \(name)") }; fflush(stdout) }
typealias PP = PasswordPolicy
let mac = "Cuong’s MacBook Pro"
func broken(_ p: String, _ name: String = mac) -> [PP.Rule] { PP.check(p, macName: name).broken }

// MARK: Length
check("11 characters are short", broken("Tq7-vx2Lp9z") == [.length])
check("12 characters pass", broken("Tq7-vx2Lp9zW").isEmpty)
check("length counts characters, not bytes", broken("Ťq7-vx2Lp9zW").isEmpty && broken("Ťq7-vx2Lp9z") == [.length])

// MARK: Kinds
check("two kinds fail", broken("tqvxlpzwmnrs7") == [.kinds])
check("lower, upper and number pass", broken("Tq7vx2Lp9zWm").isEmpty)
check("lower, number and symbol pass", broken("tq7-vx2-lp9z").isEmpty)
check("upper, number and symbol pass", broken("TQ7-VX2-LP9Z").isEmpty)
check("lower, upper and symbol pass", broken("Tq-vx-Lp-zWm").isEmpty)
check("a space is a symbol", broken("tq7 vx2 lp9z").isEmpty)
check("non-ASCII letters count by case", PP.kinds("éÉ") == [.lower, .upper])
check("kinds", PP.kinds("a") == [.lower] && PP.kinds("A") == [.upper] && PP.kinds("7") == [.number] && PP.kinds("-") == [.symbol])

// MARK: Common
check("on the list as typed", PP.isCommon("qwertyuiop", macName: ""))
check("on the list without the ends' digits and symbols", broken("Qwertyuiop123!") == [.common])
check("contains password", broken("myPassword-77x") == [.common])
check("contains sill, any case", broken("ThinkSILL-2026") == [.common])
check("a word of the Mac's name of 4 letters or more", broken("Cuong-Rides-77") == [.common] && broken("MacBook-Vx9-q1") == [.common])
check("3-letter words of the name do not count", broken("Prolific-Vx9-q1").isEmpty)
check("another Mac's name changes nothing", broken("Cuong-Rides-77", "Studio-M2").isEmpty)
check("four in a row pass", broken("Tq7-xxxx-Lp9z").isEmpty)
check("five in a row fail", broken("Tq7-xxxxx-Lp9z") == [.common])
check("a run across case is two runs", broken("Tq7-xxXXx-Lp9z").isEmpty)

// MARK: The one-time password's shape
check("an unattended password never has the one-time shape", broken("A-b-C-d-2-f-G-h") == [.shape])
check("one more character and it is no longer that shape", broken("A-b-C-d-2-f-G-h-j").isEmpty)

// MARK: Several rules at once, in order
check("every rule broken, in order", broken("password") == [.length, .kinds, .common])

// MARK: The meter
check("broken is weak", PP.check("short", macName: "").strength == .weak)
check("12 of three kinds is fair (71 bits)", PP.check("Tq7vx2Lp9zWm", macName: "").strength == .fair)
check("14 of three kinds is strong (83 bits)", PP.check("Tq7vx2Lp9zWmKr", macName: "").strength == .strong)
check("12 of four kinds is fair (78.8 bits)", PP.check("Tq7-x2Lp9zW!", macName: "").strength == .fair)
check("13 of four kinds is strong (85.4 bits)", PP.check("Tq7-x2Lp9zW!a", macName: "").strength == .strong)
check("bits", abs(PP.bits("Tq7vx2Lp9zWm") - 12 * log2(62.0)) < 1e-9 && PP.bits("") == 0)

// MARK: Suggest Strong Password
var allPass = true, allShape = true, allKinds = true
for _ in 0..<10_000 {
    guard let s = PP.suggest(macName: mac) else { allPass = false; break }
    if !PP.check(s, macName: mac).passes || PP.check(s, macName: mac).strength != .strong { allPass = false }
    if !PP.kinds(s).isSuperset(of: [.lower, .upper, .number]) { allKinds = false }
    let groups = s.split(separator: "-")
    if s.count != 19 || groups.count != 4 || !groups.allSatisfy({ $0.count == 4 }) { allShape = false }
}
check("10,000 suggestions all pass and are strong", allPass)
check("four groups of four", allShape)
check("each with lowercase, uppercase and a number", allKinds)
check("a random source that fails gives none", PP.suggest(random: { _ in false }) == nil)

// MARK: The one-time password
var counts: [Character: Int] = [:]
var shapeOK = true
let draws = 100_000
for _ in 0..<draws {
    guard let o = OneTimePassword.generate() else { shapeOK = false; break }
    if o.count != 8 || PasswordPairing.classify(o) != .oneTime(o) { shapeOK = false }
    for c in o { counts[c, default: 0] += 1 }
}
check("100,000 one-time passwords, each of its own shape", shapeOK)
check("every character of the alphabet drawn, none other", Set(counts.keys) == Set(PasswordPairing.oneTimeAlphabet))
let expected = Double(draws * 8) / 31
let chi = counts.values.reduce(0.0) { $0 + pow(Double($1) - expected, 2) / expected }
check("evenly drawn (chi-squared \(Int(chi)) under 70, 30 degrees of freedom)", chi < 70)
// A source whose every byte is 255 (never taken) then 0: the rejection holds.
var calls = 0
let skewed = OneTimePassword.generate { bytes in calls += 1; bytes = [UInt8](repeating: calls == 1 ? 255 : 0, count: bytes.count); return true }
check("bytes of 248 or more are drawn again", skewed == "22222222" && calls == 2)
check("a random source that fails gives none", OneTimePassword.generate(random: { _ in false }) == nil)

print("\(passes) passed, \(fails) failed")
exit(fails == 0 ? 0 : 1)
