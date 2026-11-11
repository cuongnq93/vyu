"""password-copy mutants: each must compile and make password-copy/main.swift fail. usage: mutants.py ROOT"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import module
COPY = "iOSClient/PasswordCopy.swift"
M = [
    ('one try reads as tries', COPY, 'return "Wrong password. \\(left) tr\\(left == 1 ? "y" : "ies") left."',
     'return "Wrong password. \\(left) tries left."'),
    ("the one-time password's last as a plain wrong one", COPY, '            if oneTime, triesLeft == 0 { return "Wrong one-time password. \\(mac) shows a new one now." }\n',
     ''),
    ("paused ignores the Mac's time", COPY, 'Try again in \\(duration(retryAfter ?? 60)).',
     'Try again in \\(duration(60)).'),
    ('off says the same for both', COPY, 'return oneTime ? "\\(mac)’s one-time password is off." : "\\(mac) has no password set."',
     'return "\\(mac) has no password set."'),
    ('closed is not an older Mac', COPY, '        case "closed":\n            return olderMac(mac: mac)',
     '        case "closed":\n            return nil'),
    ('durations rounded down', COPY, 'let s = Int(min(max(seconds.isNaN ? 1 : seconds, 1), maxDuration).rounded(.up))',
     'let s = Int(min(max(seconds.isNaN ? 1 : seconds, 1), maxDuration))'),
    # A host's retryAfter held before Int() (the security review of 2026-11-08).
    ('retryAfter unheld (the bug before it: 1e300 traps)', COPY, 'let s = Int(min(max(seconds.isNaN ? 1 : seconds, 1), maxDuration).rounded(.up))',
     'let s = max(1, Int(seconds.rounded(.up)))'),
    ('no upper bound', COPY, 'let s = Int(min(max(seconds.isNaN ? 1 : seconds, 1), maxDuration).rounded(.up))',
     'let s = Int(max(seconds.isNaN ? 1 : seconds, 1).rounded(.up))'),
    ('no lower bound', COPY, 'let s = Int(min(max(seconds.isNaN ? 1 : seconds, 1), maxDuration).rounded(.up))',
     'let s = Int(min(seconds.isNaN ? 1 : seconds, maxDuration).rounded(.up))'),
    ('NaN unheld', COPY, 'let s = Int(min(max(seconds.isNaN ? 1 : seconds, 1), maxDuration).rounded(.up))',
     'let s = Int(min(max(seconds, 1), maxDuration).rounded(.up))'),
    ('a week at most', COPY, 'static let maxDuration = 86_400.0', 'static let maxDuration = 604_800.0'),
    ('minutes rounded down', COPY, 'let m = (s + 59) / 60',
     'let m = s / 60'),
    ('the route dropped', COPY, '        if let route { parts.append(route) }\n',
     ''),
    ('never just now', COPY, 'now.timeIntervalSince(lastConnected) < 60 ? "just now"',
     'now.timeIntervalSince(lastConnected) < 0 ? "just now"'),
    # Where a password may go (the security review of 2026-11-08).
    ("a known Mac's row takes any key (the bug before it)", COPY,
     '        if let saved {\n            guard !saved.newKey, let key = saved.key else { return .codeOnly }\n            return .key(key)\n        }\n',
     ''),
    ("a saved Mac with a new key takes any key", COPY, 'guard !saved.newKey, let key = saved.key else { return .codeOnly }',
     'if saved.newKey { return .anyKey }\n            guard let key = saved.key else { return .codeOnly }'),
    ("a saved Mac with a new key pinned to its old key", COPY, 'guard !saved.newKey, let key = saved.key else { return .codeOnly }',
     'guard let key = saved.key else { return .codeOnly }'),
    ("a saved record without a key takes any key", COPY, 'guard !saved.newKey, let key = saved.key else { return .codeOnly }',
     'guard !saved.newKey else { return .codeOnly }\n            guard let key = saved.key else { return .anyKey }'),
    ("the guest's Mac takes any key", COPY, '        if let guestKey { return .key(guestKey) }\n', ''),
    ("another tag under a saved Mac's name takes any key", COPY, 'return otherTagUnderSavedName ? .codeOnly : .anyKey',
     'return .anyKey'),
    ("an unsaved row gets no password", COPY, 'return otherTagUnderSavedName ? .codeOnly : .anyKey', 'return .codeOnly'),
    ("the new key's words without the code", COPY, 'Pair with the code it shows."', 'Pair again."'),
]
sys.exit(0 if module.mutate("password-copy", M, sys.argv[1]) else 1)
