import CryptoKit
import Foundation

// Golden vectors for AndroidClient's :protocol tests. Compiled with Sources/StreamProtocol as one
// module (generate.sh), so every encoding here is the real one. Byte strings are lower-case hex; a
// JSON payload is kept as the exact string Swift wrote (its key order is Swift's, not stable).

let outDir = URL(fileURLWithPath: CommandLine.arguments[1], isDirectory: true)

func hex(_ d: Data) -> String { d.map { String(format: "%02x", $0) }.joined() }
func seq(_ count: Int, from start: Int) -> Data { Data((0..<count).map { UInt8((start + $0) & 0xFF) }) }
func json<T: Encodable>(_ value: T) -> String { String(data: Wire.encode(value), encoding: .utf8)! }
func write(_ name: String, _ object: Any) {
    let data = try! JSONSerialization.data(withJSONObject: object, options: [.prettyPrinted, .sortedKeys, .withoutEscapingSlashes])
    try! data.write(to: outDir.appendingPathComponent(name))
}

// MARK: constants.json

let kinds: [(String, StreamMessageKind)] = [
    ("parameterSets", .parameterSets), ("frame", .frame), ("windowList", .windowList), ("thumbnail", .thumbnail),
    ("appIcon", .appIcon), ("appList", .appList), ("selectSource", .selectSource), ("launchApp", .launchApp),
    ("input", .input), ("viewport", .viewport), ("ping", .ping), ("pong", .pong), ("clientStats", .clientStats),
    ("tick", .tick), ("cursorShape", .cursorShape), ("windowCommand", .windowCommand), ("hostSettings", .hostSettings),
    ("changeSettings", .changeSettings), ("macInfo", .macInfo), ("pairRequest", .pairRequest), ("pairResult", .pairResult),
    ("pairingWanted", .pairingWanted), ("goodbye", .goodbye), ("hello", .hello), ("macMenu", .macMenu),
    ("pressMenuItem", .pressMenuItem), ("macPointer", .macPointer), ("fetchMenu", .fetchMenu), ("gesture", .gesture),
    ("clipboard", .clipboard),
]
var kindMap: [String: Int] = [:]
for (name, kind) in kinds { kindMap[name] = Int(kind.rawValue) }
write("constants.json", [
    "kinds": kindMap,
    "presets": QualityPreset.allCases.map { ["bitrate": $0.rawValue, "name": $0.name] },
    "choices": ["maxFPS": SettingsChoices.maxFPS, "captureScale": SettingsChoices.captureScale, "bitrate": SettingsChoices.bitrate],
    "pairRequestVersion": PairRequest.version,
    "sessionALPN": RemoteTLS.sessionALPN,
    "pairingALPN": RemoteTLS.pairingALPN,
    "serverName": RemoteTLS.serverName,
    "dialTimeout": RemoteTLS.dialTimeout,
    "protocol": SillProtocol.current,
    "caps": ["client": StreamMessage.maxClientPayload, "pairing": StreamMessage.maxPairingPayload,
             "frame": StreamMessage.maxFramePayload, "otherHost": StreamMessage.maxOtherHostPayload],
    "pairingRounds": Int(PairingProof.rounds),
])

// MARK: wire.json

var headers: [[String: Any]] = []
for (i, (name, kind)) in kinds.enumerated() {
    let payload = seq(i % 5, from: i)
    let ts = 1_760_000_000.0 + Double(i) * 0.125
    let key = i % 3 == 0
    let bytes = StreamMessage(kind: kind, timestamp: ts, isKeyframe: key, payload: payload).serialized()
    headers.append(["name": name, "kind": Int(kind.rawValue), "timestampBits": String(ts.bitPattern, radix: 16),
                    "isKeyframe": key, "payloadHex": hex(payload), "bytesHex": hex(bytes)])
}
var unknown = Data([200])
unknown.append(contentsOf: withUnsafeBytes(of: (1.5).bitPattern.bigEndian) { Data($0) })
unknown.append(contentsOf: [0, 0, 0, 0, 3])
let parsedUnknown = StreamMessage.parseHeader(unknown)!
let sets = ParameterSets(nalUnitHeaderLength: 4, sets: [seq(24, from: 0x40), seq(40, from: 0x42), seq(7, from: 0x44)])
let thumbJPEG = Data([0xFF, 0xD8, 0xFF, 0xE0, 1, 2])
let iconPNG = Data([0x89, 0x50, 0x4E, 0x47, 9])
let cursorPNG = Data([0x89, 0x50, 0x4E, 0x47, 1])
write("wire.json", [
    "headers": headers,
    "unknownHeader": ["bytesHex": hex(unknown), "kindIsUnknown": parsedUnknown.kind == .unknown,
                      "payloadLength": parsedUnknown.payloadLength],
    "parameterSets": ["nalLength": 4, "setsHex": sets.sets.map(hex), "encodedHex": hex(sets.encoded())],
    "thumbnail": ["windowID": 4_000_000_000, "jpegHex": hex(thumbJPEG),
                  "encodedHex": hex(ImageBlob.encodeThumbnail(windowID: 4_000_000_000, jpeg: thumbJPEG))],
    "icon": ["bundleID": "com.apple.TextEdit", "pngHex": hex(iconPNG),
             "encodedHex": hex(ImageBlob.encodeIcon(bundleID: "com.apple.TextEdit", png: iconPNG))],
    "cursor": ["hotspotX": 3.5, "hotspotY": 4, "width": 17, "height": 23, "pngHex": hex(cursorPNG),
               "encodedHex": hex(CursorShapeBlob.encode(hotspot: CGPoint(x: 3.5, y: 4), size: CGSize(width: 17, height: 23), png: cursorPNG))],
])

// MARK: json.json

var cases: [[String: String]] = []
func add<T: Encodable>(_ name: String, _ value: T) { cases.append(["name": name, "json": json(value)]) }
add("InputEvent.pointer.move", InputEvent.pointer(.move, x: 0.5, y: 0.25))
add("InputEvent.pointer.leftDown", InputEvent.pointer(.leftDown, x: 0, y: 1))
add("InputEvent.pointer.leftUp", InputEvent.pointer(.leftUp, x: 0.125, y: 0.75))
add("InputEvent.pointer.rightDown", InputEvent.pointer(.rightDown, x: 0.3, y: 0.6))
add("InputEvent.pointer.rightUp", InputEvent.pointer(.rightUp, x: 0.3, y: 0.6))
add("InputEvent.scroll", InputEvent.scroll(x: 0.5, y: 0.5, dx: 0, dy: -0.125))
add("InputEvent.text", InputEvent.text("a/b\n\u{8}é"))
add("InputEvent.scrollGesture.began", InputEvent.scrollGesture(.began, x: 0.1, y: 0.2))
add("InputEvent.scrollGesture.ended", InputEvent.scrollGesture(.ended, x: 0.1, y: 0.2))
add("InputEvent.scrollGesture.momentumBegan", InputEvent.scrollGesture(.momentumBegan, x: 0.1, y: 0.2))
add("InputEvent.scrollGesture.momentumEnded", InputEvent.scrollGesture(.momentumEnded, x: 0.1, y: 0.2))
add("InputEvent.key.down", InputEvent.key(hidUsage: 4, down: true, modifiers: 1 << 20))
add("InputEvent.key.up", InputEvent.key(hidUsage: 41, down: false, modifiers: 0))
add("StreamSource.none", StreamSource.none)
add("StreamSource.desktop", StreamSource.desktop)
add("StreamSource.window", StreamSource.window(42))
add("StreamSource.windowMax", StreamSource.window(UInt32.max))
add("WindowList.full", WindowList(macName: "Mac mini",
    windows: [WindowInfo(id: 7, title: "Notes — Shopping", appName: "Notes", bundleID: "com.apple.Notes", width: 900, height: 600)],
    active: .window(7), launchID: "L1", hostVersion: "0.5.1", protocol: 1, gestures: 1, clipboard: 1))
add("WindowList.minimal", WindowList(macName: "Mac", windows: [], active: .none))
add("AppInfo.list", [AppInfo(name: "TextEdit", bundleID: "com.apple.TextEdit")])
add("LaunchApp", LaunchApp(bundleID: "com.apple.TextEdit"))
add("WindowCommand.close", WindowCommand(id: 7, action: .close))
add("WindowCommand.minimize", WindowCommand(id: 7, action: .minimize))
add("WindowCommand.fullScreen", WindowCommand(id: 7, action: .fullScreen))
add("Viewport.noScale", Viewport(width: 377, height: 235.5, scale: nil, fps: 120))
add("Viewport.full", Viewport(width: 1000, height: 600, scale: 1.25, localCursor: true, fps: 60))
add("ClientStats", ClientStats(fps: 60, frameAgeMs: 9, rttMs: 7, device: "Fold (SM-F956B)", frameAgeMaxMs: 20, rttMaxMs: 30))
add("Hello", Hello(appVersion: "0.1.0", build: "1", protocol: 1, device: "Fold (SM-F956B)"))
add("PairRequest.ask", PairRequest(method: "ask", proof: "", name: "Fold", model: "SM-F956B"))
add("PairRequest.code", PairRequest(method: "code", proof: "AAEC", name: "Fold", model: nil))
add("PairRequest.cancel", PairRequest(method: "cancel", proof: "", name: "Fold", model: "SM-F956B"))
add("PairResult.ok", PairResult(ok: true, proof: "cHJvb2Y", macID: "GA5CA6G8FS50QJQV", name: "Mac mini", recognitionKey: "a2V5"))
add("PairResult.shown", PairResult(ok: false, reason: "shown"))
add("PairResult.code", PairResult(ok: false, reason: "code", triesLeft: 3))
add("PairResult.busy", PairResult(ok: false, reason: "busy", retryAfter: 1.5))
add("PairResult.cable", PairResult(ok: true, macID: "GA5CA6G8FS50QJQV", name: "Mac", recognitionKey: "a2V5", method: "cable"))
add("PairResult.unknown", PairResult(ok: false, reason: "later", message: "Ask later."))
add("Goodbye.removed", Goodbye(reason: "removed"))
add("Goodbye.update", Goodbye(reason: "update", message: "Update Sill.", minimumVersion: "1.2", reconnect: false))
add("MacAddress.port", MacAddress(host: "example.org", port: 17455, kind: "internet", via: "Address name"))
add("MacInfo", MacInfo(macID: "GA5CA6G8FS50QJQV", name: "Mac mini", issuedAt: 1_760_000_000.5, remoteAccess: true,
    remotePort: 7455, internet: false, addresses: [MacAddress(host: "mac-mini.tail1234.ts.net", kind: "vpn", via: "Tailscale")]))
let settings = StreamSettings(maxFPS: 120, bitrate: 15_000_000, captureScale: 2, prioritizeSpeed: false, virtualDisplay: false, directWireless: nil, sendAudio: nil)
add("StreamSettings", settings)
add("HostSettingsState.minimal", HostSettingsState(settings: settings, persistent: true, virtualDisplayAvailable: true, softwareEncoder: false))
add("HostSettingsState.full", HostSettingsState(
    settings: StreamSettings(maxFPS: 60, bitrate: 4_000_000, captureScale: 1, prioritizeSpeed: true, virtualDisplay: true, directWireless: false, sendAudio: nil),
    persistent: false, virtualDisplayAvailable: false, virtualDisplayNote: "Needs macOS 14.", softwareEncoder: true,
    stream: RunningStream(width: 1512, height: 982, fps: 60, mbps: 4, onVirtualDisplay: true), answering: 3,
    away: AwayQuality(homeBitrate: 40_000_000, homeCaptureScale: 2, awayBitrate: 4_000_000, awayCaptureScale: 1,
                      thisConnectionAway: true, awayRunning: true),
    link: LinkReport(state: "behind", withheldPerSecond: 52, bitrate: 40_000_000, carriedKbps: 6400,
                     suggestedBitrate: 4_000_000, suggestedCaptureScale: 1)))
add("HostSettingsChange", HostSettingsChange(token: 3, bitrate: 15_000_000))
add("HostSettingsChange.all", HostSettingsChange(token: 4, maxFPS: 60, bitrate: 8_000_000, captureScale: 1, prioritizeSpeed: true, virtualDisplay: false))
add("MacPointer.inside", MacPointer(x: 0.25, y: 0.75, inside: true, seen: 12))
add("MacPointer.outside", MacPointer(inside: false, seen: 3))
add("PairRequest.password", PairRequest(method: "password", proof: "AAEC", name: "Fold", model: "SM-F956B"))
add("PairRequest.oneTime", PairRequest(method: "oneTime", proof: "AAEC", name: "Fold", model: nil))
add("PairResult.guest", PairResult(ok: true, proof: "cHJvb2Y", macID: "GA5CA6G8FS50QJQV", name: "Mac mini",
    recognitionKey: "a2V5", access: "guest"))
add("PairResult.wrongPassword", PairResult(ok: false, reason: "password", triesLeft: 4, message: "Wrong password."))
add("PairResult.paused", PairResult(ok: false, reason: "paused", retryAfter: 300, message: "Password pairing is paused."))
add("PairResult.off", PairResult(ok: false, reason: "off", message: "No password is set."))
add("Goodbye.guestEnded", Goodbye(reason: "guestEnded", message: "Mac mini ended your guest session.", reconnect: false))
add("MacInfo.form", MacInfo(macID: "GA5CA6G8FS50QJQV", name: "MacBook Pro", issuedAt: 1_760_000_001.25, remoteAccess: true,
    remotePort: 7455, internet: false, addresses: [MacAddress(host: "100.101.102.103", kind: "vpn", via: "Tailscale")], form: "laptop"))
write("json.json", cases)

// MARK: pairing.json

let generated = (0..<5).map { _ in PairingCode.generate()! }
var codeInputs = generated + ["4829 1355 7208", "482913557208", "48291355720", "4829-1355-7208",
                              "4829\u{00A0}1355\u{00A0}7208", "abcd", "", "1234567890123", "١٢٣٤٥٦٧٨٩٠١٢"]
for code in generated {
    var digits = Array(code)
    let last = digits.removeLast().wholeNumberValue!
    codeInputs.append(String(digits) + String((last + 1) % 10))
    codeInputs.append(String(code.prefix(4)) + " " + String(code.dropFirst(4).prefix(4)) + "-" + String(code.suffix(4)))
}
var codeChecks: [[String: Any]] = []
for input in codeInputs {
    switch PairingCode.check(input) {
    case .success(let code): codeChecks.append(["input": input, "result": "ok", "code": code])
    case .failure(.length): codeChecks.append(["input": input, "result": "length"])
    case .failure(.typo): codeChecks.append(["input": input, "result": "typo"])
    }
}
let base64Inputs = (0...7).map { seq($0, from: 250) } + [Data([0xFB, 0xFF, 0xBF])]
let base64Rejects = ["abc=", "ab+c", "ab/c", "a", "ab c", "AB==", "Zh", "Zm9", "Zm9v!"]
var spki: [[String: Any]] = []
for _ in 0..<3 {
    let key = RemoteKey.generate()!
    let point = RemoteKey.publicPoint(key)!
    let fp = SPKI.fingerprint(point: point)
    spki.append(["pointHex": hex(point), "derHex": hex(SPKI.der(point: point)), "fingerprintHex": hex(fp),
                 "macID": MacID.make(fingerprint: fp), "shortName": RemoteIdentity.shortName(fp)])
}
let macFP = seq(32, from: 0x10)
let devFP = seq(32, from: 0x60)
let codeKey = PairingProof.codeKey(code: generated[0], macFingerprint: macFP)!
let secret = seq(16, from: 0xA0)
let qrKey = PairingProof.qrKey(secret: secret)
let recognitionKey = seq(32, from: 0x30)
let otherRecognitionKey = seq(32, from: 0x31)
let tagA = RecognitionTag.make(recognitionKey: recognitionKey, nonce: seq(6, from: 1))!
let tagB = RecognitionTag.make(recognitionKey: recognitionKey, nonce: seq(6, from: 0xF0))!
let tagMatches: [(String, Data)] = [(tagA, recognitionKey), (tagB, recognitionKey), (tagA, otherRecognitionKey),
                                    ("AAAAAAAAAAAAAAAA", recognitionKey), ("short", recognitionKey), (tagA + "A", recognitionKey)]
let doors: [[String: String]] = [["p": "1"], ["p": "0"], [:], ["P": "0"], ["p": ""], ["p": "yes"], ["p": "1", "P": "0"], ["r": "abc"]]
func doorName(_ d: HomeDoorTXT.Door) -> String {
    switch d { case .plain: return "plain"; case .pairingRequired: return "pairingRequired"; case .open: return "open" }
}
write("pairing.json", [
    "dammTable": PairingCode.table,
    "codeChecks": codeChecks,
    "checkDigits": generated.map { ["digits": String($0.prefix(11)), "check": PairingCode.checkDigit(Array($0.prefix(11)).compactMap { $0.wholeNumberValue })] },
    "grouped": generated.map { ["code": $0, "grouped": PairingCode.grouped($0)] },
    "base64url": base64Inputs.map { ["hex": hex($0), "text": Base64URL.encode($0)] },
    "base64urlDecodes": base64Rejects.map { ["text": $0, "decodesTo": Base64URL.decode($0).map(hex) as Any? ?? NSNull()] },
    "spki": spki,
    "macIDs": [seq(32, from: 0), Data(repeating: 0xFF, count: 32), seq(32, from: 0x80)].map { ["fingerprintHex": hex($0), "macID": MacID.make(fingerprint: $0)] },
    "proofs": [
        "macFingerprintHex": hex(macFP), "deviceFingerprintHex": hex(devFP),
        "code": generated[0], "codeKeyHex": hex(codeKey.withUnsafeBytes { Data($0) }),
        "codeDeviceProofHex": hex(PairingProof.deviceProof(key: codeKey, deviceFingerprint: devFP, macFingerprint: macFP)),
        "codeMacProofHex": hex(PairingProof.macProof(key: codeKey, macFingerprint: macFP, deviceFingerprint: devFP)),
        "secretHex": hex(secret),
        "qrDeviceProofHex": hex(PairingProof.deviceProof(key: qrKey, deviceFingerprint: devFP, macFingerprint: macFP)),
        "qrMacProofHex": hex(PairingProof.macProof(key: qrKey, macFingerprint: macFP, deviceFingerprint: devFP)),
    ],
    "recognition": [
        "keyHex": hex(recognitionKey),
        "made": [["nonceHex": hex(seq(6, from: 1)), "tag": tagA], ["nonceHex": hex(seq(6, from: 0xF0)), "tag": tagB]],
        "matches": tagMatches.map { ["tag": $0.0, "keyHex": hex($0.1), "matches": RecognitionTag.matches($0.0, recognitionKey: $0.1)] },
    ],
    "doors": doors.map { ["txt": $0, "door": doorName(HomeDoorTXT.door($0))] },
    "passwordTxt": ([["w": "1"], ["W": "1"], ["w": "0"], [:], ["w": ""], ["w": "1", "W": "0"], ["w": "yes"], ["p": "1"]] as [[String: String]])
        .map { ["txt": $0, "takesPassword": PasswordTXT.takesPassword($0)] },
])

// MARK: links.json

let linkFP = seq(32, from: 0x20)
let linkSecret = seq(16, from: 0x90)
let linkMacID = MacID.make(fingerprint: linkFP)
func q(_ items: [(String, String)]) -> String { "sill://pair?" + items.map { "\($0.0)=\(PairLink.escape($0.1))" }.joined(separator: "&") }
let base: [(String, String)] = [("v", "1"), ("m", linkMacID), ("k", Base64URL.encode(linkFP)), ("s", Base64URL.encode(linkSecret)),
                                ("n", "Tom & Jerry’s Mac"), ("p", "7455"), ("a", "mac-mini.tail1234.ts.net"),
                                ("a", "100.101.102.103"), ("a", "[fd7a:115c:a1e0::1234]:17455")]
func replacing(_ key: String, _ value: String?) -> [(String, String)] {
    var items = base.filter { $0.0 != key }
    if let value { items.append((key, value)) }
    return items
}
let linkInputs: [String] = [
    q(base),
    "  " + q(base) + "\n",
    q(base).replacingOccurrences(of: "sill://pair", with: "SILL://PAIR"),
    q(base).replacingOccurrences(of: "sill://pair?", with: "sill://pair/?"),
    q(base).replacingOccurrences(of: "sill://pair?", with: "sill://pair/x?"),
    q(base) + "#frag",
    q(base).replacingOccurrences(of: "sill://pair", with: "sill://user@pair:80"),
    "https://example.com/?v=1",
    "sill://pair",
    "sill://pair?",
    "sill:pair?v=1",
    q(replacing("v", "2")),
    q(replacing("v", nil)),
    q(replacing("m", nil)),
    q(replacing("m", "short")),
    q(replacing("m", MacID.make(fingerprint: seq(32, from: 0x21)))),
    q(replacing("k", Base64URL.encode(seq(31, from: 0)))),
    q(replacing("s", Base64URL.encode(seq(15, from: 0)))),
    q(replacing("p", "0")),
    q(replacing("p", "70000")),
    q(replacing("p", "abc")),
    q(replacing("p", "007455")),
    q(base + [("m", linkMacID)]),
    q(base + [("a", "1.2.3")]),
    q(replacing("n", nil)),
    q(replacing("n", "Line\nbreak\u{202E}Mac")),
    q(base + [("a", "a.example"), ("a", "b.example"), ("a", "c.example")]),
    q(base + [("x", "ignored")]),
    q(replacing("n", "a+b c")),
    q(base) + "&n=second",
    "sill://pair?v=1&m=\(linkMacID)&k=\(Base64URL.encode(linkFP))&s=\(Base64URL.encode(linkSecret))&p=7455&n=a%ZZ b",
    "sill://pair?v&m=\(linkMacID)",
]
func linkFailure(_ f: PairLink.Failure) -> String {
    switch f {
    case .notALink: return "notALink"
    case .version: return "version"
    case .field(let k): return "field:\(k)"
    case .macIDMismatch: return "macIDMismatch"
    case .address(let a): return "address:\(a)"
    }
}
var linkCases: [[String: Any]] = []
for input in linkInputs {
    switch PairLink.parse(input) {
    case .success(let l):
        linkCases.append(["input": input, "ok": ["macID": l.macID, "fingerprintHex": hex(l.fingerprint), "secretHex": hex(l.secret),
                                                 "name": l.name, "port": l.port, "addresses": l.addresses.map(\.text), "url": l.url]])
    case .failure(let f):
        linkCases.append(["input": input, "failure": linkFailure(f)])
    }
}
write("links.json", linkCases)

// MARK: addresses.json

let name253 = [String(repeating: "a", count: 63), String(repeating: "b", count: 63), String(repeating: "c", count: 63), String(repeating: "d", count: 61)].joined(separator: ".")
let name254 = name253 + "d"
let addressInputs: [String] = [
    "100.101.102.103", " 100.1.1.1 ", "100.1", "1.2.3", "0x64.0x65.1.2", "0x1", "0X1A.2", "1.0x2", "0x", "0xg.com",
    "0xffffffff", "01.2.3.4", "1.2.3.04", "256.1.1.1", "0.0.0.0", "1.2.3.4.", "999", "123.456", "1..2",
    "1.2.3.4:7455", "1.2.3.4:0", "1.2.3.4:65536", "1.2.3.4:", "1.2.3.4:07455", "1.2.3.4:abc",
    "mac-mini.tail1234.ts.net", "Mac-Mini.Local.", "localhost", "localhost:7455", "-bad.com", "bad-.com", "a_b.com",
    "a..b", ".com", "a.123", "1e3.example", String(repeating: "a", count: 63) + ".com", String(repeating: "a", count: 64) + ".com",
    name253, name254, "café.com",
    "fd7a:115c:a1e0::1234", "FD7A:115C:A1E0:0:0:0:0:1234", "[fd7a::1]:7455", "[fd7a::1]", "fd7a::1:7455", "[fd7a::1]x",
    "[fd7a::1", "[1.2.3.4]", "fe80::1%en0", "::ffff:10.0.0.1", "::1", "::", "1:2:3:4:5:6:7:8", "1:0:0:2:0:0:0:3",
    "2001:db8:0:0:1:0:0:1", "2001:db8::1:0:0:1", "::1.2.3.4", "::0.0.0.2", "1:2:3:4:5:6:1.2.3.4", "1:2:3:4:5:6:7:8:9",
    "1::2::3", "gggg::1", "12345::1", "1:", ":1", "1::", "::01.2.3.4", "[::ffff:1.2.3.4]:80",
    "sill://pair?v=1", "SILL:x", "a b", "", "   ", "a\tb", "host\u{7F}", "a\u{00A0}b",
]
func addressFailure(_ f: AddressParser.Failure) -> String {
    switch f {
    case .empty: return "empty"
    case .malformed: return "malformed"
    case .zone: return "zone"
    case .ipv4: return "ipv4"
    case .ipv6: return "ipv6"
    case .name: return "name"
    case .port: return "port"
    case .pairingLink: return "pairingLink"
    }
}
var addressCases: [[String: Any]] = []
for input in addressInputs {
    switch AddressParser.parse(input) {
    case .success(let a):
        addressCases.append(["input": input, "ok": ["host": a.host, "port": a.port.map { $0 as Any } ?? NSNull(), "kind": a.kind.rawValue, "text": a.text]])
    case .failure(let f):
        addressCases.append(["input": input, "failure": addressFailure(f)])
    }
}
write("addresses.json", addressCases)

// MARK: safetext.json

let safeInputs = ["  iPad\n\tPro  ", "a\u{202E}b", "x\u{200B}y", "A\u{00A0}B\u{3000}C", String(repeating: "a", count: 70),
                  String(repeating: "é", count: 70), "\u{1}\u{7F}", "Noah’s iPad", "e\u{301}" + String(repeating: "x", count: 63),
                  String(repeating: "ab ", count: 30), "line\u{2028}sep\u{85}x", "\u{E000}private", ""]
write("safetext.json", safeInputs.map { ["input": $0, "label": SafeText.label($0), "label300": SafeText.label($0, limit: 300),
                                          "label9": SafeText.label($0, limit: 9)] })

// MARK: macinfo.json

let macKey = RemoteKey.generate()!
let macKeyFP = SPKI.fingerprint(of: macKey)!
let info = MacInfo(macID: MacID.make(fingerprint: macKeyFP), name: "Mac mini", issuedAt: 1_760_000_000.5, remoteAccess: true,
                   remotePort: 7455, internet: false,
                   addresses: [MacAddress(host: "mac-mini.tail1234.ts.net", kind: "vpn", via: "Tailscale"),
                               MacAddress(host: "100.101.102.103", kind: "vpn", via: "Tailscale")])
let signed = SignedMacInfo.signing(info, with: macKey)!
var tampered = signed
var sigBytes = Data(base64Encoded: signed.sig)!
sigBytes[sigBytes.count - 1] ^= 1
tampered.sig = sigBytes.base64EncodedString()
var wrongID = info
wrongID.macID = "0000000000000000"
var shortKey = signed
shortKey.key = seq(64, from: 4).base64EncodedString()
var otherInfo = signed
otherInfo.info = Data("{\"v\":1}".utf8).base64EncodedString()
func verdict(_ name: String, _ s: SignedMacInfo) -> [String: Any] {
    var out: [String: Any] = ["name": name, "json": json(s)]
    if let v = s.verified() {
        out["verified"] = true
        out["macID"] = v.info.macID
        out["fingerprintHex"] = hex(v.fingerprint)
        out["infoName"] = v.info.name
        out["addresses"] = v.info.addresses.count
    } else {
        out["verified"] = false
    }
    return out
}
write("macinfo.json", [verdict("valid", signed), verdict("tamperedSignature", tampered),
                       verdict("wrongMacID", SignedMacInfo.signing(wrongID, with: macKey)!),
                       verdict("shortKey", shortKey), verdict("otherInfo", otherInfo)])

// MARK: password.json

let typedInputs = ["", "   ", "\t\n", "k7m2-x9pq", "K7M2 X9PQ", "K7M2\u{2011}X9PQ", "k7m2\u{00A0}x9pq", "K7M2\u{2212}X9PQ",
                   "K7M2X9PQ1", "K7M2X9P0", "K7M2X9PI", "Harbor-Lamp-7-Quiet", "  Harbor Lamp 7 Quiet  ",
                   "Mật khẩu 7 Bến Nghé!", "Ma\u{0323}\u{0302}t kha\u{0302}\u{0309}u 7 Be\u{0302}\u{0301}n Nghe\u{0301}!",
                   "\u{FF21}\u{FF22}\u{FF23}\u{FF24}\u{FF12}\u{FF13}\u{FF14}\u{FF15}", "k7m2\u{2013}x9pq\u{2014}",
                   "K7M2 \u{0301}X9PQ", "K7M2 \u{200D}X9PQ", " \u{0301}", "k\u{1F3FB}7M2X9PQ", "-\u{200D}", "K7M2-\u{200D}X9PQ"]
func typedJSON(_ t: PasswordPairing.Typed) -> [String: Any] {
    switch t {
    case .empty: return ["kind": "empty"]
    case .password(let p): return ["kind": "password", "value": p]
    case .oneTime(let o): return ["kind": "oneTime", "value": o]
    }
}
let keyedInputs = ["k7m2-x9pq", "Harbor-Lamp-7-Quiet", "Mật khẩu 7 Bến Nghé!",
                   "Ma\u{0323}\u{0302}t kha\u{0302}\u{0309}u 7 Be\u{0302}\u{0301}n Nghe\u{0301}!",
                   "😀😀pw", "Harbor-Lamp-7-Quiet-Harbor-Lamp-7-Quiet-Harbor-Lamp-7-Quiet-Mật khẩu-Bến Nghé-0123456789"]
var keyed: [[String: Any]] = []
for input in keyedInputs {
    let typed = PasswordPairing.classify(input)
    let method = typed.method!
    let k = PasswordPairing.key(typed, macFingerprint: macFP)!
    let gen = PairingProof.generation(forMethod: method)
    keyed.append(["input": input, "method": method, "keyHex": hex(k.withUnsafeBytes { Data($0) }),
                  "deviceProofHex": hex(PairingProof.deviceProof(key: k, deviceFingerprint: devFP, macFingerprint: macFP, generation: gen)),
                  "macProofHex": hex(PairingProof.macProof(key: k, macFingerprint: macFP, deviceFingerprint: devFP, generation: gen))])
}
write("password.json", [
    "alphabet": PasswordPairing.oneTimeAlphabet, "length": PasswordPairing.oneTimeLength, "generation": PasswordPairing.generation,
    "classify": typedInputs.map { ["input": $0, "typed": typedJSON(PasswordPairing.classify($0)), "folded": PasswordPairing.fold($0)] },
    "macFingerprintHex": hex(macFP), "deviceFingerprintHex": hex(devFP),
    "keys": keyed,
    "generations": Dictionary(uniqueKeysWithValues: ["password", "oneTime", "code", "qr", "ask", "cancel"].map { ($0, PairingProof.generation(forMethod: $0)) }),
    "display": ["K7M2X9PQ": PasswordPairing.display("K7M2X9PQ"), "ABC": PasswordPairing.display("ABC")],
])
