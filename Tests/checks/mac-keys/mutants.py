"""mac-keys mutants: each changes Sources/SillClient/Mac/MacKeyMap.swift in one place, must compile and
make Tests/checks/mac-keys/main.swift fail. usage: mutants.py ROOT"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import module
F = "Sources/SillClient/Mac/MacKeyMap.swift"
M = [
    ("B and C swapped", F, "0: 0x04, 11: 0x05, 8: 0x06,", "0: 0x04, 11: 0x06, 8: 0x05,"),
    ("right command missing", F, "62: 0xE4, 60: 0xE5, 61: 0xE6, 54: 0xE7,\n    ]", "62: 0xE4, 60: 0xE5, 61: 0xE6,\n    ]"),
    ("keypad Enter as keypad Enter", F, "75: 0x38, 76: 0x28,", "75: 0x38, 76: 0x58,"),
    ("keypad 0 as keypad 0", F, "82: 0x27, 83: 0x1E,", "82: 0x62, 83: 0x1E,"),
    ("keypad star sent as 8", F, "65: 0x37, 78: 0x2D,", "65: 0x37, 67: 0x25, 78: 0x2D,"),
    ("fn kept", F, "UInt64(raw) & 0x1F_0000", "UInt64(raw) & 0x9F_0000"),
    ("numericPad kept", F, "UInt64(raw) & 0x1F_0000", "UInt64(raw) & 0x3F_0000"),
    ("caps lock dropped", F, "UInt64(raw) & 0x1F_0000", "UInt64(raw) & 0x1E_0000"),
    ("left command read from the command bit", F, "55: (0xE3, 0x0008)", "55: (0xE3, 0x10_0000)"),
    ("right control read from the left's bit", F, "62: (0xE4, 0x2000)", "62: (0xE4, 0x0001)"),
    ("caps lock sent as a key", F, "59: (0xE0, 0x0001), 56: (0xE1, 0x0002),", "57: (0x39, 0x1_0000), 59: (0xE0, 0x0001), 56: (0xE1, 0x0002),"),
    ("repeats always sent", F, "!isRepeat || (hostKeyRepeat ?? 0) < 1", "true"),
    ("repeats never sent", F, "!isRepeat || (hostKeyRepeat ?? 0) < 1", "!isRepeat"),
    ("a Mac that says 0 gets no repeats", F, "!isRepeat || (hostKeyRepeat ?? 0) < 1", "!isRepeat || hostKeyRepeat == nil"),
]
module.mutate("mac-keys", M, sys.argv[1])
