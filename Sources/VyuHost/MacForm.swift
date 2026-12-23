import Foundation
import IOKit.ps

/// What kind of Mac this is (spec §4.7), for kind 18's `form`, from which a device picks the row's
/// symbol. Not the model: Macs from 2022 on say "Mac14,9", which names no kind, and the kind is all a
/// device needs. `of(model:hasInternalBattery:)` is pure (Tests/checks/mac-form); `current` reads this Mac.
enum MacForm {
    static let laptop = "laptop", mini = "mini", imac = "imac", studio = "studio", pro = "pro", desktop = "desktop"

    /// Apple silicon desktops whose model names no kind (Apple's identifiers, 2022 to 2025). A laptop
    /// needs no entry: its internal battery says so.
    static let models: [String: String] = [
        "Mac13,1": studio, "Mac13,2": studio, "Mac14,13": studio, "Mac14,14": studio, "Mac15,14": studio, "Mac16,9": studio,
        "Mac14,3": mini, "Mac14,12": mini, "Mac16,10": mini, "Mac16,11": mini,
        "Mac15,4": imac, "Mac15,5": imac, "Mac16,2": imac, "Mac16,3": imac,
        "Mac14,8": pro,
    ]

    /// An internal battery: a laptop. Else the model's prefix (MacBook, Macmini, iMac, MacPro), else the
    /// table, else a desktop.
    static func of(model: String, hasInternalBattery: Bool) -> String {
        if hasInternalBattery { return laptop }
        if model.hasPrefix("MacBook") { return laptop }
        if model.hasPrefix("Macmini") { return mini }
        if model.hasPrefix("iMac") { return imac }
        if model.hasPrefix("MacPro") { return pro }
        return models[model] ?? desktop
    }

    /// This Mac's: `hw.model` and IOKit's power sources, read once.
    static let current: String = of(model: hardwareModel(), hasInternalBattery: hasInternalBattery())

    static func hardwareModel() -> String {
        var size = 0
        guard sysctlbyname("hw.model", nil, &size, nil, 0) == 0, size > 0 else { return "" }
        var bytes = [CChar](repeating: 0, count: size)
        guard sysctlbyname("hw.model", &bytes, &size, nil, 0) == 0 else { return "" }
        return String(cString: bytes)
    }

    static func hasInternalBattery() -> Bool {
        guard let info = IOPSCopyPowerSourcesInfo()?.takeRetainedValue(),
              let list = IOPSCopyPowerSourcesList(info)?.takeRetainedValue() as? [CFTypeRef] else { return false }
        return list.contains { source in
            guard let d = IOPSGetPowerSourceDescription(info, source)?.takeUnretainedValue() as? [String: Any] else { return false }
            return d[kIOPSTypeKey] as? String == kIOPSInternalBatteryType
        }
    }
}
