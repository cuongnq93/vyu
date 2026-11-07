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
    ('durations rounded down', COPY, 'let s = max(1, Int(seconds.rounded(.up)))',
     'let s = max(1, Int(seconds))'),
    ('minutes rounded down', COPY, 'let m = (s + 59) / 60',
     'let m = s / 60'),
    ('the route dropped', COPY, '        if let route { parts.append(route) }\n',
     ''),
    ('never just now', COPY, 'now.timeIntervalSince(lastConnected) < 60 ? "just now"',
     'now.timeIntervalSince(lastConnected) < 0 ? "just now"'),
]
sys.exit(0 if module.mutate("password-copy", M, sys.argv[1]) else 1)
