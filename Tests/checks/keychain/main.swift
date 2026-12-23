import Foundation

// Checks IdentityStorePlan.choose (docs/keychain-plan.md §4): which identity store the menu-bar host
// uses for every combination of the four launch facts. The one rule that carries the hardening: an
// entitled real Sill.app uses the data-protection keychain and never the legacy one; an unentitled
// real Sill.app uses the legacy keychain; a test host (synthetic, or the bare binary) never touches
// a keychain. Pure, so it runs with no bundle, signature or keychain.

var failures = 0
func check(_ desc: String, _ got: IdentityStoreChoice, _ want: IdentityStoreChoice) {
    if got == want { return }
    failures += 1
    print("FAIL: \(desc): got \(got), want \(want)")
}

let group = "XGUSCP933D.io.github.cuongnq93.sill.mac"

// A real Sill.app (bundled, not synthetic).
check("entitled real app → data-protection under its group",
      IdentityStorePlan.choose(bundled: true, synthetic: false, entitledAccessGroup: group, testRemoteDir: nil),
      .dataProtection(accessGroup: group))
check("entitled app carries the exact access group",
      IdentityStorePlan.choose(bundled: true, synthetic: false, entitledAccessGroup: "HG877AGTQ7.io.github.cuongnq93.sill.mac", testRemoteDir: nil),
      .dataProtection(accessGroup: "HG877AGTQ7.io.github.cuongnq93.sill.mac"))
check("unentitled real app → legacy login keychain",
      IdentityStorePlan.choose(bundled: true, synthetic: false, entitledAccessGroup: nil, testRemoteDir: nil),
      .legacy)
check("an empty entitlement is no entitlement → legacy",
      IdentityStorePlan.choose(bundled: true, synthetic: false, entitledAccessGroup: "", testRemoteDir: nil),
      .legacy)
check("a real app ignores SILL_TEST_REMOTE_DIR (entitled)",
      IdentityStorePlan.choose(bundled: true, synthetic: false, entitledAccessGroup: group, testRemoteDir: "/tmp/x"),
      .dataProtection(accessGroup: group))
check("a real app ignores SILL_TEST_REMOTE_DIR (unentitled)",
      IdentityStorePlan.choose(bundled: true, synthetic: false, entitledAccessGroup: nil, testRemoteDir: "/tmp/x"),
      .legacy)

// Sill.app run with --synthetic is a test host: never a keychain, even if somehow entitled, and it
// ignores SILL_TEST_REMOTE_DIR (only the bare binary takes the file store).
check("Sill.app --synthetic → memory, never a keychain",
      IdentityStorePlan.choose(bundled: true, synthetic: true, entitledAccessGroup: group, testRemoteDir: nil),
      .memory)
check("Sill.app --synthetic ignores the test directory",
      IdentityStorePlan.choose(bundled: true, synthetic: true, entitledAccessGroup: nil, testRemoteDir: "/tmp/x"),
      .memory)

// The bare SillMenuBar binary (not bundled).
check("bare binary → memory",
      IdentityStorePlan.choose(bundled: false, synthetic: false, entitledAccessGroup: nil, testRemoteDir: nil),
      .memory)
check("bare binary ignores an entitlement it should never have → memory",
      IdentityStorePlan.choose(bundled: false, synthetic: false, entitledAccessGroup: group, testRemoteDir: nil),
      .memory)
check("bare binary, not synthetic, with a test dir → still memory (the file store is --synthetic only)",
      IdentityStorePlan.choose(bundled: false, synthetic: false, entitledAccessGroup: nil, testRemoteDir: "/tmp/x"),
      .memory)
check("bare --synthetic with a test dir → the file store",
      IdentityStorePlan.choose(bundled: false, synthetic: true, entitledAccessGroup: nil, testRemoteDir: "/tmp/x"),
      .testDirectory("/tmp/x"))
check("bare --synthetic without a test dir → memory",
      IdentityStorePlan.choose(bundled: false, synthetic: true, entitledAccessGroup: nil, testRemoteDir: nil),
      .memory)

// Where Sill.app's client keeps this Mac's device key (IdentityStorePlan.deviceKey): the keychain the
// host's identity uses for a real Sill.app, never a keychain for a test.
func checkKey(_ desc: String, _ got: DeviceKeyChoice, _ want: DeviceKeyChoice) {
    if got == want { return }
    failures += 1
    print("FAIL: \(desc): got \(got), want \(want)")
}
checkKey("Sill.app → the login keychain",
         IdentityStorePlan.deviceKey(bundled: true, synthetic: false, entitledAccessGroup: nil, testDeviceDir: nil),
         .keychain(accessGroup: nil))
checkKey("entitled Sill.app → the data-protection keychain under its group",
         IdentityStorePlan.deviceKey(bundled: true, synthetic: false, entitledAccessGroup: group, testDeviceDir: nil),
         .keychain(accessGroup: group))
checkKey("an empty entitlement is none",
         IdentityStorePlan.deviceKey(bundled: true, synthetic: false, entitledAccessGroup: "", testDeviceDir: nil),
         .keychain(accessGroup: nil))
checkKey("Sill.app ignores a test folder",
         IdentityStorePlan.deviceKey(bundled: true, synthetic: false, entitledAccessGroup: nil, testDeviceDir: "/tmp/d"),
         .keychain(accessGroup: nil))
checkKey("Sill.app --synthetic → memory",
         IdentityStorePlan.deviceKey(bundled: true, synthetic: true, entitledAccessGroup: group, testDeviceDir: nil),
         .memory)
checkKey("Sill.app --synthetic ignores a test folder",
         IdentityStorePlan.deviceKey(bundled: true, synthetic: true, entitledAccessGroup: nil, testDeviceDir: "/tmp/d"),
         .memory)
checkKey("the bare binary → memory",
         IdentityStorePlan.deviceKey(bundled: false, synthetic: false, entitledAccessGroup: nil, testDeviceDir: nil),
         .memory)
checkKey("the bare binary, not synthetic, ignores a test folder",
         IdentityStorePlan.deviceKey(bundled: false, synthetic: false, entitledAccessGroup: nil, testDeviceDir: "/tmp/d"),
         .memory)
checkKey("bare --synthetic with a test folder → the folder",
         IdentityStorePlan.deviceKey(bundled: false, synthetic: true, entitledAccessGroup: nil, testDeviceDir: "/tmp/d"),
         .testDirectory("/tmp/d"))
checkKey("bare --synthetic with an empty folder → memory",
         IdentityStorePlan.deviceKey(bundled: false, synthetic: true, entitledAccessGroup: nil, testDeviceDir: ""),
         .memory)
checkKey("the bare binary with an entitlement → still memory",
         IdentityStorePlan.deviceKey(bundled: false, synthetic: false, entitledAccessGroup: group, testDeviceDir: nil),
         .memory)

if failures == 0 {
    print("keychain: every case passed (IdentityStorePlan.choose)")
    exit(0)
} else {
    print("keychain: \(failures) FAILED")
    exit(1)
}
