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
]
sys.exit(0 if module.mutate("guest-pass", M, sys.argv[1]) else 1)
