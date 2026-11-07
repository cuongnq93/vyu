// password-gate (docs/superpowers/specs/2026-11-06-password-access-and-connect-window-design.md §5.4): the
// spacing after a wrong password, the unattended password's pauses, the one-time password's renewal, what a
// right one ends, the 24 hours that forget the pauses, and a model of random sessions against the rules as
// written. Compiled with PasswordGate as one module (../module.py).
import Foundation
var fails = 0, passes = 0
func check(_ name: String, _ ok: Bool) { if ok { passes += 1; print("ok   \(name)") } else { fails += 1; print("FAIL \(name)") }; fflush(stdout) }
typealias G = PasswordGate

// MARK: Spacing
var g = G()
check("a first try is judged", g.admit(.password, now: 0) == .judge)
check("a wrong one: 4 left", g.wrong(.password, now: 0) == .triesLeft(4))
check("too soon after it: busy 1 s", g.admit(.password, now: 0.5) == .busy(retryAfter: 0.5))
check("a second later: judged", g.admit(.password, now: 1) == .judge)
check("the second wrong: 3 left", g.wrong(.password, now: 1) == .triesLeft(3))
check("then 2 s", g.admit(.password, now: 2) == .busy(retryAfter: 1) && g.admit(.password, now: 3) == .judge)
check("the third wrong: 2 left", g.wrong(.password, now: 3) == .triesLeft(2))
check("then 4 s", g.admit(.password, now: 6.9) != .judge && g.admit(.password, now: 7) == .judge)
check("the fourth wrong: 1 left", g.wrong(.password, now: 7) == .triesLeft(1))
check("then 8 s", g.admit(.password, now: 14.9) != .judge && g.admit(.password, now: 15) == .judge)
check("the one-time password has its own streak", g.admit(.oneTime, now: 15) == .judge)
var sp = G()
_ = sp.wrong(.password, now: 0)
check("a wrong password does not space the one-time password", sp.admit(.oneTime, now: 0.5) == .judge && sp.admit(.password, now: 0.5) != .judge)

// MARK: Pauses
check("the fifth wrong pauses 60 s", g.wrong(.password, now: 15) == .pausedFor(60))
check("paused: even the right password waits", g.admit(.password, now: 20) == .paused(retryAfter: 55))
check("pauseLeft", g.pauseLeft(now: 20) == 55 && g.pauseLeft(now: 75) == nil)
check("the one-time password is not paused", g.admit(.oneTime, now: 20) == .judge)
check("after the pause: judged, the streak afresh", g.admit(.password, now: 75) == .judge && g.wrong(.password, now: 75) == .triesLeft(4))
func streak(_ g: inout G, from t: Double) -> (G.AfterWrong, Double) {
    var now = t, last = G.AfterWrong.triesLeft(5)
    for _ in 0..<5 {
        while g.admit(.password, now: now) != .judge { now += 0.5 }
        last = g.wrong(.password, now: now)
    }
    return (last, now)
}
var p = G()
var (r1, t1) = streak(&p, from: 0)
check("first pause 60", r1 == .pausedFor(60))
var (r2, t2) = streak(&p, from: t1 + 60)
check("second pause 300", r2 == .pausedFor(300))
var (r3, t3) = streak(&p, from: t2 + 300)
check("third pause 900", r3 == .pausedFor(900))
var (r4, t4) = streak(&p, from: t3 + 900)
check("fourth pause 3,600", r4 == .pausedFor(3600))
var (r5, _) = streak(&p, from: t4 + 3600)
check("and 3,600 from then on", r5 == .pausedFor(3600))
_ = (t1, t2, t3, t4)

// MARK: A right password, and 24 hours
var q = G()
_ = q.wrong(.password, now: 0); _ = q.wrong(.password, now: 1)
q.reset(.password)
check("a right one ends the streak and the spacing", q.admit(.password, now: 1.1) == .judge && q.wrong(.password, now: 1.1) == .triesLeft(4))
var d = G()
_ = streak(&d, from: 0)
check("a pause level counted", d.pauseLevel == 1)
_ = d.wrong(.password, now: 1000)
check("the pause level stays within 24 hours", d.pauseLevel == 1)
check("24 hours without a wrong one: a try forgets", d.admit(.password, now: 1000 + 86_400) == .judge && d.pauseLevel == 0)
check("and the next streak pauses 60 again", streak(&d, from: 1000 + 86_400).0 == .pausedFor(60))
var e = G()
_ = e.wrong(.password, now: 0)
check("23 hours 59 min: still spaced from that streak", e.admit(.password, now: 86_340) == .judge && e.wrong(.password, now: 86_340) == .triesLeft(3))

// MARK: The one-time password
var o = G()
for i in 0..<4 { _ = o.wrong(.oneTime, now: Double(i) * 10) }
check("the one-time password's fifth wrong: renew", o.wrong(.oneTime, now: 50) == .renewOneTime)
check("renewing never pauses", o.admit(.oneTime, now: 50) == .judge && o.admit(.password, now: 50) == .judge && o.pausedUntil == 0)
check("its streak starts afresh", o.wrong(.oneTime, now: 50) == .triesLeft(4))
o.reset(.oneTime)
check("a new one-time password ends its streak", o.admit(.oneTime, now: 50.1) == .judge)

// MARK: Test pauses
var t = G(pauseLengths: [3])
check("SILL_TEST_PASSWORD_PAUSE's one length, every time", streak(&t, from: 0).0 == .pausedFor(3))
check("an empty list is the real pauses", G(pauseLengths: []).pauseLengths == G.pauses)

// MARK: A model: random sessions against the rules as written
var rng = SystemRandomNumberGenerator()
var modelOK = true
for _ in 0..<5_000 {
    var gate = G()
    var now = 0.0, wrongInStreak = 0, level = 0, pausedUntil = 0.0, nextAt = 0.0, lastWrong: Double? = nil
    for _ in 0..<40 {
        now += Double(Int.random(in: 0...200, using: &rng)) / 10 + (Int.random(in: 0...20, using: &rng) == 0 ? 86_400 : 0)
        if let l = lastWrong, now - l >= 86_400 { level = 0; wrongInStreak = 0; nextAt = 0; lastWrong = nil }
        let expected: G.Verdict = now < pausedUntil ? .paused(retryAfter: pausedUntil - now)
            : (now < nextAt ? .busy(retryAfter: nextAt - now) : .judge)
        let got = gate.admit(.password, now: now)
        if got != expected { modelOK = false; break }
        guard got == .judge else { continue }
        if Bool.random(using: &rng) {
            gate.reset(.password); wrongInStreak = 0; nextAt = 0
        } else {
            lastWrong = now
            wrongInStreak += 1
            let after = gate.wrong(.password, now: now)
            if wrongInStreak == 5 {
                let length = G.pauses[min(level, 3)]
                level += 1; pausedUntil = now + length; wrongInStreak = 0; nextAt = 0
                if after != .pausedFor(length) { modelOK = false; break }
            } else {
                nextAt = now + G.spacing[wrongInStreak - 1]
                if after != .triesLeft(5 - wrongInStreak) { modelOK = false; break }
            }
        }
    }
    if !modelOK { break }
}
check("5,000 random sessions follow the rules as written", modelOK)

print("\(passes) passed, \(fails) failed")
exit(fails == 0 ? 0 : 1)
