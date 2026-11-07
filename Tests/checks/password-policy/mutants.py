"""password-policy mutants: each must compile and make password-policy/main.swift fail. usage: mutants.py ROOT"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import module
OTP = "Sources/SillHost/OneTimePassword.swift"
POL = "Sources/SillHost/PasswordPolicy.swift"
M = [
    ('11 characters pass', POL, 'static let minimumLength = 12',
     'static let minimumLength = 11'),
    ('two kinds pass', POL, 'static let kindsNeeded = 3',
     'static let kindsNeeded = 2'),
    ('five in a row pass', POL, 'static let longestRun = 4',
     'static let longestRun = 5'),
    ('3-letter words of the name count', POL, 'static let nameWordLength = 4',
     'static let nameWordLength = 3'),
    ("the meter's Strong at 60 bits", POL, 'static let strongBits = 80.0',
     'static let strongBits = 60.0'),
    ('the list only as typed', POL, 'if CommonPasswords.list.contains(lower) || CommonPasswords.list.contains(core) { return true }',
     'if CommonPasswords.list.contains(lower) { return true }'),
    ('sill allowed', POL, 'if lower.contains("password") || lower.contains("sill") { return true }',
     'if lower.contains("password") { return true }'),
    ("the Mac's name ignored", POL, 'if words.contains(where: { lower.contains($0) }) { return true }',
     ''),
    ('the one-time shape allowed', POL, 'if case .oneTime = PasswordPairing.classify(password) { broken.append(.shape) }',
     ''),
    ('a symbol counts as a number', POL, 'else if c.isNumber { found.insert(.number) } else { found.insert(.symbol) }',
     'else { found.insert(.number) }'),
    ('a broken password still rated', POL, 'guard broken.isEmpty else { return Report(broken: broken, strength: .weak) }',
     'guard broken.isEmpty else { return Report(broken: broken, strength: bits(password) >= strongBits ? .strong : .fair) }'),
    ('suggestions without upper case required', POL, 'if kinds(text).isSuperset(of: [.lower, .upper, .number]), check(text, macName: macName).passes { return text }',
     'if check(text, macName: macName).passes { return text }'),
    ('suggestions in three groups', POL, 'let text = stride(from: 0, to: 16, by: 4)',
     'let text = stride(from: 0, to: 12, by: 4)'),
    ('one-time: no rejection', OTP, 'let limit = (256 / alphabet.count) * alphabet.count',
     'let limit = 256'),
    ('one-time: 7 characters', OTP, 'return String(chars)',
     'return String(chars.dropLast())'),
]
sys.exit(0 if module.mutate("password-policy", M, sys.argv[1]) else 1)
