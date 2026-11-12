"""guest-pass mutants: each must compile and make guest-pass/main.swift fail. usage: mutants.py ROOT"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import module
GUEST = "Sources/SillHost/GuestPass.swift"
M = [
    ('no grace', GUEST, 'let gone = guests.values.filter { g in g.idleSince.map { now - $0 >= graceLength } ?? false }',
     'let gone = guests.values.filter { g in g.sessions == 0 }'),
    ('a guest in a session expires', GUEST, 'let gone = guests.values.filter { g in g.idleSince.map { now - $0 >= graceLength } ?? false }',
     'let gone = guests.values.filter { g in now - g.joinedAt >= graceLength }'),
    ('a guest that never connects stays', GUEST, 'guests[fingerprint] = Guest(fingerprint: fingerprint, name: name, model: model, joinedAt: now, idleSince: now)',
     'guests[fingerprint] = Guest(fingerprint: fingerprint, name: name, model: model, joinedAt: now, idleSince: nil)'),
    ('idle at the first ended session', GUEST, 'if g.sessions == 0 { g.idleSince = now }',
     'g.idleSince = now'),
    ('a new session keeps the idle clock', GUEST, '        g.sessions += 1\n        g.idleSince = nil\n',
     '        g.sessions += 1\n'),
    ('Disconnect keeps it', GUEST, 'guests.removeValue(forKey: fingerprint)',
     'guests[fingerprint]'),
    ('the grace is 120 s', GUEST, 'static let grace: Double = 60',
     'static let grace: Double = 120'),
    ('names without the model', GUEST, 'var displayName: String { model.map { "\\(name) (\\($0))" } ?? name }',
     'var displayName: String { name }'),
    # A guest's own recognition key (the security review of 2026-11-08, H3).
    ("a guest gets the Mac's recognition key (the bug before it)", GUEST, '        guard guest else { return macKey }\n', '        return macKey\n'),
    ("a paired device gets a random key", GUEST, '        guard guest else { return macKey }\n', ''),
    ("a guest's draw of any length taken", GUEST, 'guard let bytes = draw(), bytes.count == 32, bytes != macKey else { return nil }',
     'guard let bytes = draw(), bytes != macKey else { return nil }'),
    ("a draw equal to the Mac's key taken", GUEST, 'guard let bytes = draw(), bytes.count == 32, bytes != macKey else { return nil }',
     'guard let bytes = draw(), bytes.count == 32 else { return nil }'),
    ("a failed draw gives the Mac's key", GUEST, 'guard let bytes = draw(), bytes.count == 32, bytes != macKey else { return nil }',
     'guard let bytes = draw(), bytes.count == 32, bytes != macKey else { return macKey }'),
    # The ok's key and access from one fact (the review's follow-up).
    ("a guest's ok carries the Mac's key", GUEST, 'guard let key = recognitionKey(guest: guest, macKey: macKey, draw: draw) else { return nil }',
     'let key = guest ? macKey : (recognitionKey(guest: guest, macKey: macKey, draw: draw) ?? macKey)'),
    ("a failed draw falls back to the Mac's key", GUEST, 'guard let key = recognitionKey(guest: guest, macKey: macKey, draw: draw) else { return nil }',
     'let key = recognitionKey(guest: guest, macKey: macKey, draw: draw) ?? macKey'),
    ("a guest's ok without access", GUEST, 'return (key, guest ? guestAccess : nil)', 'return (key, nil)'),
    ("a paired device's ok says guest", GUEST, 'return (key, guest ? guestAccess : nil)', 'return (key, guestAccess)'),
]
sys.exit(0 if module.mutate("guest-pass", M, sys.argv[1]) else 1)
