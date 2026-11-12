import Foundation
import CryptoKit
import StreamProtocol

/// Pairing with a password, on the Mac (docs/superpowers/specs/2026-11-06-password-access-and-connect-window-design.md
/// §5): the unattended password's stored K (PasswordVerifierValue), the one-time password, the spacing and
/// pauses (PasswordGates: each door its own) and the guests it let in (GuestPass). RemoteAccess owns one and hands it each kind
/// 19 of the second generation (`judge`); what a right password does to the trust list, the snapshot and
/// the lines stays RemoteAccess's, as for the code. Main actor, as RemoteAccess. Nothing here prints a
/// password or K: the one-time password is printed only by the CLI's --one-time-password (`printsOneTime`),
/// which shows it as Sill.app's menu does.
///
/// TEST ONLY, on a test host (RemoteAccess.attach, DoorPolicy.isTestHost): SILL_TEST_PASSWORD_PAUSE=<s>
/// makes every pause that long, SILL_TEST_GUEST_GRACE=<s> a guest's grace, and SILL_TEST_ONE_TIME a fixed
/// one-time password that never changes (`useTestHooks`).
@MainActor
package final class PasswordAccess {
    /// Why Settings' Save kept no unattended password (spec §7.2): the store did not keep it (`store`, in its
    /// own words: the keychain's, in Sill.app), or anything else (`other`: the rules, the key's derivation or
    /// signature, no identity yet), in its own words. Only the store's failure is "The keychain didn’t keep
    /// the password: ‹reason›" in the sheet (the final review: every failure had that prefix).
    package enum SaveProblem: Equatable, Sendable {
        case store(String)
        case other(String)
        /// The reason alone, for a log line (the CLI's, the bare app's).
        package var reason: String {
            switch self { case .store(let r), .other(let r): return r }
        }
    }

    /// What `judge` decided. RemoteAccess carries out `paired` (the trust list) and `guest` (the
    /// snapshot), then sends the answer.
    enum Outcome {
        case answer(PairResult)
        case paired(PairResult)
        case guest(PairResult)
    }

    /// Called after every change Settings, the menu or the trust snapshot shows.
    var onChange: (() -> Void)?

    private(set) var unattended: PasswordVerifierValue.Read = .none
    private(set) var oneTimeOn = false
    private var oneTime: (text: String, key: SymmetricKey?)?
    private var gate: PasswordGates
    private(set) var guests: GuestPass
    /// SILL_TEST_ONE_TIME on a test host: the one-time password, which then never changes.
    private var fixedOneTime: String?
    /// Each door's pause while it runs, for the status, and the task that says when it ended.
    private var pauses: [PasswordGates.Door: (until: Date, after: Int, from: String)] = [:]
    private var pauseEnds: [PasswordGates.Door: Task<Void, Never>] = [:]
    private var expiry: Task<Void, Never>?
    /// Monotonic seconds (RemoteAccess's: the ask limits' clock, which runs through sleep), for the
    /// gate and the guests.
    private let clock: () -> Double

    init(pauseLengths: [Double] = PasswordGate.pauses, guestGrace: Double = GuestPass.grace, fixedOneTime: String? = nil,
         clock: @escaping () -> Double) {
        gate = PasswordGates(pauseLengths: pauseLengths)
        guests = GuestPass(grace: guestGrace)
        self.fixedOneTime = fixedOneTime.map(PasswordPairing.fold)
        self.clock = clock
    }

    /// TEST ONLY (see the type): the hooks a test host takes, read by RemoteAccess.attach before anything
    /// was judged, so nothing is lost. A pause or grace that is not a positive number, and a fixed one-time
    /// password that does not have its shape, are ignored with a line. A one-time password already drawn
    /// (the app turned the switch on before attach) is drawn again, now the fixed one.
    func useTestHooks(pause: String?, grace: String?, oneTime: String?, identity: HostIdentity) {
        if let pause {
            if let s = Double(pause), s > 0, s.isFinite {
                gate = PasswordGates(pauseLengths: [s])
                print("TEST: every password pause lasts \(Self.seconds(s)) s (SILL_TEST_PASSWORD_PAUSE).")
            } else {
                print("SILL_TEST_PASSWORD_PAUSE=\(pause) ignored: a number of seconds above 0.")
            }
        }
        if let grace {
            if let s = Double(grace), s > 0, s.isFinite {
                guests = GuestPass(grace: s)
                print("TEST: a guest's access ends \(Self.seconds(s)) s after its last session (SILL_TEST_GUEST_GRACE).")
            } else {
                print("SILL_TEST_GUEST_GRACE=\(grace) ignored: a number of seconds above 0.")
            }
        }
        if let oneTime {
            // Never printed: it is a password.
            if case .oneTime(let folded) = PasswordPairing.classify(oneTime) {
                fixedOneTime = folded
                print("TEST: the one-time password is fixed (SILL_TEST_ONE_TIME).")
                if oneTimeOn { renewOneTime(identity: identity, why: nil) }
            } else {
                print("SILL_TEST_ONE_TIME ignored: \(PasswordPairing.oneTimeLength) characters of the one-time password's alphabet.")
            }
        }
    }

    /// The CLI's --one-time-password: each one-time password printed as it is drawn ("One-time password:
    /// K7M2‑X9PQ"). Never in Sill.app, whose log keeps no password.
    package var printsOneTime = false

    /// What Settings › Devices, the menu and the card show (RemoteStatus.password).
    var status: PasswordStatus {
        let unattendedState: PasswordStatus.Unattended
        switch unattended {
        case .none: unattendedState = .notSet
        case .set(_, let at): unattendedState = .set(Date(timeIntervalSince1970: Double(at)))
        case .newKey: unattendedState = .newKey
        }
        let now = clock(), wall = Date().timeIntervalSince1970
        let list = guests.guests.values.sorted { $0.joinedAt < $1.joinedAt }.map { g in
            PasswordStatus.Guest(id: Base64URL.encode(g.fingerprint), name: g.displayName,
                                 joinedAt: Date(timeIntervalSince1970: (wall + g.joinedAt - now).rounded()), inSession: g.sessions > 0)
        }
        let running = pauses.filter { $0.value.until.timeIntervalSince1970 > wall }
        // One door's pause whole: the one that ends soonest (PasswordGates.shownPause).
        let shown = PasswordGates.shownPause(pauses, until: { $0.until.timeIntervalSince1970 }, now: wall)?.pause
        return PasswordStatus(unattended: unattendedState, oneTimeOn: oneTimeOn, oneTime: oneTimeOn ? oneTime?.text : nil, guests: list,
                              pausedUntil: shown?.until, pausedAfter: shown?.after ?? 0, pausedFrom: shown?.from,
                              pausedTitle: PasswordGates.menuTitle(paused: Set(running.keys)) ?? "Password Pairing Paused")
    }

    /// The remote door takes `sill-pair/1` for a password while either password can be judged.
    var takesProofs: Bool {
        if case .set = unattended { return true }
        return oneTimeOn
    }

    func isGuest(_ fingerprint: Data) -> Bool { guests.isGuest(fingerprint) }

    // MARK: The unattended password

    /// At launch: the stored record, as this Mac reads it. Nil (none saved, or a read that failed) is no
    /// password, never one.
    func load(_ record: Data?, identity: HostIdentity) {
        unattended = PasswordVerifierValue.decode(record, macID: identity.macID, verify: { identity.verifyRecord($0, signature: $1) })
        if record != nil, unattended == .none {
            print("Password: the stored password isn’t signed by this Mac’s key; no password is set.")
        }
        onChange?()
    }

    /// Settings' Save: K derived off the main actor (about 0.1 s), signed, saved. Nil when done,
    /// otherwise why not, for the sheet.
    func setUnattended(_ password: String, macName: String, store: IdentityStore, identity: HostIdentity) async -> SaveProblem? {
        guard PasswordPolicy.check(password, macName: macName).passes else { return .other("It doesn’t follow the rules.") }
        let fingerprint = identity.fingerprint
        let typed = PasswordPairing.Typed.password(password.precomposedStringWithCanonicalMapping)
        let key = await Task.detached(priority: .userInitiated) { PasswordPairing.key(typed, macFingerprint: fingerprint) }.value
        guard let key else { return .other("This Mac couldn’t derive its key.") }
        let setAt = Int(Date().timeIntervalSince1970)
        let bytes = key.withUnsafeBytes { Data($0) }
        guard let record = PasswordVerifierValue.encode(key: bytes, setAt: setAt, macID: identity.macID, sign: { identity.signRecord($0) }) else {
            return .other("This Mac’s key couldn’t sign it.")
        }
        do { try store.savePasswordVerifier(record) } catch { return .store("\(error)") }
        unattended = .set(key: bytes, setAt: setAt)
        gate.reset(.password)                // a new password: both doors' streaks afresh
        print("Password: the unattended password was set.")
        onChange?()
        return nil
    }

    /// Settings' Remove. Nil when done, otherwise why not. Devices paired with it stay paired.
    func removeUnattended(store: IdentityStore) -> String? {
        do { try store.savePasswordVerifier(nil) } catch { return "\(error)" }
        unattended = .none
        print("Password: the unattended password was removed.")
        onChange?()
        return nil
    }

    // MARK: The one-time password

    /// The switch (Settings, the bare app's -SillSetAfter, the CLI's --one-time-password). On: a new
    /// one-time password. Off: none; guests already in stay (§5.5).
    func setOneTime(on: Bool, identity: HostIdentity) {
        guard on != oneTimeOn else { return }
        oneTimeOn = on
        if on { renewOneTime(identity: identity, why: nil) } else { oneTime = nil; gate.reset(.oneTime) }
        onChange?()
    }

    /// New One-Time Password, a guest's use, five wrong tries, a launch with the switch on. `why`: the
    /// line's reason, nil for none.
    func renewOneTime(identity: HostIdentity, why: String?) {
        guard oneTimeOn else { return }
        guard let text = fixedOneTime ?? OneTimePassword.generate() else {
            print("Guest: no one-time password could be drawn: the random source failed.")
            oneTime = nil
            onChange?()
            return
        }
        oneTime = (text, nil)
        gate.reset(.oneTime)
        if let why { print("Guest: the one-time password changed (\(why)).") }
        if printsOneTime { print("One-time password: \(PasswordPairing.display(text))") }
        let fingerprint = identity.fingerprint
        Task {
            let key = await Task.detached(priority: .userInitiated) { PasswordPairing.key(.oneTime(text), macFingerprint: fingerprint) }.value
            // Only if it is still this one-time password: a newer one may have been drawn meanwhile.
            if oneTime?.text == text { oneTime = (text, key) }
        }
        onChange?()
    }

    // MARK: Judging kind 19 of the second generation

    /// One `password` or `oneTime` request at `door`, whose gate alone it meets. `source` names where it came
    /// from in the lines. `alreadyPaired`:
    /// the key is on the trust list (RemoteAccess), so a right one-time password makes it no guest: it is
    /// paired for good already, and a guest record beside that would outlive its Remove.
    func judge(_ request: PairRequest, at door: PasswordGates.Door, deviceFingerprint: Data, alreadyPaired: Bool, source: String,
               identity: HostIdentity, macName: String) -> Outcome {
        let proof = Base64URL.decode(request.proof) ?? Data()
        let generation = PasswordPairing.generation
        let device = Self.deviceName(request)
        switch request.method {
        case PairRequest.password:
            guard case .set(let bytes, _) = unattended else {
                return .answer(PairResult(ok: false, reason: PairResult.off, message: "\(macName) has no password set."))
            }
            switch gate.admit(.password, at: door, now: clock()) {
            case .busy(let after): return .answer(Self.busy(after))
            case .paused(let after): return .answer(Self.paused(after))
            case .judge: break
            }
            let key = SymmetricKey(data: bytes)
            guard PairingProof.isValidDeviceProof(proof, key: key, deviceFingerprint: deviceFingerprint,
                                                  macFingerprint: identity.fingerprint, generation: generation) else {
                switch gate.wrong(.password, at: door, now: clock()) {
                case .triesLeft(let left):
                    print("Password: a wrong password from \(source); \(left) tr\(left == 1 ? "y" : "ies") left before a pause \(door.words).")
                    onChange?()
                    return .answer(PairResult(ok: false, reason: PairResult.wrongPassword, triesLeft: left, message: "Wrong password."))
                case .pausedFor(let length):
                    paused(door, for: length, from: source)
                    return .answer(Self.paused(length))
                case .renewOneTime:
                    return .answer(PairResult(ok: false, reason: PairResult.closed))   // never for .password
                }
            }
            gate.right(.password, at: door)
            pauses[door] = nil
            pauseEnds[door]?.cancel()
            // Paired for good now: no longer a guest, if it was one (its key's sessions are a paired
            // device's from here on).
            forget(deviceFingerprint)
            print("Password: \(device) paired with the unattended password from \(source).")
            guard let ok = okResult(key: key, deviceFingerprint: deviceFingerprint, identity: identity, macName: macName, guest: false) else {
                return .answer(PairResult(ok: false, reason: PairResult.closed))
            }
            return .paired(ok)
        case PairRequest.oneTime:
            guard oneTimeOn, let current = oneTime else {
                return .answer(PairResult(ok: false, reason: PairResult.off, message: "\(macName)’s one-time password is off."))
            }
            // Its K is still being derived (about 0.1 s after it was drawn): nothing counted.
            guard let key = current.key else { return .answer(Self.busy(1)) }
            switch gate.admit(.oneTime, at: door, now: clock()) {
            case .busy(let after), .paused(let after): return .answer(Self.busy(after))
            case .judge: break
            }
            guard PairingProof.isValidDeviceProof(proof, key: key, deviceFingerprint: deviceFingerprint,
                                                  macFingerprint: identity.fingerprint, generation: generation) else {
                switch gate.wrong(.oneTime, at: door, now: clock()) {
                case .triesLeft(let left):
                    print("Guest: a wrong one-time password from \(source); \(left) tr\(left == 1 ? "y" : "ies") left before it changes.")
                    return .answer(PairResult(ok: false, reason: PairResult.wrongPassword, triesLeft: left, message: "Wrong password."))
                case .renewOneTime, .pausedFor:
                    renewOneTime(identity: identity, why: "\(PasswordGate.maxWrong) wrong tries")
                    return .answer(PairResult(ok: false, reason: PairResult.wrongPassword, triesLeft: 0,
                                              message: "Wrong one-time password. \(macName) shows a new one now."))
                }
            }
            if alreadyPaired {
                // A device paired for good is no guest of anything (§5.5, §6.5): its answer is a paired
                // device's (no `access`), and nothing is added that its Remove would leave behind. The
                // one-time password was used, so it changes all the same.
                print("Guest: \(device) typed the one-time password from \(source); it is paired already, and the password changed.")
                renewOneTime(identity: identity, why: nil)
                return .answer(okResult(key: key, deviceFingerprint: deviceFingerprint, identity: identity, macName: macName, guest: false)
                               ?? PairResult(ok: false, reason: PairResult.closed))
            }
            // Its own random recognition key, never the Mac's (GuestPass.okFields), drawn before it is let in.
            guard let ok = okResult(key: key, deviceFingerprint: deviceFingerprint, identity: identity, macName: macName, guest: true) else {
                print("Guest: \(device) wasn’t let in: the random source failed.")
                return .answer(PairResult(ok: false, reason: PairResult.closed))
            }
            admitGuest(deviceFingerprint, request)
            print("Guest: \(device) joined with the one-time password from \(source); it changed.")
            renewOneTime(identity: identity, why: nil)
            scheduleExpiry()
            return .guest(ok)
        default:
            return .answer(PairResult(ok: false, reason: PairResult.closed))
        }
    }

    /// A guest let in. GuestPass starts a key it already has afresh, with no session; one whose sessions
    /// still run (a guest that typed a newer one-time password while connected) keeps them counted, so it
    /// is never taken for idle and let go while it streams.
    private func admitGuest(_ fingerprint: Data, _ request: PairRequest) {
        let running = guests.guests[fingerprint]?.sessions ?? 0
        let name = SafeText.label(request.name)
        guests.admit(fingerprint: fingerprint, name: name.isEmpty ? "Device" : name, model: Self.model(request), now: clock())
        for _ in 0..<running { guests.sessionStarted(fingerprint) }
    }

    /// The unattended password's fifth wrong one at `door`: that door paused, for the status until it ends.
    private func paused(_ door: PasswordGates.Door, for length: Double, from source: String) {
        pauses[door] = (Date().addingTimeInterval(length), PasswordGate.maxWrong, source)
        print(PasswordGates.pausedLine(door, duration: Self.duration(length)))
        onChange?()
        pauseEnds[door]?.cancel()
        pauseEnds[door] = Task { [weak self] in
            try? await Task.sleep(for: .seconds(length + 0.05))
            guard !Task.isCancelled else { return }
            self?.onChange?()    // the status's pausedUntil is nil from now on
        }
    }

    /// Kind 20 ok: proof_M, the Mac's ID and name, and the recognition key and `access` GuestPass.okFields gives
    /// for `guest`: a paired device the Mac's own key, a guest 32 random bytes and "guest", never the Mac's key.
    /// Nil when a guest's key could not be drawn.
    private func okResult(key: SymmetricKey, deviceFingerprint: Data, identity: HostIdentity, macName: String,
                          guest: Bool) -> PairResult? {
        guard let fields = GuestPass.okFields(guest: guest, guestAccess: PairResult.guest, macKey: identity.recognitionKey,
                                              draw: Self.randomKey) else { return nil }
        let proofM = PairingProof.macProof(key: key, macFingerprint: identity.fingerprint, deviceFingerprint: deviceFingerprint,
                                           generation: PasswordPairing.generation)
        return PairResult(ok: true, proof: Base64URL.encode(proofM), macID: identity.macID, name: macName,
                          recognitionKey: Base64URL.encode(fields.recognitionKey), access: fields.access)
    }

    /// 32 random bytes, or nil when the system's random source failed.
    static func randomKey() -> Data? {
        var bytes = [UInt8](repeating: 0, count: 32)
        return PasswordPolicy.systemRandom(&bytes) ? Data(bytes) : nil
    }

    // MARK: Guests' sessions

    /// A session of `fingerprint` started or ended (the coordinator, through RemoteAccess). Whether it
    /// was a guest's.
    @discardableResult
    func sessionStarted(_ fingerprint: Data) -> Bool {
        guard guests.sessionStarted(fingerprint) else { return false }
        onChange?()
        return true
    }

    @discardableResult
    func sessionEnded(_ fingerprint: Data) -> Bool {
        guard guests.sessionEnded(fingerprint, now: clock()) else { return false }
        if let g = guests.guests[fingerprint], g.sessions == 0 {
            print("Guest: \(g.displayName) left; its access ends in \(Self.seconds(guests.graceLength)) s.")
        }
        scheduleExpiry()
        onChange?()
        return true
    }

    /// The key was removed from the trust list, or paired for good some other way (RemoteAccess): no longer
    /// a guest either, with no line (the removal's or the pairing's says it), so no way in is left behind.
    /// Whether it was one. The caller publishes the snapshot.
    @discardableResult
    func forget(_ fingerprint: Data) -> Bool {
        guard guests.end(fingerprint) != nil else { return false }
        scheduleExpiry()
        return true
    }

    /// Disconnect ‹guest›: gone now. RemoteAccess closes its sessions with goodbye `guestEnded`.
    func disconnect(_ fingerprint: Data) -> GuestPass.Guest? {
        guard let g = guests.end(fingerprint) else { return nil }
        print("Guest: \(g.displayName) disconnected from this Mac.")
        onChange?()
        return g
    }

    private func scheduleExpiry() {
        expiry?.cancel()
        guard let at = guests.nextExpiry() else { return }
        let wait = max(0, at - clock())
        expiry = Task { [weak self] in
            try? await Task.sleep(for: .seconds(wait + 0.05))
            guard !Task.isCancelled, let self else { return }
            for g in self.guests.expire(now: self.clock()) { print("Guest: \(g.displayName)’s access ended.") }
            self.onChange?()
            self.scheduleExpiry()
        }
    }

    // MARK: Words

    /// "iPad (iPad14,1)": the device's own name and model, cleaned, as a paired one is shown.
    static func deviceName(_ r: PairRequest) -> String {
        PairedDevice(fingerprint: "", name: SafeText.label(r.name), model: model(r), pairedAt: 0, method: "").displayName
    }

    static func model(_ r: PairRequest) -> String? {
        r.model.map { SafeText.label($0) }.flatMap { $0.isEmpty ? nil : $0 }
    }

    static func busy(_ after: Double) -> PairResult {
        PairResult(ok: false, reason: PairResult.busy, retryAfter: (after * 10).rounded(.up) / 10)
    }

    static func paused(_ after: Double) -> PairResult {
        PairResult(ok: false, reason: PairResult.paused, retryAfter: after.rounded(.up),
                   message: "Too many wrong passwords. Try again in \(duration(after)).")
    }

    /// "60", "2.5": a number of seconds for a line, without a needless ".0".
    static func seconds(_ s: Double) -> String { s == s.rounded() && abs(s) < 1e9 ? "\(Int(s))" : "\(s)" }

    /// "1 minute", "15 minutes", "1 hour", "40 seconds": whole units, rounded up.
    static func duration(_ seconds: Double) -> String {
        let s = Int(seconds.rounded(.up))
        if s < 60 { return "\(s) second\(s == 1 ? "" : "s")" }
        if s < 3600 { let m = (s + 59) / 60; return "\(m) minute\(m == 1 ? "" : "s")" }
        let h = (s + 3599) / 3600
        return "\(h) hour\(h == 1 ? "" : "s")"
    }
}
