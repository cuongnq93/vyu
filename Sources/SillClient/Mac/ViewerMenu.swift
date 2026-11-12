import AppKit

/// The Viewer menu in Sill's menu bar while a viewer window is key (docs/superpowers/specs/
/// 2026-11-04-mac-viewer-in-sill-app-design.md §5): Windows… and Apps… (the toolbar's popovers), Desktop, Text
/// Size; the other Mac's Mission Control, App Exposé, Show Desktop and Spaces (kind 28, ViewerGestures), the
/// one sure way to them, since macOS keeps three-finger swipes for itself (§13.6); Capture System Shortcuts;
/// Hide Toolbar and Title Bar (the window's style, ViewerChrome: the one way to it that never hides);
/// Disconnect. Its items have no key equivalent (plan 3's ruling R4): the key monitor sends every ⌘ to the
/// other Mac before a menu sees it. Main thread.
@MainActor
final class ViewerMenu: NSObject, NSMenuItemValidation, NSMenuDelegate {
    private let item = NSMenuItem(title: "Viewer", action: nil, keyEquivalent: "")
    private let textSize = NSMenu(title: "Text Size")

    var onWindows: (() -> Void)?
    var onApps: (() -> Void)?
    var onDesktop: (() -> Void)?
    /// Text Size's choices as the submenu opens (ViewerWindowController.textSizeChoices).
    var textSizeChoices: (() -> (detents: [Double], position: Double, selectable: Bool))?
    var onTextScale: ((Double?) -> Void)?
    /// Whether the gestures work now (ViewerGestures.available).
    var gesturesAvailable: (() -> Bool)?
    var onGesture: ((ViewerGestures.Item) -> Void)?
    /// Whether a session runs: Windows…, Apps… and Desktop need one.
    var sessionRuns: (() -> Bool)?
    /// The switch changed (SystemShortcutCapture.isOn already holds the new value).
    var onCaptureChange: (() -> Void)?
    /// The window's style changed (ViewerChrome.isFullWindow already holds the new value).
    var onChromeChange: (() -> Void)?
    var onDisconnect: (() -> Void)?

    override init() {
        super.init()
        let menu = NSMenu(title: "Viewer")
        add("Windows…", #selector(windows(_:)), to: menu)
        add("Apps…", #selector(apps(_:)), to: menu)
        add("Desktop", #selector(desktop(_:)), to: menu)
        let size = menu.addItem(withTitle: "Text Size", action: nil, keyEquivalent: "")
        textSize.delegate = self
        size.submenu = textSize
        menu.addItem(.separator())
        for g in ViewerGestures.Item.allCases {
            let item = add(ViewerGestures.title(g), #selector(gesture(_:)), to: menu)
            item.representedObject = g.rawValue
        }
        menu.addItem(.separator())
        add("Capture System Shortcuts", #selector(toggleCapture(_:)), to: menu)
        add(ViewerChrome.switchTitle, #selector(toggleChrome(_:)), to: menu)
        menu.addItem(.separator())
        add("Disconnect", #selector(disconnect(_:)), to: menu)
        item.submenu = menu
    }

    @discardableResult
    private func add(_ title: String, _ action: Selector, to menu: NSMenu) -> NSMenuItem {
        let item = menu.addItem(withTitle: title, action: action, keyEquivalent: "")
        item.target = self
        return item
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

    @objc private func windows(_ sender: NSMenuItem) { onWindows?() }
    @objc private func apps(_ sender: NSMenuItem) { onApps?() }
    @objc private func desktop(_ sender: NSMenuItem) { onDesktop?() }

    @objc private func gesture(_ sender: NSMenuItem) {
        guard let raw = sender.representedObject as? String, let g = ViewerGestures.Item(rawValue: raw) else { return }
        onGesture?(g)
    }

    @objc private func toggleCapture(_ sender: NSMenuItem) {
        SystemShortcutCapture.isOn.toggle()
        onCaptureChange?()
    }

    @objc private func toggleChrome(_ sender: NSMenuItem) {
        ViewerChrome.isFullWindow.toggle()
        onChromeChange?()
    }

    @objc private func disconnect(_ sender: NSMenuItem) {
        onDisconnect?()
    }

    @objc private func choseTextSize(_ sender: NSMenuItem) {
        onTextScale?(TextSizeMenu.scale(of: sender))
    }

    /// Text Size, built afresh as it opens (TextSizeMenu, the toolbar's own).
    func menuNeedsUpdate(_ menu: NSMenu) {
        TextSizeMenu.fill(menu, keepingFirst: false, choices: textSizeChoices?(), target: self, action: #selector(choseTextSize(_:)))
    }

    func validateMenuItem(_ menuItem: NSMenuItem) -> Bool {
        switch menuItem.action {
        case #selector(toggleCapture(_:)):
            menuItem.state = SystemShortcutCapture.isOn ? .on : .off
            return true
        case #selector(toggleChrome(_:)):
            menuItem.state = ViewerChrome.isFullWindow ? .on : .off
            return true
        case #selector(gesture(_:)):
            return gesturesAvailable?() ?? false
        case #selector(windows(_:)), #selector(apps(_:)), #selector(desktop(_:)):
            return sessionRuns?() ?? false
        default:
            return true
        }
    }
}
