// mac-form (docs/superpowers/specs/2026-11-06-password-access-and-connect-window-design.md §4.7): the kind of
// Mac kind 18 names, from its internal battery, its model's prefix and the table of Apple silicon desktops.
// Compiled with MacForm as one module (../module.py).
import Foundation
var fails = 0, passes = 0
func check(_ name: String, _ ok: Bool) { if ok { passes += 1; print("ok   \(name)") } else { fails += 1; print("FAIL \(name)") }; fflush(stdout) }
check("a battery is a laptop, whatever the model", MacForm.of(model: "Mac14,9", hasInternalBattery: true) == "laptop"
      && MacForm.of(model: "Macmini9,1", hasInternalBattery: true) == "laptop")
check("prefixes", MacForm.of(model: "MacBookPro18,3", hasInternalBattery: false) == "laptop"
      && MacForm.of(model: "Macmini9,1", hasInternalBattery: false) == "mini"
      && MacForm.of(model: "iMac21,1", hasInternalBattery: false) == "imac"
      && MacForm.of(model: "MacPro7,1", hasInternalBattery: false) == "pro")
check("the table", MacForm.of(model: "Mac13,1", hasInternalBattery: false) == "studio" && MacForm.of(model: "Mac16,9", hasInternalBattery: false) == "studio"
      && MacForm.of(model: "Mac14,3", hasInternalBattery: false) == "mini" && MacForm.of(model: "Mac16,11", hasInternalBattery: false) == "mini"
      && MacForm.of(model: "Mac15,4", hasInternalBattery: false) == "imac" && MacForm.of(model: "Mac14,8", hasInternalBattery: false) == "pro")
check("unknown is a desktop", MacForm.of(model: "Mac99,1", hasInternalBattery: false) == "desktop" && MacForm.of(model: "", hasInternalBattery: false) == "desktop")
check("this Mac reads as one of the six", ["laptop", "mini", "imac", "studio", "pro", "desktop"].contains(MacForm.current))

print("\(passes) passed, \(fails) failed")
exit(fails == 0 ? 0 : 1)
