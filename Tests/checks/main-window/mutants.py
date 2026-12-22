"""Mutants of MainWindowContent.swift: each changes it in one place (the order of the rows, the merge
of a guest into its device's row, how long a guest reads, the empty line, the words), is compiled with
the check by build.sh and must make it fail. usage: mutants.py WORKTREE"""
import os, subprocess, sys, tempfile
WT = sys.argv[1]; HERE = os.path.dirname(os.path.abspath(__file__))
F = os.path.join(WT, "Sources/SillMenuBar/MainWindowContent.swift")
SOURCE_FIRST = "        if let source { rows.append(source) }\n"
MATCH = "            if let i = left.firstIndex(where: { matches(device: device.title, guest: $0.name) }) {\n"
MERGED_DETAIL = '                row.detail = ["Guest", device.detail].compactMap { $0 }.joined(separator: " · ")\n'
GUEST_ROW = ('            rows.append(Row(id: "guest:\\(guest.id)", symbol: guestSymbol, title: guest.name,\n'
             "                            detail: guestDetail(guest, now: now), guestID: guest.id))\n")
EMPTY = "        return Group(rows: rows, empty: devices.isEmpty && guests.isEmpty ? emptyDevices : nil)\n"
NOT_IN_SESSION = '        guard guest.inSession else { return "Guest · not connected" }\n'
MINUTES = '        return "Guest · connected \\(max(1, Int(now.timeIntervalSince(guest.joinedAt) / 60))) min"\n'
MUTANTS = [
    # The order of the group.
    ("the stream's row left out", SOURCE_FIRST, ""),
    ("the stream's row last", SOURCE_FIRST, "        defer { if let source { rows.append(source) } }\n"),
    ("the devices reversed", "        for device in devices {\n", "        for device in devices.reversed() {\n"),
    # The merge of a guest into its device's row.
    ("no guest ever merged", MATCH, "            if let i: Int = nil {\n"),
    ("a guest's own connection not found (the host's mark ignored)",
     '        device == guest || device == guest + guestMark\n', "        device == guest\n"),
    ("any name that starts the same taken for the guest's",
     '        device == guest || device == guest + guestMark\n', "        device.hasPrefix(guest)\n"),
    ("the merged row keeps the host's mark", "                row.title = guest.name\n", ""),
    ("every guest merged into the first device", MATCH, "            if let i = left.indices.first {\n"),
    ("a merged row keeps no Disconnect", "                row.guestID = guest.id\n", "                row.guestID = nil\n"),
    ("a merged row never says Guest", MERGED_DETAIL, "                row.detail = device.detail\n"),
    ("a merged row loses its numbers", MERGED_DETAIL, '                row.detail = "Guest"\n'),
    ("a merged guest is listed twice", "                let guest = left.remove(at: i)\n", "                let guest = left[i]\n"),
    # A guest with no connection of its own.
    ("a guest with no connection is left out", GUEST_ROW, ""),
    ("its row takes the device symbol", "symbol: guestSymbol", 'symbol: "ipad"'),
    ("its row's id is the guest's alone", 'id: "guest:\\(guest.id)"', "id: guest.id"),
    ("its row offers no Disconnect", "detail: guestDetail(guest, now: now), guestID: guest.id))",
     "detail: guestDetail(guest, now: now)))"),
    # How long it has been connected.
    ("under a minute reads 0", MINUTES, '        return "Guest · connected \\(Int(now.timeIntervalSince(guest.joinedAt) / 60)) min"\n'),
    ("the minutes round up", MINUTES,
     '        return "Guest · connected \\(max(1, Int((now.timeIntervalSince(guest.joinedAt) + 59) / 60))) min"\n'),
    ("the minutes are seconds", MINUTES, '        return "Guest · connected \\(max(1, Int(now.timeIntervalSince(guest.joinedAt)))) min"\n'),
    ("a guest out of its session counts anyway", NOT_IN_SESSION, ""),
    ("a guest in its session reads not connected", NOT_IN_SESSION,
     '        guard !guest.inSession else { return "Guest · not connected" }\n'),
    # The line for an empty group.
    ("the line shows whatever is connected", EMPTY, "        return Group(rows: rows, empty: emptyDevices)\n"),
    ("no line when nothing is connected", EMPTY, "        return Group(rows: rows, empty: nil)\n"),
    ("a guest alone counts as nothing connected", EMPTY,
     "        return Group(rows: rows, empty: devices.isEmpty ? emptyDevices : nil)\n"),
    # The words.
    ('the window titled "Devices"', 'static let windowTitle = "Sill"', 'static let windowTitle = "Devices"'),
    ("the two groups swapped", 'static let devicesHeading = "Devices"\n    static let macsHeading = "Macs"',
     'static let devicesHeading = "Macs"\n    static let macsHeading = "Devices"'),
    ("the empty line is no sentence", 'static let emptyDevices = "No iPhone or iPad is connected."',
     'static let emptyDevices = "No devices"'),
    ("pairing says iPhone alone", 'static let pairButton = "Pair iPhone or iPad…"', 'static let pairButton = "Pair iPhone…"'),
    ('"Viewing" without the Mac', 'static func viewing(_ mac: String) -> String { "Viewing \\(mac)" }',
     'static func viewing(_ mac: String) -> String { "Viewing" }'),
    ("a guest's Disconnect without its name", 'static func disconnectGuest(_ name: String) -> String { "Disconnect \\(name)" }',
     'static func disconnectGuest(_ name: String) -> String { "Disconnect" }'),
    # The sidebar's card for this Mac.
    ("the Mac's name taken from Bonjour first", 'let shown = [name, advertisedName]', "let shown = [advertisedName, name]"),
    ("an empty name shown as the Mac's", "first { !$0.isEmpty } ?? noName", "first ?? noName"),
    ("nothing listed reads as listed", 'advertisedName.map { "“\\($0)” on this network" } ?? notOnNetwork',
     '"“\\(advertisedName ?? "")” on this network"'),
    ("a test host reads as listed", "synthetic ? testPattern\n            : advertisedName",
     "false ? testPattern\n            : advertisedName"),
    ("Remote Access off still shows its line", '(remoteAccess.map { $0 != "Off" } ?? false)', "remoteAccess != nil"),
    ("Remote Access on shows none", '(remoteAccess.map { $0 != "Off" } ?? false)', "false"),
    ("Copy takes the Mac's own name", "copy: advertisedName.flatMap", "copy: name.flatMap"),
    # The sidebar's foot.
    ("the foot never says what needs the user", "if let first = attention.first { return Status(ok: false, text: first) }", ""),
    ("the foot is green whatever needs the user", "Status(ok: false, text: first)", "Status(ok: true, text: first)"),
    ("the foot takes the last of them", "attention.first", "attention.last"),
    # The text the previews and the TEST ONLY report print.
    ("the text hides a guest's Disconnect", '\\(row.guestID != nil ? "  [Disconnect]" : "")', '""'),
    ("the text drops the details", '\\(row.detail.map { " — \\($0)" } ?? "")', '""'),
]
caught = 0
for name, old, new in MUTANTS:
    src = open(F).read()
    if src.count(old) != 1:
        print(f"{name}: NOT APPLIED (pattern found {src.count(old)} times)"); continue
    with tempfile.TemporaryDirectory() as t:
        mf = os.path.join(t, "MainWindowContent.swift"); open(mf, "w").write(src.replace(old, new, 1))
        exe = os.path.join(t, "c")
        subprocess.run([os.path.join(HERE, "build.sh"), WT, exe, mf], capture_output=True, text=True)
        if not os.path.exists(exe):
            print(f"{name}: did not compile (caught)"); caught += 1; continue
        r = subprocess.run([exe], capture_output=True, text=True, timeout=300)
        if r.returncode != 0:
            caught += 1
            failed = [l for l in r.stdout.splitlines() if l.startswith("FAIL")]
            print(f"{name}: caught ({failed[0][:90] if failed else f'exit {r.returncode}'})")
        else:
            print(f"{name}: NOT CAUGHT")
print(f"mutants caught: {caught} of {len(MUTANTS)}")
sys.exit(0 if caught == len(MUTANTS) else 1)
