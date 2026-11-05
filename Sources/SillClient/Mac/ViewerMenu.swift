import AppKit

/// The Viewer menu in Sill's menu bar while a viewer window is key (docs/superpowers/specs/
/// 2026-11-04-mac-viewer-in-sill-app-design.md §5): Capture System Shortcuts and Disconnect for now; plan 3
/// adds the rest. Its items have no ⌘ key: every ⌘ goes to the other Mac. Main thread.
@MainActor
final class ViewerMenu: NSObject, NSMenuItemValidation {
    private let item = NSMenuItem(title: "Viewer", action: nil, keyEquivalent: "")
    /// The switch changed (SystemShortcutCapture.isOn already holds the new value).
    var onCaptureChange: (() -> Void)?
    var onDisconnect: (() -> Void)?

    override init() {
        super.init()
        let menu = NSMenu(title: "Viewer")
        let capture = menu.addItem(withTitle: "Capture System Shortcuts", action: #selector(toggleCapture(_:)), keyEquivalent: "")
        capture.target = self
        menu.addItem(.separator())
        let disconnect = menu.addItem(withTitle: "Disconnect", action: #selector(disconnect(_:)), keyEquivalent: "")
        disconnect.target = self
        item.submenu = menu
    }

    /// Before Sill's Window menu (at the end without one): the last of that name, since the other Mac's menus
    /// (MacMenusBar) often have one too.
    func install() {
        guard let main = NSApp.mainMenu, main.index(of: item) < 0 else { return }
        let at = main.items.lastIndex { $0.submenu?.title == "Window" } ?? main.numberOfItems
        main.insertItem(item, at: at)
    }

    func remove() {
        guard let main = NSApp.mainMenu, main.index(of: item) >= 0 else { return }
        main.removeItem(item)
    }

    @objc private func toggleCapture(_ sender: NSMenuItem) {
        SystemShortcutCapture.isOn.toggle()
        onCaptureChange?()
    }

    @objc private func disconnect(_ sender: NSMenuItem) {
        onDisconnect?()
    }

    func validateMenuItem(_ menuItem: NSMenuItem) -> Bool {
        if menuItem.action == #selector(toggleCapture(_:)) { menuItem.state = SystemShortcutCapture.isOn ? .on : .off }
        return true
    }
}
