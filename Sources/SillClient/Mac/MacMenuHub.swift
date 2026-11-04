import Foundation

/// What StreamClient says when the Mac's menus changed under a menu it was asked for
/// (`MacMenuHub.shared.menusChanged`). On iOS the hub of that name rebuilds the iPad's menu bar;
/// Sill.app's viewer rebuilds its own from `onChange` (plan 3). Main thread.
final class MacMenuHub {
    static let shared = MacMenuHub()
    var onChange: ((StreamClient) -> Void)?
    func menusChanged(_ client: StreamClient) { onChange?(client) }
}
