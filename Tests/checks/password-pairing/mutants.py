"""password-pairing mutants: each must compile and make password-pairing/main.swift fail. usage: mutants.py ROOT"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import module
PAIR = "Sources/StreamProtocol/Pairing.swift"
REMOTE = "Sources/StreamProtocol/Remote.swift"
M = [
    ('a dash survives folding', PAIR, '["-", "\\u{2010}", "\\u{2011}", "\\u{2012}", "\\u{2013}", "\\u{2014}", "\\u{2212}"]',
     '["\\u{2010}", "\\u{2011}", "\\u{2012}", "\\u{2013}", "\\u{2014}", "\\u{2212}"]'),
    ('spaces survive folding', PAIR, 'if c.isWhitespace || dashes.contains(c) { return nil }',
     'if dashes.contains(c) { return nil }'),
    ('folding keeps lower case', PAIR, 'return c.isASCII ? Character(c.uppercased()) : c',
     'return c'),
    ('any 8 characters are one-time', PAIR, 'if folded.count == oneTimeLength, folded.allSatisfy({ oneTimeAlphabet.contains($0) }) { return .oneTime(folded) }',
     'if folded.count == oneTimeLength { return .oneTime(folded) }'),
    ('a password not in NFC', PAIR, 'return .password(typed.precomposedStringWithCanonicalMapping)',
     'return .password(typed)'),
    ('spaces are a password', PAIR, 'if typed.allSatisfy(\\.isWhitespace) { return .empty }',
     'if typed.isEmpty { return .empty }'),
    ('one salt for both', PAIR, 'case .oneTime(let o): secret = o; salt = "\\(generation) oneTime"',
     'case .oneTime(let o): secret = o; salt = "\\(generation) password"'),
    ('no fingerprint in the salt', PAIR, '        var s = Data(salt.utf8)\n        s.append(macFingerprint)\n',
     '        let s = Data(salt.utf8)\n'),
    ('the second generation proves as the first', PAIR, 'PairRequest.version(for: method) == PairRequest.passwordVersion ? PasswordPairing.generation : label',
     'label'),
    ('the generation label', PAIR, 'public static let generation = "sill-pair-v2"',
     'public static let generation = "sill-pair-v1"'),
    ('a password request is v 1', REMOTE, 'method == password || method == oneTime ? passwordVersion : version',
     'method == password ? passwordVersion : version'),
    ('the requested v ignored', REMOTE, 'self.v = v ?? Self.version(for: method)',
     'self.v = Self.version(for: method)'),
    ('access never sent', REMOTE, 'self.message = message; self.access = access',
     'self.message = message; self.access = nil'),
    ('form never sent', REMOTE, 'self.addresses = addresses; self.form = form',
     'self.addresses = addresses; self.form = nil'),
    ('w read case-sensitively', PAIR, '(txt[key] ?? txt[key.uppercased()]) == value',
     'txt[key] == value'),
    ('display without the hyphen', PAIR, 'return String(oneTime.prefix(4)) + "\\u{2011}" + String(oneTime.suffix(4))',
     'return oneTime'),
]
sys.exit(0 if module.mutate("password-pairing", M, sys.argv[1]) else 1)
