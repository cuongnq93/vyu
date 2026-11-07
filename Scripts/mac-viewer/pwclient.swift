// TEST ONLY (docs/superpowers/plans/2026-11-06-password-access-and-connect-window.md, Task 9): pairs with a
// password and runs a session, as Scripts/sillclient.py's --pair-password and --pair-one-time do, on a Mac
// whose Python has no TLS 1.3: Apple's python3 (3.9.6 with LibreSSL 2.8.3) stops sillclient.py's every TLS
// path at "Unsupported protocol version 0x304". It is built from StreamProtocol's own sources, as one module:
// RemoteTLS (the TLS builder both doors' ends use), PasswordPairing and PairingProof (K and both proofs), so
// what it sends is what a device sends. Its flags have sillclient.py's shape. It never prints a password or K.
//
// Build (Scripts/mac-viewer/loopback.sh does it): Sources/StreamProtocol/*.swift with their
// `import StreamProtocol` lines dropped, and this file as main.swift, through swiftc.
// Run:  pwclient PORT [SECONDS] [desktop|none] --identity=DIR [--pair-password=P | --pair-one-time=P]
//                [--set=K=V[,K=V]@T]... [--pairing-wanted@T]... [--device=NAME]
//   --identity=DIR      this client's P-256 key (DIR/key) and the Mac it paired with (DIR/mac, the Mac's key's
//                       fingerprint), 0600 in a 0700 folder, made on first use: pwclient's own files, not
//                       sillclient.py's
//   --pair-password=P   first, kind 19 `password` at v 2 on a sill-pair/1 connection with no pin (the proofs
//                       bind both keys); kind 20 printed; an ok has its proof_M and Mac ID checked, then the
//                       Mac is saved
//   --pair-one-time=P   the same with `oneTime`, P folded (spaces and dashes dropped, upper case): a guest's
//                       answer is saved too, so the session that follows is pinned
//   then, unless SECONDS is 0 (default 5), a session (sill/1) pinned to the saved Mac: the source (default
//   desktop) selected, a ping every 0.25 s as a device sends them, each kind 16, kind 18 (its signed info as
//   sent, verified=1 when it verifies against the pin) and kind 22 printed with the seconds into the session,
//   and every kind counted at the end
//   --set=K=V[,K=V]@T   a kind 17 T seconds into the session, tokens 1, 2, 3... in send order. Keys: maxFPS,
//                       bitrate, captureScale, prioritizeSpeed, virtualDisplay, directWireless, sendAudio;
//                       booleans take 1/0/true/false/on/off
//   --pairing-wanted@T  a kind 21 ("show your pairing code", Pair This iPad…) T seconds into the session, as
//                       sillclient.py's: a paired session's, and a guest's, is ignored by the Mac
//   --device=NAME       the name kind 19 gives (pwclient when left out; the model is always pwclient)
// Exit: 0 when the pairing asked for was ok and the session asked for ran; 1 when the pairing was refused or
// failed, or the session was refused; 2 for a bad argument.
import Foundation
import Network
import CryptoKit

setvbuf(stdout, nil, _IOLBF, 0)

func usage(_ why: String) -> Never {
    print("pwclient: \(why)")
    print("usage: pwclient PORT [SECONDS] [desktop|none] --identity=DIR [--pair-password=P | --pair-one-time=P] "
          + "[--set=K=V[,K=V]@T]... [--pairing-wanted@T]... [--device=NAME]")
    exit(2)
}

// MARK: Arguments

var positional: [String] = []
var identityPath: String?
var pairing: (method: String, text: String)?
var device = "pwclient"
var changes: [(at: Double, change: HostSettingsChange)] = []
var wanted: [Double] = []

/// "K=V[,K=V]@T" as a kind 17 (its token given later, in send order).
func parseSet(_ value: String) -> (Double, HostSettingsChange) {
    guard let at = value.lastIndex(of: "@"), let t = Double(value[value.index(after: at)...]), t >= 0 else {
        usage("--set=\(value): K=V[,K=V]@T")
    }
    var c = HostSettingsChange()
    func bool(_ v: String) -> Bool {
        switch v.lowercased() {
        case "1", "true", "on": return true
        case "0", "false", "off": return false
        default: usage("--set: \(v) is not a boolean")
        }
    }
    for pair in value[..<at].split(separator: ",") {
        let kv = pair.split(separator: "=", maxSplits: 1).map(String.init)
        guard kv.count == 2 else { usage("--set: \(pair) is not K=V") }
        switch kv[0] {
        case "maxFPS": guard let n = Int(kv[1]) else { usage("--set: maxFPS=\(kv[1])") }; c.maxFPS = n
        case "bitrate": guard let n = Int(kv[1]) else { usage("--set: bitrate=\(kv[1])") }; c.bitrate = n
        case "captureScale": guard let n = Double(kv[1]) else { usage("--set: captureScale=\(kv[1])") }; c.captureScale = n
        case "prioritizeSpeed": c.prioritizeSpeed = bool(kv[1])
        case "virtualDisplay": c.virtualDisplay = bool(kv[1])
        case "directWireless": c.directWireless = bool(kv[1])
        case "sendAudio": c.sendAudio = bool(kv[1])
        default: usage("--set: no key \(kv[0])")
        }
    }
    return (t, c)
}

for argument in CommandLine.arguments.dropFirst() {
    guard argument.hasPrefix("--") else { positional.append(argument); continue }
    if argument.hasPrefix("--pairing-wanted@") {
        guard let t = Double(argument.dropFirst("--pairing-wanted@".count)), t >= 0 else { usage("\(argument): --pairing-wanted@T") }
        wanted.append(t)
        continue
    }
    let parts = argument.dropFirst(2).split(separator: "=", maxSplits: 1).map(String.init)
    let value = parts.count == 2 ? parts[1] : nil
    switch (parts[0], value) {
    case ("identity", let v?): identityPath = v
    case ("pair-password", let v?):
        guard pairing == nil else { usage("one of --pair-password and --pair-one-time") }
        pairing = (PairRequest.password, v)
    case ("pair-one-time", let v?):
        guard pairing == nil else { usage("one of --pair-password and --pair-one-time") }
        pairing = (PairRequest.oneTime, v)
    case ("set", let v?): changes.append(parseSet(v))
    case ("device", let v?): device = v
    default: usage("unknown flag \(argument)")
    }
}
guard (1...3).contains(positional.count), let portNumber = UInt16(positional[0]), let port = NWEndpoint.Port(rawValue: portNumber) else {
    usage("PORT [SECONDS] [desktop|none]")
}
let seconds = positional.count > 1 ? Double(positional[1]) ?? -1 : 5
guard seconds >= 0 else { usage("SECONDS must be a number, 0 or more") }
let source: StreamSource
switch positional.count > 2 ? positional[2] : "desktop" {
case "desktop": source = .desktop
case "none": source = .none
default: usage("the source is desktop or none")
}
guard let identityPath else { usage("--identity=DIR is required") }
changes.sort { $0.at < $1.at }
wanted.sort()

// MARK: This client's key, and the Mac it paired with

let dir = URL(fileURLWithPath: identityPath)
try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true, attributes: [.posixPermissions: 0o700])
let keyFile = dir.appendingPathComponent("key"), macFile = dir.appendingPathComponent("mac")

func writePrivate(_ data: Data, to url: URL) {
    guard FileManager.default.createFile(atPath: url.path, contents: data, attributes: [.posixPermissions: 0o600]) else {
        print("pwclient: couldn’t write \(url.path)"); exit(1)
    }
}

let key: SecKey = {
    if let d = try? Data(contentsOf: keyFile), let k = RemoteKey.importPrivate(d) { return k }
    guard let k = RemoteKey.generate(), let d = RemoteKey.export(k) else { print("pwclient: no key could be made"); exit(1) }
    writePrivate(d, to: keyFile)
    return k
}()
guard let me = RemoteIdentity(privateKey: key) else { print("pwclient: no identity could be made"); exit(1) }
let queue = DispatchQueue(label: "pwclient")

// MARK: The connection

/// What the network queue hands the main thread: the peer's fingerprint from the verify block, and the
/// bytes read so far. Under its lock; `arrived` is signalled at each chunk and at the end.
final class Inbox: @unchecked Sendable {
    private let lock = NSLock()
    private var buffer = Data()
    private var ended = false
    private var fingerprint: Data?
    let arrived = DispatchSemaphore(value: 0)

    func sawPeer(_ fp: Data?) { lock.lock(); fingerprint = fp; lock.unlock() }
    var peer: Data? { lock.lock(); defer { lock.unlock() }; return fingerprint }
    var isClosed: Bool { lock.lock(); defer { lock.unlock() }; return ended }

    func append(_ data: Data?, end: Bool) {
        lock.lock()
        if let data { buffer.append(data) }
        if end { ended = true }
        lock.unlock()
        arrived.signal()
    }

    /// One whole message (its kind's byte, its header, its payload), if the buffer holds one.
    func take() -> (kind: UInt8, header: StreamHeader, payload: Data)? {
        lock.lock(); defer { lock.unlock() }
        guard buffer.count >= StreamMessage.headerLength,
              let h = StreamMessage.parseHeader(buffer.prefix(StreamMessage.headerLength)),
              buffer.count >= StreamMessage.headerLength + h.payloadLength else { return nil }
        let start = buffer.startIndex
        let kind = buffer[start]
        let payload = buffer.subdata(in: (start + StreamMessage.headerLength)..<(start + StreamMessage.headerLength + h.payloadLength))
        buffer.removeSubrange(start..<(start + StreamMessage.headerLength + h.payloadLength))
        return (kind, h, payload)
    }
}

/// Reads until the connection ends, on the network queue.
func pump(_ c: NWConnection, _ inbox: Inbox) {
    c.receive(minimumIncompleteLength: 1, maximumLength: 1 << 20) { data, _, done, error in
        let end = done || error != nil
        inbox.append(data, end: end)
        if !end { pump(c, inbox) }
    }
}

/// TLS 1.3 with one ALPN, pinned to `pin` (nil: any key). Nil when it does not come up.
func connect(alpn: String, pin: Data?, inbox: Inbox) -> NWConnection? {
    let tls = RemoteTLS.options(identity: me.tls, role: .client(alpn: alpn), verify: { fp in
        inbox.sawPeer(fp)
        return pin == nil || fp == pin
    }, queue: queue)
    let c = NWConnection(host: "127.0.0.1", port: port, using: RemoteTLS.parameters(tls: tls, dialing: true))
    let ready = DispatchSemaphore(value: 0)
    final class Outcome: @unchecked Sendable { var ok = false; var why = "" }
    let outcome = Outcome()
    c.stateUpdateHandler = { s in
        switch s {
        case .ready: outcome.ok = true; ready.signal()
        case .failed(let e): outcome.why = "TLS failed: \(e)"; ready.signal()
        case .waiting(let e): outcome.why = "TLS waiting: \(e)"; c.cancel(); ready.signal()
        default: break
        }
    }
    c.start(queue: queue)
    if ready.wait(timeout: .now() + 10) == .timedOut { outcome.why = "no answer in 10 s"; c.cancel() }
    c.stateUpdateHandler = nil
    guard outcome.ok else { print("  \(outcome.why)"); return nil }
    let fp = inbox.peer.map { String(Base64URL.encode($0).prefix(10)) } ?? "?"
    print("  tls alpn \(RemoteTLS.negotiatedALPN(c) ?? "none"), the Mac \(fp)…\(pin != nil ? " (pinned)" : "")")
    pump(c, inbox)
    return c
}

/// The next whole message before `deadline`; nil at the end or the deadline.
func read(_ inbox: Inbox, until deadline: Date) -> (kind: UInt8, header: StreamHeader, payload: Data)? {
    while true {
        if let m = inbox.take() { return m }
        if inbox.isClosed { return nil }
        let left = deadline.timeIntervalSinceNow
        if left <= 0 { return nil }
        _ = inbox.arrived.wait(timeout: .now() + left)
    }
}

func send(_ c: NWConnection, _ kind: StreamMessageKind, _ payload: Data) {
    c.send(content: StreamMessage(kind: kind, timestamp: Date().timeIntervalSince1970, isKeyframe: false, payload: payload).serialized(),
           completion: .contentProcessed { _ in })
}

let sorted: JSONEncoder = { let e = JSONEncoder(); e.outputFormatting = [.sortedKeys]; return e }()

// MARK: Pairing

if let (method, text) = pairing {
    let inbox = Inbox()
    guard let c = connect(alpn: RemoteTLS.pairingALPN, pin: nil, inbox: inbox), let fpMac = inbox.peer else {
        print("PAIR FAIL: no TLS"); exit(1)
    }
    // Never printed: what was typed, and K.
    let typed: PasswordPairing.Typed = method == PairRequest.oneTime
        ? .oneTime(PasswordPairing.fold(text)) : .password(text.precomposedStringWithCanonicalMapping)
    let t0 = Date()
    guard let k = PasswordPairing.key(typed, macFingerprint: fpMac) else { print("PAIR FAIL: nothing typed"); exit(1) }
    print("  \(method) key derived in \(Int(Date().timeIntervalSince(t0) * 1000)) ms")
    let proof = PairingProof.deviceProof(key: k, deviceFingerprint: me.fingerprint, macFingerprint: fpMac,
                                         generation: PasswordPairing.generation)
    send(c, .pairRequest, Wire.encode(PairRequest(method: method, proof: Base64URL.encode(proof), name: device, model: "pwclient")))
    guard let m = read(inbox, until: Date().addingTimeInterval(15)), m.header.kind == .pairResult,
          let r = Wire.decode(PairResult.self, from: m.payload) else {
        c.cancel(); print("PAIR FAIL: no kind 20"); exit(1)
    }
    c.cancel()
    print("  pairResult: \(String(decoding: (try? sorted.encode(r)) ?? Data(), as: UTF8.self))")
    guard r.ok else { print("PAIR FAIL: \(r.reason ?? "?")"); exit(1) }
    guard let proofM = r.proof.flatMap(Base64URL.decode),
          PairingProof.isValidMacProof(proofM, key: k, macFingerprint: fpMac, deviceFingerprint: me.fingerprint,
                                       generation: PasswordPairing.generation) else { print("PAIR FAIL: proof_M does not check"); exit(1) }
    guard r.macID == MacID.make(fingerprint: fpMac) else { print("PAIR FAIL: macID is not the Mac's key"); exit(1) }
    writePrivate(fpMac, to: macFile)
    print("PAIR ok: \(r.name ?? "?") (\(r.macID ?? "?"))\(r.access == PairResult.guest ? " as a guest" : ""), proof_M checked, pin saved")
}

// MARK: The session

guard seconds > 0 else { exit(0) }
guard let pin = try? Data(contentsOf: macFile) else { print("SESSION FAIL: no Mac saved in \(dir.path)"); exit(1) }
let inbox = Inbox()
guard let c = connect(alpn: RemoteTLS.sessionALPN, pin: pin, inbox: inbox) else { print("SESSION refused"); exit(1) }
send(c, .selectSource, Wire.encode(source))
let start = Date(), end = start.addingTimeInterval(seconds)
func at() -> String { String(format: "%.2f", Date().timeIntervalSince(start)) }
var kinds: [UInt8: Int] = [:]
var nextPing = start
var token = 0
var pending = changes
var pendingWanted = wanted
while Date() < end {
    let now = Date()
    if now >= nextPing {
        var clock = now.timeIntervalSince1970.bitPattern.bigEndian
        send(c, .ping, Data(bytes: &clock, count: 8))
        nextPing = nextPing.addingTimeInterval(0.25)
    }
    if let first = pending.first, now.timeIntervalSince(start) >= first.at {
        pending.removeFirst()
        token += 1
        var change = first.change
        change.token = token
        send(c, .changeSettings, Wire.encode(change))
        print("  kind 17 at \(at()): \(String(decoding: (try? sorted.encode(change)) ?? Data(), as: UTF8.self))")
        continue
    }
    if let first = pendingWanted.first, now.timeIntervalSince(start) >= first {
        pendingWanted.removeFirst()
        send(c, .pairingWanted, Data())
        print("  kind 21 at \(at())")
        continue
    }
    var wake = min(end, nextPing)
    if let first = pending.first { wake = min(wake, start.addingTimeInterval(first.at)) }
    if let first = pendingWanted.first { wake = min(wake, start.addingTimeInterval(first)) }
    guard let m = read(inbox, until: wake) else {
        if inbox.isClosed { break }
        continue
    }
    kinds[m.kind, default: 0] += 1
    switch m.header.kind {
    case .macInfo:
        if let s = Wire.decode(SignedMacInfo.self, from: m.payload), let info = Data(base64Encoded: s.info) {
            let verified = s.verified().map { $0.fingerprint == pin } ?? false
            print("  macInfo at \(at()): verified=\(verified ? 1 : 0) \(String(decoding: info, as: UTF8.self))")
        }
    case .hostSettings:
        if let st = Wire.decode(HostSettingsState.self, from: m.payload) {
            let answering = st.answering.map { " (answering \($0))" } ?? ""
            print("  hostSettings at \(at())\(answering): bitrate=\(st.settings.bitrate)")
        }
    case .goodbye:
        print("  goodbye at \(at()): \(String(decoding: m.payload, as: UTF8.self))")
    default:
        break
    }
}
let closed = inbox.isClosed
c.cancel()
let counts = kinds.sorted { $0.key < $1.key }.map { "\($0.key):\($0.value)" }.joined(separator: " ")
print("SESSION \(at()) s: kinds \(counts.isEmpty ? "none" : counts)\(closed ? " (closed by the Mac)" : "")")
