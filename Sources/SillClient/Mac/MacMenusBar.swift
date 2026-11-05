import AppKit
import StreamProtocol

/// The other Mac's menus in this Mac's menu bar while a viewer window is key (kinds 24, 25 and 27;
/// docs/superpowers/specs/2026-11-04-mac-viewer-in-sill-app-design.md §5): Sill | the streamed app's menus |
/// Viewer | Window, Sill's own Edit taken out meanwhile (its ⌘C and the rest go to the other Mac anyway, through
/// the key monitor) and put back after. Built from the top level the Mac sends (`client.menus.top`,
/// MacMenuState), again whenever it changes (MacMenuHub's `onChange`), never while one of these menus is open
/// (once it closes). Each menu is read from the Mac as it opens, fresh every time, as the iPad's bar does
/// (MacMenuElements): one disabled "Loading…" row until the answer, then its rows (MacMenuLoader). A row
/// chosen is pressed on the Mac (`pressMenuItem`). No key equivalent ever, so no key reaches a menu of the Mac's
/// that a key equivalent search would open (plan 3's ruling R4): the shortcut shows as text after the title.
/// The answers come on the main queue, which the menu's tracking runs in its common modes, so an open menu
/// fills while it shows. Main thread.
@MainActor
final class MacMenusBar: NSObject {
    private weak var client: StreamClient?
    /// The Mac's menus' items, in the bar while `installed`.
    private var items: [NSMenuItem] = []
    private var loaders: [MacMenuLoader] = []
    private var installed = false
    /// Sill's Edit menu while it is out of the bar, and where it was.
    private var edit: (item: NSMenuItem, index: Int)?
    /// The Mac's menus open now, and a rebuild that waits for them to close.
    private var open = 0
    private var rebuildDue = false
    private var lastTop: MacMenuState.Top?

    init(client: StreamClient) {
        self.client = client
        super.init()
        rebuild()
    }

    /// The window became key: the Mac's menus after Sill's own, Sill's Edit out.
    func install() {
        guard !installed, let main = NSApp.mainMenu else { return }
        if rebuildDue { rebuild() }  // not yet installed: builds the items, inserts nothing
        installed = true
        if let i = main.items.firstIndex(where: { $0.submenu?.title == "Edit" && !items.contains($0) }) {
            edit = (main.items[i], i)
            main.removeItem(at: i)
        }
        insert(into: main)
    }

    /// The window is no longer key: the bar as it was.
    func remove() {
        guard installed, let main = NSApp.mainMenu else { return }
        installed = false
        // A menu open as the window resigns key may never say it closed: start fresh at the next install.
        open = 0
        for item in items where main.index(of: item) >= 0 { main.removeItem(item) }
        if let edit {
            main.insertItem(edit.item, at: min(edit.index, main.numberOfItems))
            self.edit = nil
        }
    }

    /// The top level changed, or the session ended (MacMenuHub): the items again, unless one is open.
    func rebuild() {
        guard open == 0 else { rebuildDue = true; return }
        rebuildDue = false
        guard let client else { return }
        let top = client.menus.top
        if ClientHost.facts.testHooks, top != lastTop, top.version != nil {
            let n = top.menus.count
            ClientHost.log("Viewer: menus: \(top.app ?? "no app"), \(n) menu\(n == 1 ? "" : "s") (version \(top.version.map(String.init) ?? "?"))"
                           + (top.stale ? ", not answering" : "") + (top.note.map { ": \($0)" } ?? ""))
        }
        lastTop = top
        let main = installed ? NSApp.mainMenu : nil
        if let main { for item in items where main.index(of: item) >= 0 { main.removeItem(item) } }
        loaders = []
        items = []
        if let version = top.version {
            for row in top.menus where row.id != nil {
                let item = NSMenuItem(title: row.title, action: nil, keyEquivalent: "")
                let loader = MacMenuLoader(row: row, topLevelVersion: version, client: client, bar: self)
                item.submenu = loader.menu
                item.isEnabled = row.enabled
                loaders.append(loader)
                items.append(item)
            }
            // A Mac that sends no menus but a note (no Accessibility for Sill there): one menu that says so.
            if top.menus.isEmpty, let note = top.note {
                let item = NSMenuItem(title: top.app ?? "Menus", action: nil, keyEquivalent: "")
                let menu = NSMenu(title: item.title)
                menu.addItem(MacMenuLoader.words(note))
                item.submenu = menu
                items.append(item)
            }
        }
        if let main { insert(into: main) }
    }

    private func insert(into main: NSMenu) {
        for (i, item) in items.enumerated() { main.insertItem(item, at: min(1 + i, main.numberOfItems)) }
    }

    fileprivate func menuOpened() { open += 1 }
    fileprivate func menuClosed() {
        open = max(0, open - 1)
        // One turn later: AppKit sends menuDidClose before the chosen item's action, and a rebuild now would free
        // the loader that is the item's (weak) target, losing the press.
        DispatchQueue.main.async { [weak self] in
            MainActor.assumeIsolated {
                guard let self, self.open == 0, self.rebuildDue else { return }
                self.rebuild()
            }
        }
    }
}

/// One of the Mac's menus as an NSMenu: "Loading…" while closed and until its answer, its rows once the Mac
/// answers, read again at every opening (StreamClient.fetchTopMenu for the bar's menus, fetchMenu for a
/// submenu, each settled once: an answer, the timeout's words, "Not connected."). Main thread.
@MainActor
private final class MacMenuLoader: NSObject, NSMenuDelegate {
    let menu: NSMenu
    private let row: MacMenuState.Row
    /// The top level's version for one of the bar's menus (it asks by its title if the top level has moved
    /// since: MacMenuState rule 11); nil for a submenu, which asks in its row's version.
    private let topLevelVersion: Int?
    private weak var client: StreamClient?
    private weak var bar: MacMenusBar?
    /// This menu's openings: an answer for an earlier one is dropped.
    private var opening = 0
    private var isOpen = false
    /// The submenus of the rows shown now.
    private var children: [MacMenuLoader] = []

    init(row: MacMenuState.Row, topLevelVersion: Int?, client: StreamClient, bar: MacMenusBar?) {
        self.row = row
        self.topLevelVersion = topLevelVersion
        self.client = client
        self.bar = bar
        menu = NSMenu(title: row.title)
        super.init()
        menu.autoenablesItems = false
        menu.delegate = self
        showLoading()
    }

    func menuWillOpen(_ menu: NSMenu) {
        isOpen = true
        bar?.menuOpened()
        opening += 1
        let mine = opening
        showLoading()
        guard let client else { show(.message(MacMenuState.notConnected)); return }
        let done: (MacMenuState.Content) -> Void = { [weak self] content in
            guard let self, self.isOpen, self.opening == mine else { return }
            self.show(content)
        }
        if let version = topLevelVersion, let id = row.id {
            client.fetchTopMenu(id: id, title: row.title, builtVersion: version, completion: done)
        } else {
            client.fetchMenu(row, completion: done)
        }
    }

    func menuDidClose(_ menu: NSMenu) {
        isOpen = false
        bar?.menuClosed()
    }

    /// Never a key equivalent here: AppKit would otherwise fill the menu (and so ask the Mac) to look for one
    /// at every key Sill's menus see.
    func menuHasKeyEquivalent(_ menu: NSMenu, for event: NSEvent, target: AutoreleasingUnsafeMutablePointer<AnyObject?>,
                              action: UnsafeMutablePointer<Selector?>) -> Bool { false }

    private func showLoading() {
        menu.removeAllItems()
        children = []
        menu.addItem(Self.words("Loading…"))
    }

    /// The rows: sections between separators, a mark as the item's state, a disabled row dimmed, a note as
    /// words, a submenu with its own loader, the Mac's shortcut as text after the title.
    private func show(_ content: MacMenuState.Content) {
        menu.removeAllItems()
        children = []
        switch content {
        case .message(let text):
            menu.addItem(Self.words(text))
        case .sections(let sections, _):
            let tab = Self.tabStop(sections.flatMap { $0 })
            for (i, section) in sections.enumerated() {
                if i > 0 { menu.addItem(.separator()) }
                for r in section { menu.addItem(item(r, tab: tab)) }
            }
        }
    }

    private func item(_ r: MacMenuState.Row, tab: CGFloat) -> NSMenuItem {
        switch r.kind {
        case .note:
            return Self.words(r.title)
        case .submenu:
            let item = NSMenuItem(title: r.title, action: nil, keyEquivalent: "")
            guard r.enabled, r.id != nil, let client else { item.isEnabled = false; return item }
            let child = MacMenuLoader(row: r, topLevelVersion: nil, client: client, bar: bar)
            children.append(child)
            item.submenu = child.menu
            return item
        case .item:
            let item = NSMenuItem(title: r.title, action: #selector(choose(_:)), keyEquivalent: "")
            item.target = self
            item.representedObject = RowBox(r)
            item.isEnabled = r.enabled
            switch r.mark {
            case .off: item.state = .off
            case .on: item.state = .on
            case .mixed: item.state = .mixed
            }
            if let key = r.key { item.attributedTitle = Self.title(r.title, key: key, tab: tab) }
            return item
        }
    }

    @objc private func choose(_ sender: NSMenuItem) {
        guard let box = sender.representedObject as? RowBox else { return }
        client?.pressMenuItem(box.row)
    }

    /// Words in a menu: disabled, never chosen.
    static func words(_ text: String) -> NSMenuItem {
        let item = NSMenuItem(title: text, action: nil, keyEquivalent: "")
        item.isEnabled = false
        return item
    }

    /// The title, a tab, then the shortcut in the secondary colour at a right tab stop: the menu's widest title
    /// and shortcut side by side, 24 pt apart, so every shortcut ends at one edge as AppKit draws its own.
    static func title(_ title: String, key: String, tab: CGFloat) -> NSAttributedString {
        let font = NSFont.menuFont(ofSize: 0)
        let style = NSMutableParagraphStyle()
        style.tabStops = [NSTextTab(textAlignment: .right, location: tab, options: [:])]
        let s = NSMutableAttributedString(string: title, attributes: [.font: font, .paragraphStyle: style])
        s.append(NSAttributedString(string: "\t" + key, attributes: [.font: font, .paragraphStyle: style,
                                                                     .foregroundColor: NSColor.secondaryLabelColor]))
        return s
    }

    static func tabStop(_ rows: [MacMenuState.Row]) -> CGFloat {
        let font = NSFont.menuFont(ofSize: 0)
        func width(_ s: String) -> CGFloat { (s as NSString).size(withAttributes: [.font: font]).width }
        let titles = rows.map { width($0.title) }.max() ?? 0
        let keys = rows.compactMap { $0.key.map(width) }.max() ?? 0
        return ceil(titles + 24 + keys)
    }
}

/// A row on an NSMenuItem (its `representedObject`).
private final class RowBox: NSObject {
    let row: MacMenuState.Row
    init(_ row: MacMenuState.Row) { self.row = row }
}
