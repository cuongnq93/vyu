import Foundation
import Security
import StreamProtocol

/// Where this Mac's device key lives (DeviceIdentity), as SillMenuBar decides at launch
/// (IdentityStorePlan.deviceKey): Sill.app's in a keychain, a test's never in one.
package enum DeviceKeyStore: Equatable {
    /// Sill.app: the login keychain (nil), or the data-protection keychain under this group (an entitled build).
    case keychain(accessGroup: String?)
    /// A test: the key lives as long as the process.
    case memory
    /// TEST ONLY (SILL_TEST_DEVICE_DIR): a folder, so a test pairs once and connects again after a relaunch.
    case directory(String)
}

/// The device key of a run that keeps it off every keychain (DeviceKeyStore's memory and directory): the
/// bare SillMenuBar binary, which must never write the login keychain, where Sill.app's own key lives under
/// the same tag (`-SillForgetMacs 1` deletes the key). DeviceIdentity calls it under its lock.
final class DeviceKeyFile {
    struct Failure: Error, CustomStringConvertible {
        let description: String
    }

    /// The key's file; nil in memory.
    private let file: URL?
    private var key: SecKey?

    /// Nil for a keychain store.
    init?(store: DeviceKeyStore) {
        switch store {
        case .keychain: return nil
        case .memory: file = nil
        case .directory(let path): file = URL(fileURLWithPath: path).appendingPathComponent("device-key")
        }
    }

    /// The key, when this run made one or the folder holds one.
    func existing() -> SecKey? {
        if let key { return key }
        guard let file, let data = try? Data(contentsOf: file) else { return nil }
        key = RemoteKey.importPrivate(data)
        return key
    }

    /// The key, made now when there is none, and written to the folder (0600 in a 0700 folder).
    func loadOrCreate() throws -> SecKey {
        if let key = existing() { return key }
        guard let made = RemoteKey.generate() else { throw Failure(description: "no P-256 key could be made") }
        if let file {
            guard let data = RemoteKey.export(made) else { throw Failure(description: "the key could not be exported") }
            let folder = file.deletingLastPathComponent()
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true,
                                                    attributes: [.posixPermissions: 0o700])
            // A folder that already exists keeps its mode through createDirectory.
            try FileManager.default.setAttributes([.posixPermissions: 0o700], ofItemAtPath: folder.path)
            // As FileIdentityStore.writePrivate does (SillHostCore, not importable here): 0600 from the
            // file's creation, then an atomic rename, so the key is never readable by others.
            let tmp = folder.appendingPathComponent(".\(file.lastPathComponent).\(getpid()).tmp")
            try? FileManager.default.removeItem(at: tmp)
            guard FileManager.default.createFile(atPath: tmp.path, contents: data, attributes: [.posixPermissions: 0o600]) else {
                throw Failure(description: "could not write \(tmp.path)")
            }
            guard rename(tmp.path, file.path) == 0 else {
                try? FileManager.default.removeItem(at: tmp)
                throw Failure(description: "could not replace \(file.path)")
            }
        }
        key = made
        return made
    }

    /// The key goes, from the folder too (`-SillForgetMacs 1`).
    func forget() {
        key = nil
        if let file { try? FileManager.default.removeItem(at: file) }
    }

    /// Where it is, for the viewer's log line.
    var summary: String {
        file.map { "in the test folder \($0.deletingLastPathComponent().path)" } ?? "in memory for this run"
    }
}
