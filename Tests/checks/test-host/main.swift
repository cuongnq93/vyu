import Foundation
import Security

// Checks AppIdentity (Sources/VyuMenuBar/AppIdentity.swift): which launches are Vyu.app itself, and
// so take no test hook, and which are the bare VyuMenuBar binary (the security scan of 2026-10-18,
// finding 1; fixed 2026-10-29). With IdentityStorePlan, what that means for the finding's own path:
// the test directory's trust list (VYU_TEST_REMOTE_DIR) read by a renamed copy of Vyu.app.
//
// 1. The rule: Vyu.app as built, released and copied in every way the scan and the fix found
//    (renamed Vyu.bin, flat, through a hard link or a symlink, re-signed), the bare binary as
//    `swift build` makes it on Apple silicon and on Intel, near misses, then every combination of the
//    four facts against an oracle written apart from the rule.
// 2. The note line Vyu.app prints from a folder that is not a .app.
// 3. The reader, run for real: this check's own binary is what .build/release/VyuMenuBar is (linker
//    signed ad hoc, no Info.plist), and copies of it are made here as the scan's attacker would make
//    copies of Vyu.app: signed again as Vyu, in a Vyu.bin bundle that says it is Vyu, started
//    through a hard link and a symlink to a bundle's executable, and replaced on disk after it started
//    (the kernel's identifier stands). Each copy is started with --facts under sandbox-exec with the
//    network denied, reads its own facts and prints them; nothing else runs. The signature reader
//    also reads files: an Apple app (a certificate), this binary (ad hoc), an unsigned copy; and its
//    mapping, pure, every answer (the two that fail closed, which no file here gives, among them).
//
// `--facts` and `--facts-wait` are the copies' modes: print this process's facts on one line (after a
// line on stdin, for --facts-wait) and exit.

func factsLine(_ f: AppIdentity.Facts) -> String {
    [f.signingIdentifier ?? "-", "\(f.signature)", f.bundleIdentifier ?? "-", f.bundlePath,
     AppIdentity.isVyuApp(f) ? "vyu" : "test"].joined(separator: "\t")
}
if CommandLine.arguments.contains("--facts-wait") {
    print("ready"); fflush(stdout)
    _ = readLine()
    print(factsLine(.current())); exit(0)
}
if CommandLine.arguments.contains("--facts") { print(factsLine(.current())); exit(0) }

var failures = 0, passed = 0
func check(_ desc: String, _ ok: Bool, _ detail: @autoclosure () -> String = "") {
    if ok { passed += 1; return }
    failures += 1
    let d = detail()
    print("FAIL: \(desc)\(d.isEmpty ? "" : ": \(d)")")
}

typealias F = AppIdentity.Facts
let vyu = "io.github.cuongnq93.vyu.mac"
let build = "/Users/x/vyu/.build/arm64-apple-macosx/release"
func facts(_ id: String?, _ sig: AppIdentity.Signature, _ bundle: String?, _ path: String) -> F {
    F(signingIdentifier: id, signature: sig, bundleIdentifier: bundle, bundlePath: path)
}

// MARK: 1. The rule

// The bundle identifier make-app.sh puts in Vyu.app (run.sh and the mutants run from the repository).
let packaged = (NSDictionary(contentsOfFile: "Packaging/Info.plist")?["CFBundleIdentifier"] as? String) ?? "unread"
check("Vyu's identifier is Packaging/Info.plist's", AppIdentity.vyu == packaged && packaged == vyu, packaged)
let cases: [(String, F, Bool)] = [
    // The bare binary: the one test host.
    ("the bare binary as swift build makes it (Apple silicon: the linker's ad hoc signature)",
     facts("VyuMenuBar", .adHoc, nil, build), false),
    ("the bare binary on Intel (x86_64: no signature)",
     facts(nil, .unsigned, nil, "/Users/x/vyu/.build/x86_64-apple-macosx/release"), false),
    ("the bare binary built by Xcode (Sign to Run Locally)",
     facts("VyuMenuBar", .adHoc, nil, "/Users/x/Library/Developer/Xcode/DerivedData/Vyu-abc/Build/Products/Release"), false),
    // Vyu.app where it belongs.
    ("Vyu.app as make-app.sh builds it (Apple Development)", facts(vyu, .certificate, vyu, "/Applications/Vyu.app"), true),
    ("Vyu.app's Developer ID release", facts(vyu, .certificate, vyu, "/Applications/Vyu.app"), true),
    ("Vyu.app signed ad hoc (no Apple Development identity; CI's verify job)", facts(vyu, .adHoc, vyu, "/Users/x/vyu/.build/Vyu.app"), true),
    // The scan's copy, and the other ways to start Vyu.app's code where the folder says nothing.
    ("the scan's copy: Vyu.app renamed Vyu.bin", facts(vyu, .certificate, vyu, "/Users/x/x/Vyu.bin"), true),
    ("Vyu.app's executable through a symlink (Foundation finds no bundle around it)", facts(vyu, .certificate, nil, "/tmp/x"), true),
    ("Vyu.app's executable through a hard link", facts(vyu, .certificate, nil, "/tmp/x"), true),
    ("a flat copy of Vyu.app's executable", facts(vyu, .certificate, nil, "/Users/x/x"), true),
    ("Vyu.app copied without its Info.plist", facts(vyu, .certificate, nil, "/Users/x/x/Vyu.bin"), true),
    ("Vyu.app copied to a folder with no extension", facts(vyu, .certificate, vyu, "/Users/x/x/Vyu"), true),
    ("an ad hoc Vyu.app renamed (its grants are its cdhash, which a copy keeps)", facts(vyu, .adHoc, vyu, "/tmp/Vyu.bin"), true),
    ("an ad hoc Vyu.app's executable through a link", facts(vyu, .adHoc, nil, "/tmp"), true),
    ("Vyu's code signed again under another identifier, in its renamed bundle (its bundle still says Vyu)",
     facts("other", .adHoc, vyu, "/tmp/Vyu.bin"), true),
    ("Vyu's code signed again ad hoc under another identifier, alone (no grant left, nothing says Vyu)",
     facts("other", .adHoc, nil, "/tmp"), false),
    // The bare binary where Vyu.app's facts are.
    ("the bare binary in a bundle that says it is Vyu (Vyu's Info.plist)", facts("VyuMenuBar", .adHoc, vyu, "/tmp/Vyu.bin"), true),
    ("the bare binary in a .app of another ID (the rule before 2026-10-29)", facts("VyuMenuBar", .adHoc, "io.github.cuongnq93.vyu.test", "/tmp/Test.app"), true),
    ("the bare binary in a bundle of another ID that is not a .app", facts("VyuMenuBar", .adHoc, "io.github.cuongnq93.vyu.test", "/tmp/Test.bin"), false),
    ("the bare binary signed with a certificate (a developer's own)", facts("VyuMenuBar", .certificate, nil, build), true),
    ("the bare binary on Intel in a .app (the rule before)", facts(nil, .unsigned, "io.github.cuongnq93.vyu.test", "/tmp/Test.app"), true),
    ("a signature that could not be read", facts(nil, .unreadable, nil, build), true),
    ("an identifier that could not be read, ad hoc", facts(nil, .adHoc, nil, build), false),
    // In any case.
    ("Vyu's identifier in capitals", facts("IO.GITHUB.CUONGNQ93.VYU.MAC", .adHoc, nil, "/tmp"), true),
    ("Vyu's bundle identifier in mixed case", facts("VyuMenuBar", .adHoc, "Io.GitHub.CuongNQ93.Vyu.Mac", "/tmp/Vyu.bin"), true),
    ("a .APP folder", facts("VyuMenuBar", .adHoc, nil, "/tmp/Vyu.APP"), true),
    // Near misses.
    ("an identifier that only starts with Vyu's", facts("io.github.cuongnq93.vyu.mac.helper", .adHoc, nil, build), false),
    ("an identifier Vyu's starts with", facts("io.github.cuongnq93.vyu", .adHoc, nil, build), false),
    ("a bundle identifier that only starts with Vyu's", facts("VyuMenuBar", .adHoc, "io.github.cuongnq93.vyu.mac2", "/tmp/Vyu.bin"), false),
    ("an empty bundle identifier", facts("VyuMenuBar", .adHoc, "", "/tmp/Vyu.bin"), false),
    ("a folder named app", facts("VyuMenuBar", .adHoc, nil, "/tmp/app"), false),
    ("a .apps folder", facts("VyuMenuBar", .adHoc, nil, "/tmp/x.apps"), false),
    ("a .app folder above the binary's folder", facts("VyuMenuBar", .adHoc, nil, "/tmp/x.app/release"), false),
]
for (desc, f, want) in cases {
    check("rule: \(desc) → \(want ? "Vyu.app" : "a test host")", AppIdentity.isVyuApp(f) == want, factsLine(f))
}

// Every combination of the facts against an oracle written apart from the rule: a test host is
// unsigned or ad hoc, signed under another identifier, in no bundle that says Vyu, not in a .app.
let identifiers: [String?] = [nil, "", "VyuMenuBar", vyu, "IO.github.CUONGNQ93.VYU.mac", "io.github.cuongnq93.vyu.mac.helper", "other"]
let signatures: [AppIdentity.Signature] = [.unsigned, .adHoc, .certificate, .unreadable]
let bundles: [String?] = [nil, "", vyu, "Io.GitHub.CuongNQ93.Vyu.Mac", "io.github.cuongnq93.vyu.test", "io.github.cuongnq93.vyu.mac2"]
let paths = [build, "/Applications/Vyu.app", "/tmp/Vyu.APP", "/tmp/Vyu.bin", "/tmp/Vyu", "/tmp/x.apps", "/tmp/app", "/"]
func oracleTestHost(_ f: F) -> Bool {
    let signedAsVyu = f.signingIdentifier.map { $0.caseInsensitiveCompare(vyu) == .orderedSame } ?? false
    let bundleVyu = f.bundleIdentifier.map { $0.caseInsensitiveCompare(vyu) == .orderedSame } ?? false
    let appFolder = URL(fileURLWithPath: f.bundlePath).pathExtension.caseInsensitiveCompare("app") == .orderedSame
    let noCertificate = f.signature == .unsigned || f.signature == .adHoc
    return noCertificate && !signedAsVyu && !bundleVyu && !appFolder
}
var grid = 0, gridWrong = 0
for id in identifiers { for sig in signatures { for b in bundles { for p in paths {
    let f = facts(id, sig, b, p)
    grid += 1
    if AppIdentity.isVyuApp(f) == oracleTestHost(f) {
        gridWrong += 1
        if gridWrong <= 5 { check("grid: \(factsLine(f)) against the oracle", false) }
    }
}}}}
check("grid: \(grid) combinations agree with the oracle", gridWrong == 0, "\(gridWrong) disagree")

// The finding's path: a renamed copy started with --synthetic and VYU_TEST_REMOTE_DIR would have
// trusted a paired.json its caller wrote. Vyu.app's code never takes the test directory, whatever
// it is started with; the bare binary still does.
let trustDir = "/tmp/attacker/trust"
for (desc, f, want) in cases where want {
    for synthetic in [true, false] {
        let choice = IdentityStorePlan.choose(bundled: AppIdentity.isVyuApp(f), synthetic: synthetic,
                                              entitledAccessGroup: nil, testRemoteDir: trustDir)
        check("store: \(desc), synthetic \(synthetic): never the test directory", choice != .testDirectory(trustDir), "\(choice)")
    }
}
check("store: the scan's copy with --synthetic keeps its identity in memory, pairing required",
      IdentityStorePlan.choose(bundled: AppIdentity.isVyuApp(facts(vyu, .certificate, vyu, "/Users/x/x/Vyu.bin")), synthetic: true,
                               entitledAccessGroup: nil, testRemoteDir: trustDir) == .memory)
check("store: the bare binary with --synthetic still takes the test directory",
      IdentityStorePlan.choose(bundled: AppIdentity.isVyuApp(facts("VyuMenuBar", .adHoc, nil, build)), synthetic: true,
                               entitledAccessGroup: nil, testRemoteDir: trustDir) == .testDirectory(trustDir))

// MARK: 2. The note

func note(_ f: F) -> String? { AppIdentity.note(f) }
check("note: none for Vyu.app in its .app", note(facts(vyu, .certificate, vyu, "/Applications/Vyu.app")) == nil)
check("note: none for the bare binary", note(facts("VyuMenuBar", .adHoc, nil, build)) == nil)
check("note: none for the bare binary in a .app of another ID (as before)", note(facts("VyuMenuBar", .adHoc, "io.github.cuongnq93.vyu.test", "/tmp/Test.app")) == nil)
check("note: none for a .APP folder", note(facts(vyu, .certificate, vyu, "/tmp/Vyu.APP")) == nil)
check("note: the scan's copy",
      note(facts(vyu, .certificate, vyu, "/Users/x/x/Vyu.bin"))
        == "Running from /Users/x/x/Vyu.bin, which is not a .app, as Vyu.app itself (signed io.github.cuongnq93.vyu.mac): it takes no test hook.",
      note(facts(vyu, .certificate, vyu, "/Users/x/x/Vyu.bin")) ?? "nil")
check("note: a link to Vyu.app's executable",
      note(facts(vyu, .certificate, nil, "/tmp/x"))
        == "Running from /tmp/x, which is not a .app, as Vyu.app itself (signed io.github.cuongnq93.vyu.mac): it takes no test hook.")
check("note: a certificate alone",
      note(facts("VyuMenuBar", .certificate, nil, build))
        == "Running from \(build), which is not a .app, as Vyu.app itself (signed with a certificate): it takes no test hook.")
check("note: an unreadable signature",
      note(facts(nil, .unreadable, nil, build))
        == "Running from \(build), which is not a .app, as Vyu.app itself (its signature could not be read): it takes no test hook.")
check("note: a bundle that says Vyu alone",
      note(facts("VyuMenuBar", .adHoc, "Io.GitHub.CuongNQ93.Vyu.Mac", "/tmp/Vyu.bin"))
        == "Running from /tmp/Vyu.bin, which is not a .app, as Vyu.app itself (its bundle says Io.GitHub.CuongNQ93.Vyu.Mac): it takes no test hook.")
for (desc, f, want) in cases {
    let n = note(f)
    let folderSaysApp = URL(fileURLWithPath: f.bundlePath).pathExtension.lowercased() == "app"
    check("note: \(desc): a line exactly for Vyu.app's code where the folder does not say so", (n != nil) == (want && !folderSaysApp), n ?? "nil")
}

// MARK: 2b. A switch that bears on who gets in, at launch

// The one-time password's (the security review of 2026-11-08): Vyu.app takes `-oneTimePassword YES` from no
// process that starts it, as it takes no `-requirePairing`; the bare binary still does.
func atLaunch(_ f: F, saved: Bool?, given: Bool, merged: Bool) -> (Bool, Bool) {
    let r = AppIdentity.switchAtLaunch(bundled: AppIdentity.isVyuApp(f), saved: saved, argumentGiven: given, merged: merged)
    return (r.on, r.argumentIgnored)
}
let installed = facts(vyu, .certificate, vyu, "/Applications/Vyu.app")
let bare = facts("VyuMenuBar", .adHoc, nil, build)
check("switch: Vyu.app, never saved, -oneTimePassword YES: off, the argument ignored with a line",
      atLaunch(installed, saved: nil, given: true, merged: true) == (false, true))
check("switch: Vyu.app, saved off, -oneTimePassword YES: off, ignored", atLaunch(installed, saved: false, given: true, merged: true) == (false, true))
check("switch: Vyu.app, saved on, -oneTimePassword NO: on (what Settings › Devices saved), ignored",
      atLaunch(installed, saved: true, given: true, merged: false) == (true, true))
check("switch: Vyu.app, saved on, no argument: on, no line", atLaunch(installed, saved: true, given: false, merged: true) == (true, false))
check("switch: Vyu.app, never saved, no argument: off, no line", atLaunch(installed, saved: nil, given: false, merged: false) == (false, false))
check("switch: the scan's renamed copy, -oneTimePassword YES: off, ignored",
      atLaunch(facts(vyu, .certificate, vyu, "/Users/x/x/Vyu.bin"), saved: nil, given: true, merged: true) == (false, true))
check("switch: a link to Vyu.app's executable (no bundle, so nothing saved is read): off, ignored",
      atLaunch(facts(vyu, .certificate, nil, "/tmp/x"), saved: nil, given: true, merged: true) == (false, true))
check("switch: the bare binary takes -oneTimePassword YES over a saved off, with no line",
      atLaunch(bare, saved: false, given: true, merged: true) == (true, false))
check("switch: the bare binary, -oneTimePassword NO over a saved on: off", atLaunch(bare, saved: true, given: true, merged: false) == (false, false))
check("switch: the bare binary with no argument: what it saved", atLaunch(bare, saved: true, given: false, merged: true) == (true, false))
for (desc, f, want) in cases {
    for saved in [nil, false, true] as [Bool?] {
        for given in [false, true] {
            for merged in [false, true] {
                let got = AppIdentity.switchAtLaunch(bundled: AppIdentity.isVyuApp(f), saved: saved, argumentGiven: given, merged: merged)
                // The oracle: Vyu.app's value is what it saved (off when nothing), whatever an argument says;
                // only the bare binary's follows UserDefaults' merged answer.
                let on = want ? (saved == true) : merged
                check("switch: \(desc), saved \(saved.map(String.init) ?? "nil"), argument \(given), merged \(merged)",
                      got.on == on && got.argumentIgnored == (want && given), "\(got)")
            }
        }
    }
}

// MARK: 3. The reader, for real

let fm = FileManager.default
guard let me = Bundle.main.executablePath else { print("FAIL: no executable path"); exit(1) }
let scratch = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent("vyu-test-host-\(getpid())")
try? fm.removeItem(at: scratch)
try! fm.createDirectory(at: scratch, withIntermediateDirectories: true)
func path(_ name: String) -> String { scratch.appendingPathComponent(name).path }

@discardableResult
func run(_ tool: String, _ args: [String], input: String? = nil) -> (status: Int32, out: String) {
    let p = Process()
    p.executableURL = URL(fileURLWithPath: tool)
    p.arguments = args
    let out = Pipe(); p.standardOutput = out; p.standardError = out
    let inp = Pipe(); p.standardInput = inp
    do { try p.run() } catch { return (-1, "\(error)") }
    if let input { inp.fileHandleForWriting.write(Data(input.utf8)) }
    try? inp.fileHandleForWriting.close()
    let data = out.fileHandleForReading.readDataToEndOfFile()
    p.waitUntilExit()
    return (p.terminationStatus, String(decoding: data, as: UTF8.self))
}
func codesign(_ args: [String]) -> Bool {
    let r = run("/usr/bin/codesign", args)
    if r.status != 0 { print("FAIL: codesign \(args.joined(separator: " ")): \(r.out)"); failures += 1 }
    return r.status == 0
}
func copy(_ from: String, _ to: String) {
    try? fm.createDirectory(atPath: (to as NSString).deletingLastPathComponent, withIntermediateDirectories: true)
    do { try fm.copyItem(atPath: from, toPath: to) } catch { print("FAIL: copy to \(to): \(error)"); failures += 1 }
}
func bundle(_ folder: String, id: String) -> String {
    let exe = "\(folder)/Contents/MacOS/check"
    copy(me, exe)
    let plist: [String: Any] = ["CFBundleIdentifier": id, "CFBundleExecutable": "check", "CFBundleInfoDictionaryVersion": "6.0"]
    try! PropertyListSerialization.data(fromPropertyList: plist, format: .xml, options: 0)
        .write(to: URL(fileURLWithPath: "\(folder)/Contents/Info.plist"))
    return exe
}

// The copies start under sandbox-exec with the network denied (nothing else changes for them); where
// sandbox-exec can't apply (a sandbox already around this check), they start as they are, and say so.
let profile = "(version 1)(allow default)(deny network*)"
let sandboxed = run("/usr/bin/sandbox-exec", ["-p", profile, "/usr/bin/true"]).status == 0
if !sandboxed { print("note: sandbox-exec could not apply here; the copies start without it (they read their own identity, nothing else)") }
func start(_ exe: String, _ args: [String] = ["--facts"]) -> (tool: String, args: [String]) {
    sandboxed ? ("/usr/bin/sandbox-exec", ["-p", profile, exe] + args) : (exe, args)
}
struct Read: CustomStringConvertible {
    var id, signature, bundle, path, verdict: String
    var description: String { [id, signature, bundle, path, verdict].joined(separator: " | ") }
}
func readFacts(_ exe: String) -> Read? {
    let s = start(exe)
    let r = run(s.tool, s.args)
    let fields = r.out.trimmingCharacters(in: .whitespacesAndNewlines).components(separatedBy: "\t")
    guard r.status == 0, fields.count == 5 else { print("FAIL: \(exe) --facts: exit \(r.status): \(r.out)"); failures += 1; return nil }
    return Read(id: fields[0], signature: fields[1], bundle: fields[2], path: fields[3], verdict: fields[4])
}
func expect(_ desc: String, _ exe: String, id: String? = nil, signature: String, bundle: String, pathSuffix: String, verdict: String) {
    guard let r = readFacts(exe) else { return }
    let idOK = id.map { r.id == $0 } ?? (r.id != "-" && r.id.lowercased() != vyu)
    check("reader: \(desc)", idOK && r.signature == signature && r.bundle == bundle && r.path.hasSuffix(pathSuffix) && r.verdict == verdict, "\(r)")
}

// The bare binary: this check itself, as the linker leaves it: signed ad hoc on Apple silicon, not at
// all in an x86_64 build.
#if arch(x86_64)
let linkerSignature = AppIdentity.Signature.unsigned
#else
let linkerSignature = AppIdentity.Signature.adHoc
#endif
let selfFacts = AppIdentity.Facts.current()
check("reader: this check, read in place, is the bare binary's kind: the linker's signature, no bundle, a test host",
      selfFacts.signature == linkerSignature && selfFacts.bundleIdentifier == nil
        && (selfFacts.signingIdentifier != nil) == (linkerSignature == .adHoc)
        && selfFacts.signingIdentifier?.lowercased() != vyu && !AppIdentity.isVyuApp(selfFacts), factsLine(selfFacts))
expect("this check as a process: a test host", me, id: selfFacts.signingIdentifier ?? "-", signature: "\(linkerSignature)", bundle: "-",
       pathSuffix: (me as NSString).deletingLastPathComponent, verdict: "test")

// A flat copy signed again as Vyu: the signing identifier alone says Vyu.
copy(me, path("flat-vyu"))
if codesign(["-s", "-", "-f", "-i", vyu, path("flat-vyu")]) {
    expect("a flat copy signed ad hoc as Vyu: Vyu.app by its signing identifier", path("flat-vyu"),
           id: vyu, signature: "adHoc", bundle: "-", pathSuffix: scratch.lastPathComponent, verdict: "vyu")
}
// The scan's folder: Vyu.bin, whose Info.plist says Vyu, the executable keeping the linker's signature.
let vyuBin = bundle(path("Vyu.bin"), id: vyu)
expect("a Vyu.bin bundle that says it is Vyu: Vyu.app by its bundle identifier, whatever the folder's name", vyuBin,
       signature: "adHoc", bundle: vyu, pathSuffix: "/Vyu.bin", verdict: "vyu")
// The same with another bundle identifier: the reader does not say yes to any bundle.
let otherBin = bundle(path("Other.bin"), id: "io.github.cuongnq93.vyu.test-host")
expect("a bundle of another identifier, not a .app: a test host", otherBin,
       signature: "adHoc", bundle: "io.github.cuongnq93.vyu.test-host", pathSuffix: "/Other.bin", verdict: "test")
// A bundle signed as a whole, as make-app.sh signs Vyu.app (ad hoc here), then its executable started
// from outside it: through a hard link and a symlink Foundation finds no bundle, the signature stands.
let signedExe = bundle(path("Signed.bin"), id: vyu)
if codesign(["-s", "-", "-f", path("Signed.bin")]) {
    expect("a bundle signed as Vyu: both say so", signedExe, id: vyu, signature: "adHoc", bundle: vyu, pathSuffix: "/Signed.bin", verdict: "vyu")
    do {
        try fm.linkItem(atPath: signedExe, toPath: path("hardlink"))
        expect("its executable through a hard link: no bundle, Vyu.app by its signing identifier", path("hardlink"),
               id: vyu, signature: "adHoc", bundle: "-", pathSuffix: scratch.lastPathComponent, verdict: "vyu")
    } catch { print("FAIL: hard link: \(error)"); failures += 1 }
    do {
        try fm.createSymbolicLink(atPath: path("symlink"), withDestinationPath: signedExe)
        expect("its executable through a symlink: no bundle, Vyu.app by its signing identifier", path("symlink"),
               id: vyu, signature: "adHoc", bundle: "-", pathSuffix: scratch.lastPathComponent, verdict: "vyu")
    } catch { print("FAIL: symlink: \(error)"); failures += 1 }
}
// Replaced on disk once started: the identifier is the kernel's, read from the running code.
copy(me, path("swap")); copy(me, path("swap-other"))
if codesign(["-s", "-", "-f", "-i", vyu, path("swap")]), codesign(["-s", "-", "-f", "-i", "io.github.cuongnq93.vyu.test-other", path("swap-other")]) {
    let s = start(path("swap"), ["--facts-wait"])
    let p = Process()
    p.executableURL = URL(fileURLWithPath: s.tool); p.arguments = s.args
    let out = Pipe(), inp = Pipe()
    p.standardOutput = out; p.standardError = out; p.standardInput = inp
    do {
        try p.run()
        var got = Data()
        while !String(decoding: got, as: UTF8.self).contains("ready\n") {
            let chunk = out.fileHandleForReading.availableData
            if chunk.isEmpty { break }
            got.append(chunk)
        }
        _ = rename(path("swap-other"), path("swap"))
        inp.fileHandleForWriting.write(Data("\n".utf8)); try? inp.fileHandleForWriting.close()
        got.append(out.fileHandleForReading.readDataToEndOfFile())
        p.waitUntilExit()
        let line = String(decoding: got, as: UTF8.self).components(separatedBy: "\n").first { $0.contains("\t") } ?? ""
        let fields = line.components(separatedBy: "\t")
        check("reader: replaced on disk after it started, it still reads Vyu's identifier (the kernel's) and is Vyu.app",
              fields.count == 5 && fields[0] == vyu && fields[4] == "vyu", line.isEmpty ? String(decoding: got, as: UTF8.self) : line)
        let now = run("/usr/bin/codesign", ["-dv", path("swap")]).out
        check("reader: the file on disk is now the other one", now.contains("Identifier=io.github.cuongnq93.vyu.test-other"), now)
    } catch { print("FAIL: swap: \(error)"); failures += 1 }
}

// The signature reader on files.
func signatureOf(_ file: String) -> (identifier: String?, signature: AppIdentity.Signature)? {
    var code: SecStaticCode?
    guard SecStaticCodeCreateWithPath(URL(fileURLWithPath: file) as CFURL, [], &code) == errSecSuccess, let code else { return nil }
    return AppIdentity.signature(of: code)
}
let apple = ["/System/Applications/Calculator.app", "/System/Applications/TextEdit.app", "/System/Library/CoreServices/Finder.app"]
    .first { fm.fileExists(atPath: $0) }
if let apple, let s = signatureOf(apple) {
    check("signature: \(apple) is signed with a certificate", s.signature == .certificate && s.identifier?.hasPrefix("com.apple.") == true, "\(s)")
} else {
    print("FAIL: no Apple app to read"); failures += 1
}
if let s = signatureOf(me) {
    check("signature: this check carries the linker's signature (ad hoc on Apple silicon, none on x86_64)",
          s.signature == linkerSignature && (s.identifier != nil) == (linkerSignature == .adHoc) && s.identifier != vyu, "\(s)")
}
copy(me, path("unsigned"))
if linkerSignature == .unsigned || codesign(["--remove-signature", path("unsigned")]), let s = signatureOf(path("unsigned")) {
    check("signature: a copy with no signature (as an x86_64 build) is unsigned, with no identifier", s.signature == .unsigned && s.identifier == nil, "\(s)")
}
if let s = signatureOf(path("flat-vyu")) {
    check("signature: the flat copy signed as Vyu is ad hoc under Vyu's identifier", s.signature == .adHoc && s.identifier == vyu, "\(s)")
}

// The signature's information, pure (`signature(read:)`): every answer, the two that fail closed
// too, which no file on this Mac gives (Security read a copy with a damaged signature, and one deleted
// once opened, without an error).
let idKey = kSecCodeInfoIdentifier as String, certKey = kSecCodeInfoCertificates as String, flagsKey = kSecCodeInfoFlags as String
let adhocFlag = SecCodeSignatureFlags.adhoc.rawValue
let linkerFlags = NSNumber(value: adhocFlag | 0x20000)   // flags=0x20002(adhoc,linker-signed), the bare binary's
func pureSig(_ d: [String: Any]?) -> String {
    let r = AppIdentity.signature(read: d)
    return "\(r.identifier ?? "-") \(r.signature)"
}
let pure: [(String, [String: Any]?, String)] = [
    ("no information at all (the read failed): unreadable", nil, "- unreadable"),
    ("information without an identifier: unsigned", [:], "- unsigned"),
    ("information without an identifier, the ad hoc flag and all: unsigned", [flagsKey: linkerFlags], "- unsigned"),
    ("the linker's signature (adhoc, linker-signed): ad hoc", [idKey: "VyuMenuBar", flagsKey: linkerFlags], "VyuMenuBar adHoc"),
    ("codesign -s - (adhoc): ad hoc", [idKey: vyu, flagsKey: NSNumber(value: adhocFlag)], "\(vyu) adHoc"),
    ("ad hoc with an empty certificate list: ad hoc", [idKey: "x", certKey: [Any](), flagsKey: linkerFlags], "x adHoc"),
    ("a certificate chain, the hardened runtime: certificate", [idKey: vyu, certKey: ["leaf", "intermediate", "root"], flagsKey: NSNumber(value: 0x10000)], "\(vyu) certificate"),
    ("a certificate and the ad hoc flag: certificate (any chain at all)", [idKey: "x", certKey: ["leaf"], flagsKey: linkerFlags], "x certificate"),
    ("an identifier with no certificate and no flags: unreadable", [idKey: "x"], "x unreadable"),
    ("an identifier with no certificate, only the hardened runtime: unreadable", [idKey: "x", flagsKey: NSNumber(value: 0x10000)], "x unreadable"),
]
for (desc, d, want) in pure { check("signature, pure: \(desc)", pureSig(d) == want, pureSig(d)) }
check("signature, pure: a read that failed makes Vyu.app, never a test host (the bare binary's identifier and path)",
      AppIdentity.isVyuApp(facts("VyuMenuBar", AppIdentity.signature(read: nil).signature, nil, build)))
check("signature, pure: an identifier with neither a certificate nor the ad hoc flag makes Vyu.app",
      AppIdentity.isVyuApp(facts("VyuMenuBar", AppIdentity.signature(read: [idKey: "VyuMenuBar"]).signature, nil, build)))

try? fm.removeItem(at: scratch)
if failures == 0 {
    print("test-host: every case passed (\(passed) checks: AppIdentity's rule, \(grid) combinations, the note, IdentityStorePlan, the reader \(sandboxed ? "under sandbox-exec" : "without sandbox-exec"))")
    exit(0)
} else {
    print("test-host: \(failures) FAILED (\(passed) passed)")
    exit(1)
}
