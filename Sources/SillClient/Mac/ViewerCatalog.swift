import Foundation
import StreamProtocol

/// What the viewer's Windows and Apps popovers list (docs/superpowers/specs/2026-11-04-mac-viewer-in-sill-app-
/// design.md §5), as the iPad's Apps drawer lists it (StreamScreen's `openApps`, `closedApps` and `show`): the
/// open apps grouped from the Mac's window list in its order, then the installed apps that are not open, by
/// name; a search keeps the names that contain it, whatever the case; an open app shows its first window, or
/// the next one while one of its windows streams. Pure: Tests/checks/mac-input.
enum ViewerCatalog {
    /// An app with windows on the Mac, in the window list's order.
    struct OpenApp: Equatable {
        let bundleID: String
        let name: String
        let windows: [WindowInfo]
    }

    /// Whether `name` is kept by the search `query`: an empty one keeps everything.
    static func matches(_ name: String, query: String) -> Bool {
        let q = query.trimmingCharacters(in: .whitespaces)
        return q.isEmpty || name.range(of: q, options: .caseInsensitive) != nil
    }

    /// The open apps, each with its windows, first seen first.
    static func openApps(_ windows: [WindowInfo], query: String) -> [OpenApp] {
        var order: [String] = []
        var grouped: [String: [WindowInfo]] = [:]
        for w in windows {
            if grouped[w.bundleID] == nil { order.append(w.bundleID) }
            grouped[w.bundleID, default: []].append(w)
        }
        return order.compactMap { id -> OpenApp? in
            guard let ws = grouped[id], let first = ws.first else { return nil }
            return OpenApp(bundleID: id, name: first.appName, windows: ws)
        }.filter { matches($0.name, query: query) }
    }

    /// The installed apps with no window open, by name as Finder sorts them.
    static func closedApps(_ installed: [AppInfo], windows: [WindowInfo], query: String) -> [AppInfo] {
        let open = Set(windows.map(\.bundleID))
        return installed.filter { !open.contains($0.bundleID) && matches($0.name, query: query) }
            .sorted { $0.name.localizedStandardCompare($1.name) == .orderedAscending }
    }

    /// The window a click on an open app picks: its first, or the one after the window of it that streams.
    static func windowToShow(_ app: OpenApp, active: StreamSource) -> UInt32? {
        guard let first = app.windows.first else { return nil }
        if case .window(let id) = active, let i = app.windows.firstIndex(where: { $0.id == id }) {
            return app.windows[(i + 1) % app.windows.count].id
        }
        return first.id
    }
}
