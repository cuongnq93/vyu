import Foundation

/// This Mac's keys as the wire's HID usages (kind 8's `.key`), so the Mac on the other end posts the
/// same physical key: the host's table (KeyStrokes.virtualKeys, usage → virtual key) turned around,
/// with the keypad's keys as the main keys they type. A key the host has no usage for is absent and is
/// never sent: the host would drop it. Pure: Tests/checks/mac-keys.
enum MacKeyMap {
    /// NSEvent.keyCode → USB HID usage.
    static let usages: [UInt16: UInt16] = main.merging(keypad) { main, _ in main }

    private static let main: [UInt16: UInt16] = [
        // Letters A…Z
        0: 0x04, 11: 0x05, 8: 0x06, 2: 0x07, 14: 0x08, 3: 0x09, 5: 0x0A, 4: 0x0B, 34: 0x0C,
        38: 0x0D, 40: 0x0E, 37: 0x0F, 46: 0x10, 45: 0x11, 31: 0x12, 35: 0x13, 12: 0x14,
        15: 0x15, 1: 0x16, 17: 0x17, 32: 0x18, 9: 0x19, 13: 0x1A, 7: 0x1B, 16: 0x1C, 6: 0x1D,
        // Digits 1…9, then 0
        18: 0x1E, 19: 0x1F, 20: 0x20, 21: 0x21, 23: 0x22, 22: 0x23, 26: 0x24, 28: 0x25, 25: 0x26, 29: 0x27,
        // Return, Escape, Delete, Tab, Space, then - = [ ] \ ; ' ` , . / and Caps Lock
        36: 0x28, 53: 0x29, 51: 0x2A, 48: 0x2B, 49: 0x2C, 27: 0x2D, 24: 0x2E, 33: 0x2F, 30: 0x30,
        42: 0x31, 41: 0x33, 39: 0x34, 50: 0x35, 43: 0x36, 47: 0x37, 44: 0x38, 57: 0x39,
        // F1…F12
        122: 0x3A, 120: 0x3B, 99: 0x3C, 118: 0x3D, 96: 0x3E, 97: 0x3F, 98: 0x40, 100: 0x41, 101: 0x42,
        109: 0x43, 103: 0x44, 111: 0x45,
        // Home, Page Up, Forward Delete, End, Page Down, Right, Left, Down, Up
        115: 0x4A, 116: 0x4B, 117: 0x4C, 119: 0x4D, 121: 0x4E, 124: 0x4F, 123: 0x50, 125: 0x51, 126: 0x52,
        // Modifier keys: left ⌃ ⇧ ⌥ ⌘, right ⌃ ⇧ ⌥ ⌘
        59: 0xE0, 56: 0xE1, 58: 0xE2, 55: 0xE3, 62: 0xE4, 60: 0xE5, 61: 0xE6, 54: 0xE7,
    ]

    /// The keypad's keys as the main keys that type the same: digits, `.`, `-`, `=`, `/`, and Enter as
    /// Return. `*`, `+` and Clear have no main key of their own and are not sent.
    static let keypad: [UInt16: UInt16] = [
        82: 0x27, 83: 0x1E, 84: 0x1F, 85: 0x20, 86: 0x21, 87: 0x22, 88: 0x23, 89: 0x24, 91: 0x25, 92: 0x26,
        65: 0x37, 78: 0x2D, 81: 0x2E, 75: 0x38, 76: 0x28,
    ]

    /// The usage for NSEvent.keyCode, or nil for a key that is not sent.
    static func usage(forKeyCode keyCode: UInt16) -> UInt16? { usages[keyCode] }

    /// The wire's modifier bits from NSEvent.ModifierFlags' raw value: caps lock, shift, control, option
    /// and command, the same bits as CGEventFlags (KeyStrokes reads them so); fn and the device-dependent
    /// low bits dropped.
    static func modifiers(_ raw: UInt) -> UInt64 { UInt64(raw) & 0x1F_0000 }

    /// A modifier key's own press or release (NSEvent.flagsChanged): its usage, and whether it is down
    /// now, from its side's own bit (NX_DEVICE…KEYMASK, in the flags' low bits), so a right ⌘ let go
    /// while the left stays down reads up. Caps Lock and fn are nil: caps lock's state goes with every
    /// key (`modifiers`), and fn is not a key the other Mac posts.
    static func modifierKey(keyCode: UInt16, flags raw: UInt) -> (usage: UInt16, down: Bool)? {
        guard let key = sides[keyCode] else { return nil }
        return (key.usage, raw & key.bit != 0)
    }

    private static let sides: [UInt16: (usage: UInt16, bit: UInt)] = [
        59: (0xE0, 0x0001), 56: (0xE1, 0x0002), 58: (0xE2, 0x0020), 55: (0xE3, 0x0008),
        62: (0xE4, 0x2000), 60: (0xE5, 0x0004), 61: (0xE6, 0x0040), 54: (0xE7, 0x0010),
    ]

    /// Whether a key's down goes out: a repeat (NSEvent.isARepeat) only to a Mac that does not repeat a
    /// held key itself (window list `keyRepeat` 1 or more: it does, #162), or it would type twice.
    static func sends(isRepeat: Bool, hostKeyRepeat: Int?) -> Bool {
        !isRepeat || (hostKeyRepeat ?? 0) < 1
    }
}
