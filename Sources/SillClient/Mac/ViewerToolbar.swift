import AppKit
import StreamProtocol

/// The viewer window's toolbar (docs/superpowers/specs/2026-11-04-mac-viewer-in-sill-app-design.md §5):
/// Windows, Apps and Desktop at the leading end; Text Size, Settings and Disconnect at the trailing end. Its
/// controls never take the keyboard from the picture (plan 3's ruling R1): each refuses first responder, and
/// the popovers they open give it back as they close (ViewerWindowController), so a click here and a key after
/// it reach the other Mac. It hides with the menu bar in full screen (the controller's presentation options).
/// Main thread.
@MainActor
final class ViewerToolbar: NSObject, NSToolbarDelegate, NSMenuDelegate {
    enum Item: String, CaseIterable {
        case windows, apps, desktop, textSize, settings, disconnect

        var identifier: NSToolbarItem.Identifier { NSToolbarItem.Identifier("io.github.cuongnq93.sill.viewer.\(rawValue)") }

        var title: String {
            switch self {
            case .windows: return "Windows"
            case .apps: return "Apps"
            case .desktop: return "Desktop"
            case .textSize: return "Text Size"
            case .settings: return "Settings"
            case .disconnect: return "Disconnect"
            }
        }

        var symbol: String {
            switch self {
            case .windows: return "macwindow.on.rectangle"
            case .apps: return "square.grid.2x2"
            case .desktop: return "menubar.dock.rectangle"
            case .textSize: return "textformat.size"
            case .settings: return "gearshape"
            case .disconnect: return "eject"
            }
        }
    }

    /// The items in the order shown, a flexible space between the two ends.
    static let leading: [Item] = [.windows, .apps, .desktop]
    static let trailing: [Item] = [.textSize, .settings, .disconnect]
    private static var order: [NSToolbarItem.Identifier] {
        leading.map(\.identifier) + [.flexibleSpace] + trailing.map(\.identifier)
    }
    /// "Windows, Apps, Desktop, Text Size, Settings, Disconnect": the log's line when the window is made.
    static var titles: String { (leading + trailing).map(\.title).joined(separator: ", ") }

    /// A button pressed (all but Text Size), with the view a popover hangs from.
    var onPress: ((Item, NSView) -> Void)?
    /// Text Size's menu as it opens: the detents to offer, the one that shows, and whether Aa works now
    /// (TextScale, ViewerWindowController.textSizeChoices).
    var textSizeChoices: (() -> (detents: [Double], position: Double, selectable: Bool))?
    /// A Text Size picked: its scale, nil for Off.
    var onTextScale: ((Double?) -> Void)?
    /// Whether a session runs. Windows, Apps, Desktop and Settings act on one and wait for it, as the Viewer
    /// menu's Windows…, Apps… and Desktop do: during a reconnect, Settings would say to update Sill on the Mac
    /// once its 2 s ran out, and a Desktop picked then would hold back the one the next session asks for by
    /// itself. Text Size says for itself, as its menu opens (TextScale.selectable); Disconnect always works.
    var sessionRuns = false {
        didSet { for (kind, item) in items { enable(item, kind) } }
    }
    private static let needSession: Set<Item> = [.windows, .apps, .desktop, .settings]

    let toolbar = NSToolbar(identifier: "io.github.cuongnq93.sill.viewer")
    private var buttons: [Item: NSButton] = [:]
    private var items: [Item: NSToolbarItem] = [:]
    private let textSize = NSPopUpButton(frame: .zero, pullsDown: true)

    override init() {
        super.init()
        toolbar.delegate = self
        toolbar.displayMode = .iconOnly
        toolbar.allowsUserCustomization = false
        textSize.bezelStyle = .toolbar
        textSize.refusesFirstResponder = true
        textSize.setAccessibilityLabel(Item.textSize.title)
        textSize.menu?.delegate = self
        textSize.menu?.autoenablesItems = false
        textSize.addItem(withTitle: "Aa")      // a pull-down's title, never chosen
    }

    /// The view a button of `item` shows in, for a popover that hangs from it, while it is on screen.
    func view(of item: Item) -> NSView? {
        let view: NSView? = item == .textSize ? textSize : buttons[item]
        guard let view, let window = view.window, window.isVisible else { return nil }
        return view
    }

    /// Whether `menu` is the toolbar's own (Text Size's pull-down): while it tracks, the full-window style's
    /// toolbar stays over the picture (ViewerChrome.Bar).
    func owns(_ menu: NSMenu) -> Bool { menu === textSize.menu }

    // MARK: NSToolbarDelegate

    func toolbarDefaultItemIdentifiers(_ toolbar: NSToolbar) -> [NSToolbarItem.Identifier] { Self.order }
    func toolbarAllowedItemIdentifiers(_ toolbar: NSToolbar) -> [NSToolbarItem.Identifier] { Self.order }

    func toolbar(_ toolbar: NSToolbar, itemForItemIdentifier itemIdentifier: NSToolbarItem.Identifier,
                 willBeInsertedIntoToolbar flag: Bool) -> NSToolbarItem? {
        guard let kind = Item.allCases.first(where: { $0.identifier == itemIdentifier }) else { return nil }
        let item = NSToolbarItem(itemIdentifier: itemIdentifier)
        item.label = kind.title
        item.paletteLabel = kind.title
        item.toolTip = kind.title
        item.view = kind == .textSize ? textSize : button(kind)
        // Enabled by `sessionRuns` alone: the toolbar's own validation never turns them back on.
        item.autovalidates = false
        items[kind] = item
        enable(item, kind)
        return item
    }

    private func enable(_ item: NSToolbarItem, _ kind: Item) {
        let on = !Self.needSession.contains(kind) || sessionRuns
        item.isEnabled = on
        (item.view as? NSControl)?.isEnabled = on
    }

    private func button(_ kind: Item) -> NSButton {
        if let b = buttons[kind] { return b }
        let image = NSImage(systemSymbolName: kind.symbol, accessibilityDescription: kind.title) ?? NSImage()
        let b = NSButton(image: image, target: self, action: #selector(pressed(_:)))
        b.bezelStyle = .toolbar
        b.refusesFirstResponder = true
        b.tag = Item.allCases.firstIndex(of: kind) ?? 0
        b.setAccessibilityLabel(kind.title)
        buttons[kind] = b
        return b
    }

    @objc private func pressed(_ sender: NSButton) {
        let kind = Item.allCases[sender.tag]
        onPress?(kind, sender)
    }

    // MARK: Text Size

    /// Built afresh as it opens: Off (where TextScale offers it), 0.5× to 1.5×, the one in use checked; all
    /// disabled, with why, while no window streams (TextScale.selectable: the other Mac sizes only a window).
    func menuNeedsUpdate(_ menu: NSMenu) {
        TextSizeMenu.fill(menu, keepingFirst: true, choices: textSizeChoices?(), target: self, action: #selector(choseTextSize(_:)))
    }

    @objc private func choseTextSize(_ sender: NSMenuItem) {
        onTextScale?(TextSizeMenu.scale(of: sender))
    }
}

/// Text Size's items, for the toolbar's pull-down and the Viewer menu's submenu: one per detent
/// (TextScale.detents), the one in use checked, every one disabled while Aa does nothing (TextScale.selectable),
/// with TextScale.unavailableHint after them then.
enum TextSizeMenu {
    @MainActor
    static func fill(_ menu: NSMenu, keepingFirst: Bool, choices: (detents: [Double], position: Double, selectable: Bool)?,
                     target: AnyObject, action: Selector) {
        while menu.numberOfItems > (keepingFirst ? 1 : 0) { menu.removeItem(at: menu.numberOfItems - 1) }
        menu.autoenablesItems = false
        guard let choices else { return }
        for detent in choices.detents {
            let item = NSMenuItem(title: TextScale.title(at: detent), action: action, keyEquivalent: "")
            item.target = target
            item.representedObject = NSNumber(value: detent)
            item.state = detent == choices.position ? .on : .off
            item.isEnabled = choices.selectable
            menu.addItem(item)
        }
        if !choices.selectable {
            menu.addItem(.separator())
            let why = NSMenuItem(title: TextScale.unavailableHint, action: nil, keyEquivalent: "")
            why.isEnabled = false
            menu.addItem(why)
        }
    }

    /// The scale an item stands for: nil for Off.
    @MainActor
    static func scale(of item: NSMenuItem) -> Double? {
        guard let detent = (item.representedObject as? NSNumber)?.doubleValue else { return nil }
        return TextScale.scale(at: detent)
    }
}
