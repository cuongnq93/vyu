"""connect-rows mutants: each must compile and make connect-rows/main.swift fail. usage: mutants.py ROOT"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import module
ROWS = "Sources/SillClient/Mac/ConnectRows.swift"
M = [
    ("this Mac's own row shows", ROWS, 'for f in found where f.remote || own == nil || f.name != own {',
     'for f in found {'),
    ('a Remote row named as this Mac is hidden', ROWS, 'for f in found where f.remote || own == nil || f.name != own {',
     'for f in found where own == nil || f.name != own {'),
    ('absent Macs never listed', ROWS, 'for s in saved where !listed.contains(s.macID) {',
     'for s in saved where false {'),
    ('a row taken by name gets Forget', ROWS, 'forgetID: f.macID == savedID ? savedID : nil',
     'forgetID: savedID'),
    ("a Remote row's line as at home", ROWS, 'let subtitle = f.remote ? PasswordCopy.away : ',
     'let subtitle = false ? PasswordCopy.away : '),
    ('an open door pairs first', ROWS, 'network.append(Row(id: f.id, name: f.name, kind: .connects, subtitle: subtitle, trailing: nil,',
     'network.append(Row(id: f.id, name: f.name, kind: .needsPairing, subtitle: subtitle, trailing: nil,'),
    ('an older Sill takes a password', ROWS, 'symbol: generic, foundID: f.id, forgetID: nil, takesPassword: false))',
     'symbol: generic, foundID: f.id, forgetID: nil, takesPassword: true))'),
    ('not sorted', ROWS, 'return (mine.sorted(by: order), network.sorted(by: order))',
     'return (mine, network)'),
    ('a mini drawn as a desktop', ROWS, '        case "mini": return "macmini"\n',
     ''),
    ('ties not by id', ROWS, 'return c == .orderedSame ? a.id < b.id : c == .orderedAscending',
     'return c == .orderedAscending'),
    ('a saved Mac that removed this device connects', ROWS, 'let pairsAgain = f.word == .notPaired || f.word == .pairsOverCable',
     'let pairsAgain = false'),
    ("a saved Mac on the cable connects", ROWS, 'let pairsAgain = f.word == .notPaired || f.word == .pairsOverCable',
     'let pairsAgain = f.word == .notPaired'),
    ('a saved Mac that pairs again says nothing', ROWS, 'trailing: pairsAgain ? PasswordCopy.notPaired : nil',
     'trailing: nil'),
    # The security review of 2026-11-08: no password field for a Mac with a new key.
    ("a saved Mac with a new key offers the password field", ROWS, 'passwordNote: pairsAgain ? note(f) : nil))',
     'passwordNote: nil))'),
    ("another tag under a saved Mac's name offers the password field", ROWS,
     'symbol: generic, foundID: f.id, forgetID: nil, takesPassword: f.takesPassword, passwordNote: note(f)))',
     'symbol: generic, foundID: f.id, forgetID: nil, takesPassword: f.takesPassword))'),
    ("the note for every row", ROWS, 'f.codeOnly ? PasswordCopy.newKey(mac: f.name) : nil', 'PasswordCopy.newKey(mac: f.name)'),
    ("the note on a row that connects", ROWS, 'passwordNote: pairsAgain ? note(f) : nil))', 'passwordNote: note(f)))'),
    ("a code-only row opens on Password", ROWS, 'package var opensOnCode: Bool { !takesPassword || passwordNote != nil }',
     'package var opensOnCode: Bool { !takesPassword }'),
    ("every row opens on Code", ROWS, 'package var opensOnCode: Bool { !takesPassword || passwordNote != nil }',
     'package var opensOnCode: Bool { true }'),
    ("the note's words without the code", "iOSClient/PasswordCopy.swift",
     'static func newKey(mac: String) -> String { "\\(mac) has a new key. Pair with the code it shows." }',
     'static func newKey(mac: String) -> String { "\\(mac) has a new key." }'),
]
sys.exit(0 if module.mutate("connect-rows", M, sys.argv[1]) else 1)
