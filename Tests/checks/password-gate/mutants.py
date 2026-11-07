"""password-gate mutants: each must compile and make password-gate/main.swift fail. usage: mutants.py ROOT"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import module
GATE = "Sources/SillHost/PasswordGate.swift"
M = [
    ('five allowed before a pause', GATE, 'static let maxWrong = 5',
     'static let maxWrong = 6'),
    ('no spacing', GATE, 's.nextAt = now + Self.spacing[min(s.wrong - 1, Self.spacing.count - 1)]',
     's.nextAt = now'),
    ('spacing from the second step', GATE, 's.nextAt = now + Self.spacing[min(s.wrong - 1, Self.spacing.count - 1)]',
     's.nextAt = now + Self.spacing[min(s.wrong, Self.spacing.count - 1)]'),
    ('the one-time password paused', GATE, 'if kind == .password, now < pausedUntil { return .paused(retryAfter: pausedUntil - now) }',
     'if now < pausedUntil { return .paused(retryAfter: pausedUntil - now) }'),
    ('no pause at all', GATE, 'if kind == .password, now < pausedUntil { return .paused(retryAfter: pausedUntil - now) }',
     ''),
    ('pauses never grow', GATE, '                pauseLevel += 1\n',
     ''),
    ('the last pause not kept', GATE, 'let length = pauseLengths[min(pauseLevel, pauseLengths.count - 1)]',
     'let length = pauseLengths[pauseLevel % pauseLengths.count]'),
    ('a right one keeps the streak', GATE, '    mutating func reset(_ kind: Kind) {\n        streaks[kind] = Streak()',
     '    mutating func reset(_ kind: Kind) {\n        _ = kind'),
    ('never forgets', GATE, 'guard let last = lastWrongAt, now - last >= Self.forgetAfter else { return }',
     'return'),
    ('forgets after an hour', GATE, 'static let forgetAfter: Double = 24 * 3600',
     'static let forgetAfter: Double = 3600'),
    ('the one-time password paused too', GATE, '            case .oneTime:\n                return .renewOneTime',
     '            case .oneTime:\n                pausedUntil = now + 60\n                return .renewOneTime'),
    ('tries left off by one', GATE, 'return .triesLeft(Self.maxWrong - s.wrong)',
     'return .triesLeft(Self.maxWrong - s.wrong + 1)'),
    ('one streak for both', GATE, 'let s = streaks[kind] ?? Streak()\n        if now < s.nextAt',
     'let s = streaks[.password] ?? Streak()\n        if now < s.nextAt'),
]
sys.exit(0 if module.mutate("password-gate", M, sys.argv[1]) else 1)
