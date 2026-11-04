import Foundation
// mac-keys: MacKeyMap (Sources/SillClient/Mac) against the host's own table, KeyStrokes.virtualKeys.
// Compiled as one module with StreamProtocol (module.txt).
var failures = 0, checks = 0
func check(_ ok: Bool, _ what: @autoclosure () -> String, line: Int = #line) {
    checks += 1
    if !ok { failures += 1; print("FAIL (line \(line)): \(what())") }
}
func hex(_ v: UInt16) -> String { String(v, radix: 16) }

// Every key the host posts comes from the same Mac key here.
for (usage, vk) in KeyStrokes.virtualKeys {
    check(MacKeyMap.usage(forKeyCode: vk) == usage, "Mac key \(vk) is usage 0x\(hex(usage))")
}
// Every usage sent is one the host has a key for, and outside the keypad that same key.
for (vk, usage) in MacKeyMap.usages {
    check(KeyStrokes.virtualKeys[usage] != nil, "usage 0x\(hex(usage)) of Mac key \(vk) is the host's")
    if MacKeyMap.keypad[vk] == nil { check(KeyStrokes.virtualKeys[usage] == vk, "Mac key \(vk) round trip") }
}
check(MacKeyMap.usages.count == 82 + 15, "82 keys and the keypad's 15: \(MacKeyMap.usages.count)")
check(KeyStrokes.virtualKeys.count == 82, "the host's 82: \(KeyStrokes.virtualKeys.count)")

// The keypad types what the main keys do.
check(MacKeyMap.usage(forKeyCode: 82) == 0x27 && MacKeyMap.usage(forKeyCode: 83) == 0x1E, "keypad 0 and 1")
check(MacKeyMap.usage(forKeyCode: 91) == 0x25 && MacKeyMap.usage(forKeyCode: 92) == 0x26, "keypad 8 and 9")
check(MacKeyMap.usage(forKeyCode: 76) == 0x28, "keypad Enter is Return")
check(MacKeyMap.usage(forKeyCode: 65) == 0x37 && MacKeyMap.usage(forKeyCode: 75) == 0x38, "keypad . and /")
check(MacKeyMap.usage(forKeyCode: 78) == 0x2D && MacKeyMap.usage(forKeyCode: 81) == 0x2E, "keypad - and =")
// Keys the host has no usage for are not sent: keypad * + Clear, ISO §, F13, Help, fn.
for vk: UInt16 in [67, 69, 71, 10, 105, 114, 63] {
    check(MacKeyMap.usage(forKeyCode: vk) == nil, "Mac key \(vk) is not sent")
}

// Modifier bits: caps lock, shift, control, option, command as CGEventFlags has them; fn and the
// device-dependent low bits dropped.
let caps: UInt = 0x1_0000, shift: UInt = 0x2_0000, control: UInt = 0x4_0000, option: UInt = 0x8_0000
let command: UInt = 0x10_0000, fn: UInt = 0x80_0000
check(MacKeyMap.modifiers(command | shift) == 0x12_0000, "⌘⇧")
check(MacKeyMap.modifiers(caps | control | option) == 0x0D_0000, "⇪⌃⌥")
check(MacKeyMap.modifiers(fn | 0x0008 | 0x0100) == 0, "fn and the device bits dropped")
// Arrow and keypad keys carry numericPad, and help is its own bit: neither is a modifier.
let numericPad: UInt = 0x20_0000, help: UInt = 0x40_0000
check(MacKeyMap.modifiers(numericPad) == 0 && MacKeyMap.modifiers(help) == 0, "numericPad and help dropped")
check(MacKeyMap.modifiers(numericPad | help) == 0, "numericPad and help together dropped")
check(MacKeyMap.modifiers(command | numericPad) == 0x10_0000, "⌘ with numericPad (an arrow key)")
check(MacKeyMap.modifiers(command | shift | numericPad | help) == 0x12_0000, "⌘⇧ with numericPad and help")

// A modifier key's own press, by side, from the side's device bit.
func mod(_ vk: UInt16, _ flags: UInt) -> String {
    guard let m = MacKeyMap.modifierKey(keyCode: vk, flags: flags) else { return "nil" }
    return "\(hex(m.usage)) \(m.down)"
}
check(mod(55, command | 0x08) == "e3 true", "left ⌘ down")
check(mod(55, command | 0x10) == "e3 false", "left ⌘ up while right ⌘ stays down")
check(mod(54, command | 0x10) == "e7 true", "right ⌘ down")
check(mod(54, 0) == "e7 false", "right ⌘ up")
check(mod(56, shift | 0x02) == "e1 true" && mod(60, shift | 0x04) == "e5 true", "left and right ⇧")
check(mod(59, control | 0x01) == "e0 true" && mod(62, control | 0x2000) == "e4 true", "left and right ⌃")
check(mod(58, option | 0x20) == "e2 true" && mod(61, option | 0x40) == "e6 true", "left and right ⌥")
check(mod(57, caps) == "nil", "caps lock goes as a flag on every key, not as a key")
check(mod(63, fn) == "nil", "fn is not sent")
check(mod(0, command) == "nil", "A is not a modifier")

// Repeats: only to a Mac that does not repeat a held key itself (window list keyRepeat 1 or more).
check(MacKeyMap.sends(isRepeat: false, hostKeyRepeat: nil), "a first press, older Mac")
check(MacKeyMap.sends(isRepeat: false, hostKeyRepeat: 1), "a first press, a Mac that repeats")
check(MacKeyMap.sends(isRepeat: true, hostKeyRepeat: nil), "a repeat to an older Mac")
check(MacKeyMap.sends(isRepeat: true, hostKeyRepeat: 0), "a repeat to a Mac that says it does not")
check(!MacKeyMap.sends(isRepeat: true, hostKeyRepeat: 1), "no repeat to a Mac that repeats itself")

print("mac-keys: \(checks - failures) of \(checks) checks passed")
exit(failures == 0 ? 0 : 1)
