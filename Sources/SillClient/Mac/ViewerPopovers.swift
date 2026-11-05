import SwiftUI
import StreamProtocol

/// The toolbar's Windows popover (docs/superpowers/specs/2026-11-04-mac-viewer-in-sill-app-design.md §5): the
/// Desktop, then every window of the other Mac in this Mac's arrangement (StreamClient.orderedWindows, the
/// iPad's bar's), each with its thumbnail and its app's icon, the one streaming marked. A click streams it; a
/// right click offers its window's buttons on the other Mac (kind 15): Close, Minimize, Full Screen.
struct ViewerWindowsView: View {
    @ObservedObject var client: StreamClient
    /// The popover goes once a choice is made.
    let done: () -> Void

    private let columns = [GridItem(.adaptive(minimum: 150, maximum: 190), spacing: 12)]

    var body: some View {
        ScrollView {
            LazyVGrid(columns: columns, alignment: .leading, spacing: 12) {
                cell(title: "Desktop", subtitle: client.macName, picture: nil, icon: nil, placeholder: "menubar.dock.rectangle",
                     active: client.active == .desktop) {
                    client.select(.desktop)
                    done()
                }
                ForEach(client.orderedWindows) { w in
                    cell(title: w.title.isEmpty ? w.appName : w.title, subtitle: w.appName, picture: client.thumbnails[w.id],
                         icon: client.icons[w.bundleID], placeholder: "macwindow", active: client.active == .window(w.id)) {
                        client.select(.window(w.id))
                        done()
                    }
                    .contextMenu {
                        Button("Close") { client.command(.close, window: w.id) }
                        Button("Minimize") { client.command(.minimize, window: w.id) }
                        Button("Full Screen") { client.command(.fullScreen, window: w.id) }
                    }
                }
            }
            .padding(12)
        }
        .frame(width: 520, height: 380)
    }

    private func cell(title: String, subtitle: String, picture: NSImage?, icon: NSImage?, placeholder: String, active: Bool,
                      pick: @escaping () -> Void) -> some View {
        Button(action: pick) {
            VStack(alignment: .leading, spacing: 6) {
                ZStack {
                    RoundedRectangle(cornerRadius: 6).fill(Color.black.opacity(0.8))
                    if let picture {
                        Image(nsImage: picture).resizable().aspectRatio(contentMode: .fit)
                    } else {
                        Image(systemName: placeholder)
                            .font(.system(size: 28)).foregroundStyle(.secondary)
                    }
                }
                .frame(height: 96)
                .overlay(RoundedRectangle(cornerRadius: 6).strokeBorder(active ? Color.accentColor : .clear, lineWidth: 2))
                HStack(spacing: 6) {
                    if let icon { Image(nsImage: icon).resizable().frame(width: 16, height: 16) }
                    Text(title).lineLimit(1).truncationMode(.middle)
                }
                Text(subtitle).font(.caption).foregroundStyle(.secondary).lineLimit(1)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(active ? "\(title), streaming" : title)
    }
}

/// The toolbar's Apps popover (§5): a search field, the other Mac's open apps, then its installed apps
/// (ViewerCatalog). A click on an open app streams its first window, or its next while one of its windows
/// streams; on an installed app, the other Mac opens it and streams its first window (StreamClient.launch).
struct ViewerAppsView: View {
    @ObservedObject var client: StreamClient
    let done: () -> Void
    @State private var search = ""
    @FocusState private var searching: Bool

    var body: some View {
        let open = ViewerCatalog.openApps(client.windows, query: search)
        let closed = ViewerCatalog.closedApps(client.apps, windows: client.windows, query: search)
        VStack(alignment: .leading, spacing: 8) {
            TextField("Search", text: $search)
                .textFieldStyle(.roundedBorder)
                .focused($searching)
            List {
                if !open.isEmpty {
                    Section("Open") {
                        ForEach(open, id: \.bundleID) { app in
                            row(app.name, bundleID: app.bundleID) {
                                if let id = ViewerCatalog.windowToShow(app, active: client.active) { client.select(.window(id)) }
                                done()
                            }
                        }
                    }
                }
                if !closed.isEmpty {
                    Section("Apps") {
                        ForEach(closed) { app in
                            row(app.name, bundleID: app.bundleID) {
                                client.launch(bundleID: app.bundleID)
                                done()
                            }
                        }
                    }
                }
                if open.isEmpty && closed.isEmpty {
                    Text(search.isEmpty ? "No apps yet." : "No app matches.").foregroundStyle(.secondary)
                }
            }
            .listStyle(.inset)
        }
        .padding(12)
        .frame(width: 320, height: 440)
        .onAppear { searching = true }
    }

    private func row(_ name: String, bundleID: String, pick: @escaping () -> Void) -> some View {
        Button(action: pick) {
            HStack(spacing: 8) {
                if let icon = client.icons[bundleID] {
                    Image(nsImage: icon).resizable().frame(width: 20, height: 20)
                } else {
                    Image(systemName: "app").frame(width: 20, height: 20).foregroundStyle(.secondary)
                }
                Text(name)
                Spacer()
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}
