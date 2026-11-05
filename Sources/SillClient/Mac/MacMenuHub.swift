import Foundation

/// What StreamClient says when the Mac's menus changed: a new top level, a menu asked for that the
/// top level no longer has, the session's end (`MacMenuHub.shared.menusChanged`). On iOS the hub of that
/// name rebuilds the iPad's menu bar; Sill.app's viewer rebuilds the other Mac's menus in this Mac's menu
/// bar from `onChange` (ViewerWindowController, MacMenusBar.rebuild). Main thread.
final class MacMenuHub {
    static let shared = MacMenuHub()
    var onChange: ((StreamClient) -> Void)?
    func menusChanged(_ client: StreamClient) { onChange?(client) }
}
