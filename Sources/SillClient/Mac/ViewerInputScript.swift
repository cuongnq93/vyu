#if DEBUG
import AppKit
import Network
import StreamProtocol

/// TEST ONLY: `-SillViewerInputScript '<t> <step>; …'`, the bare binary only (ClientHost.facts.testHooks).
/// Input with no hand on this Mac, t seconds after the session's first picture, through the viewer's own entry
/// points; no event is ever posted to this Mac. Steps:
/// - `move X,Y`, `click X,Y`, `rclick X,Y`: fractions of the picture;
/// - `key CODE`: NSEvent key code, down then up; `hold CODE`: down only;
/// - `cmd CODE`: ⌘ down, the key, ⌘ up;
/// - `scroll DY`: a trackpad's gesture of three steps of DY points, then its momentum;
/// - `wheel LINES`: a wheel's lines;
/// - `tagged CODE`: a key carrying this Mac's host's mark, of which nothing may go;
/// - `resign`: a key and the button down, then the keyboard gone; both come up;
/// - `bardrag`: a press on the black bar left of the picture, a drag into it, the release: none of it goes;
/// - `disconnect`: the status menu's Disconnect (MacViewer.disconnect);
/// - `desktop`: the toolbar's Desktop; `aa SCALE|off`: a Text Size picked;
/// - `chrome on|off`: Hide Toolbar and Title Bar switched as the Viewer menu's item switches it, then the
///   window's style logged (ViewerWindowController.styleReport); `chrome report`: the style logged alone;
/// - `set KEY=VALUE`: a Settings control (bitrate, maxFPS, captureScale, prioritizeSpeed, sendAudio; 0 or 1
///   for a switch);
/// - `menu TITLE/TITLE/…`: the Mac's menu item at that path, chosen as a click in the menu bar chooses it,
///   each menu on the way read as it opens; only the test app's menus (Scripts/menufixture.swift, a host
///   with SILL_TEST_MENU_PID): a choice in any other app's menus is made in that app;
/// - `gesture ITEM`: the Viewer menu's gesture (ViewerGestures.Item: missionControl, appExpose, showDesktop,
///   spaceLeft, spaceRight); `swipe DX,DY`: a swipe's deltas as NSEvent gives them;
/// - `copy TEXT`: TEXT copied on this Mac (onto the viewer's test pasteboard, MacBoard), then the window
///   becoming key, which a test window never does; `becomekey`: the window becoming key alone;
/// - `cancelfiles`: the Settings popover's Cancel under a copy's files (ClipboardFiles, issue #5);
///   `menubar`: the menu bar the window installs as it becomes key (the other Mac's menus, the Viewer menu),
///   the main menu's titles logged, then removed and logged again; then the Windows popover opened by the
///   Viewer menu's path and closed, and whether the input view would take keys (the window being key aside)
///   while it is open and once its close begins.
/// Runs only against a test host on this Mac: a loopback address, and no version in its window list.
/// Sill.app always sends a version, and would post this input on this Mac. This is the iOS app's
/// -SillInputScript rule.
enum ViewerInputScript {
    enum Step {
        case move(CGPoint), click(CGPoint), rclick(CGPoint)
        case key(UInt16), hold(UInt16), cmd(UInt16), tagged(UInt16)
        case scroll(CGFloat), wheel(CGFloat)
        case resign, bardrag, disconnect, desktop
        case aa(Double?)
        case set(String, Double)
        case menu([String])
        case gesture(ViewerGestures.Item), swipe(CGPoint)
        case copy(String), becomekey, sleepwake, menubar, cancelFiles
        case chrome(Bool?)
    }

    private static var started = false

    /// The session's first picture (MacViewer.pictureCame): the script's clock starts. Once a run.
    @MainActor
    static func pictureCame(_ client: StreamClient, viewer: ViewerWindowController) {
        guard !started, ClientHost.facts.testHooks,
              let spec = UserDefaults.standard.string(forKey: "SillViewerInputScript") else { return }
        started = true
        if let why = refusal(endpoint: client.connection?.endpoint, hostVersion: client.hostVersion) {
            ClientHost.log("Viewer input script: refused: \(why)")
            return
        }
        for (at, step) in parse(spec) {
            DispatchQueue.main.asyncAfter(deadline: .now() + at) { [weak client, weak viewer] in
                MainActor.assumeIsolated {
                    guard let client, let viewer else { return }
                    ClientHost.log("Viewer input script: \(step)")
                    run(step, client: client, viewer: viewer)
                }
            }
        }
    }

    /// Why the script must not run against this session's host; nil when it may.
    static func refusal(endpoint: NWEndpoint?, hostVersion: String?) -> String? {
        guard case .hostPort(let host, _)? = endpoint else { return "not a session by address" }
        let loopback: Bool
        switch host {
        case .ipv4(let a): loopback = a == .loopback
        case .ipv6(let a): loopback = a == .loopback
        case .name(let name, _): loopback = name == "localhost"
        @unknown default: loopback = false
        }
        guard loopback else { return "\(host) is not this Mac's loopback" }
        if let hostVersion { return "the host is Sill \(hostVersion), not a test host" }
        return nil
    }

    /// "1 move 0.5,0.5; 2 key 0" as steps; a step that does not read is logged and left out.
    static func parse(_ spec: String) -> [(TimeInterval, Step)] {
        spec.split(separator: ";").compactMap { raw in
            let words = raw.split(separator: " ").map(String.init)
            let arg = words.count > 2 ? words[2] : ""
            let rest = words.count > 2 ? words[2...].joined(separator: " ") : ""
            func point() -> CGPoint? {
                let n = arg.split(separator: ",").compactMap { Double($0) }
                return n.count == 2 ? CGPoint(x: n[0], y: n[1]) : nil
            }
            var step: Step?
            if words.count >= 2 {
                switch words[1] {
                case "move": step = point().map(Step.move)
                case "click": step = point().map(Step.click)
                case "rclick": step = point().map(Step.rclick)
                case "key": step = UInt16(arg).map(Step.key)
                case "hold": step = UInt16(arg).map(Step.hold)
                case "cmd": step = UInt16(arg).map(Step.cmd)
                case "tagged": step = UInt16(arg).map(Step.tagged)
                case "scroll": step = Double(arg).map { .scroll(CGFloat($0)) }
                case "wheel": step = Double(arg).map { .wheel(CGFloat($0)) }
                case "resign": step = .resign
                case "bardrag": step = .bardrag
                case "disconnect": step = .disconnect
                case "desktop": step = .desktop
                case "aa": step = arg == "off" ? .aa(nil) : Double(arg).map { .aa($0) }
                case "set":
                    let kv = arg.split(separator: "=").map(String.init)
                    if kv.count == 2, let v = Double(kv[1]) { step = .set(kv[0], v) }
                case "menu": step = rest.isEmpty ? nil : .menu(rest.split(separator: "/").map(String.init))
                case "gesture": step = ViewerGestures.Item(rawValue: arg).map(Step.gesture)
                case "swipe": step = point().map(Step.swipe)
                case "copy": step = rest.isEmpty ? nil : .copy(rest)
                case "becomekey": step = .becomekey
                case "cancelfiles": step = .cancelFiles
                case "sleepwake": step = .sleepwake
                case "menubar": step = .menubar
                case "chrome": step = arg == "on" ? .chrome(true) : arg == "off" ? .chrome(false) : arg == "report" ? .chrome(nil) : nil
                default: step = nil
                }
            }
            guard let at = words.first.flatMap(TimeInterval.init), let step else {
                ClientHost.log("Viewer input script: unread step “\(raw)”")
                return nil
            }
            return (at, step)
        }
    }

    @MainActor
    private static func run(_ step: Step, client: StreamClient, viewer: ViewerWindowController) {
        let v = viewer.content.input
        // No modifier but the non-coalesced bit NSEvent always sets; ⌘ with the left ⌘'s own bit.
        let plain: UInt = 0x100, command: UInt = 0x10_0108
        let middle = point(CGPoint(x: 0.5, y: 0.5), in: v)
        switch step {
        case .move(let f):
            v.pointer(.move, at: point(f, in: v), toPicture: false, tagged: false)
        case .click(let f):
            v.pointer(.leftDown, at: point(f, in: v), toPicture: false, tagged: false)
            v.pointer(.leftUp, at: point(f, in: v), toPicture: true, tagged: false)
        case .rclick(let f):
            v.pointer(.rightDown, at: point(f, in: v), toPicture: false, tagged: false)
            v.pointer(.rightUp, at: point(f, in: v), toPicture: true, tagged: false)
        case .key(let code):
            v.key(code: code, down: true, flags: plain, isRepeat: false, tagged: false)
            v.key(code: code, down: false, flags: plain, isRepeat: false, tagged: false)
        case .hold(let code):
            v.key(code: code, down: true, flags: plain, isRepeat: false, tagged: false)
        case .cmd(let code):
            v.modifier(code: 55, flags: command, tagged: false)
            v.key(code: code, down: true, flags: command, isRepeat: false, tagged: false)
            v.key(code: code, down: false, flags: command, isRepeat: false, tagged: false)
            v.modifier(code: 55, flags: plain, tagged: false)
        case .tagged(let code):
            v.key(code: code, down: true, flags: plain, isRepeat: false, tagged: true)
            v.key(code: code, down: false, flags: plain, isRepeat: false, tagged: true)
        case .scroll(let dy):
            v.scroll(phase: .began, momentum: .none, dx: 0, dy: 0, precise: true, at: middle, tagged: false)
            for _ in 0..<3 { v.scroll(phase: .changed, momentum: .none, dx: 0, dy: dy, precise: true, at: middle, tagged: false) }
            v.scroll(phase: .ended, momentum: .none, dx: 0, dy: 0, precise: true, at: middle, tagged: false)
            v.scroll(phase: .none, momentum: .began, dx: 0, dy: dy / 2, precise: true, at: middle, tagged: false)
            v.scroll(phase: .none, momentum: .ended, dx: 0, dy: 0, precise: true, at: middle, tagged: false)
        case .wheel(let lines):
            v.scroll(phase: .none, momentum: .none, dx: 0, dy: lines, precise: false, at: middle, tagged: false)
        case .resign:
            v.key(code: 0, down: true, flags: plain, isRepeat: false, tagged: false)
            v.pointer(.leftDown, at: middle, toPicture: false, tagged: false)
            v.releaseAll()
        case .bardrag:
            v.pointer(.leftDown, at: point(CGPoint(x: -0.05, y: 0.5), in: v), toPicture: false, tagged: false)
            v.pointer(.move, at: middle, toPicture: true, tagged: false)
            v.pointer(.leftUp, at: middle, toPicture: true, tagged: false)
        case .disconnect:
            MacViewer.shared.disconnect()
        case .desktop:
            client.select(.desktop)
        case .aa(let scale):
            viewer.setTextScale(scale)
        case .chrome(let on):
            if let on {
                ViewerChrome.isFullWindow = on
                viewer.applyStyle()
            }
            ClientHost.log("Viewer input script: \(viewer.styleReport)")
        case .set(let key, let value):
            var change = HostSettingsChange()
            switch key {
            case "bitrate": change.bitrate = Int(value)
            case "maxFPS": change.maxFPS = Int(value)
            case "captureScale": change.captureScale = value
            case "prioritizeSpeed": change.prioritizeSpeed = value != 0
            case "sendAudio": change.sendAudio = value != 0
            default: ClientHost.log("Viewer input script: set: no setting \(key)"); return
            }
            client.changeSettings(change)
        case .menu(let titles):
            choose(titles, client: client)
        case .gesture(let item):
            _ = client.sendGesture(ViewerGestures.gesture(for: item), fingers: 3)
        case .swipe(let d):
            v.swipe(deltaX: d.x, deltaY: d.y)
        case .copy(let text):
            guard MacBoard.shared.isTest else { ClientHost.log("Viewer input script: copy refused: not a test pasteboard"); return }
            MacBoard.shared.copyAsAnotherApp(text)
            client.viewerBecameKey()
        case .becomekey:
            client.viewerBecameKey()
        case .cancelFiles:
            // The Settings popover's Cancel under a copy's files (issue #5).
            client.stopClipboardFiles(tell: true)
            ClientHost.log("Viewer input script: the file copy cancelled.")
        case .menubar:
            // A test window is never key, so neither the install nor the popover's keyboard ever runs by itself.
            let titles = { (NSApp.mainMenu?.items ?? []).map(\.title).joined(separator: ", ") }
            viewer.installMenuBar()
            ClientHost.log("Viewer input script: menubar installed: \(titles()).")
            viewer.removeMenuBar()
            ClientHost.log("Viewer input script: menubar removed: \(titles()).")
            viewer.showPopover(.windows)
            ClientHost.log("Viewer input script: menubar: the Windows popover open; keys taken, the key window aside: \(v.takesKeysWhenKey).")
            viewer.closePopover()
            ClientHost.log("Viewer input script: menubar: the popover closing; keys taken, the key window aside: \(v.takesKeysWhenKey).")
        case .sleepwake:
            // Posted on NSWorkspace's center inside this process alone; each flag is read a turn after its
            // notification, when the main-queue observers have run.
            let center = NSWorkspace.shared.notificationCenter
            center.post(name: NSWorkspace.willSleepNotification, object: NSWorkspace.shared)
            DispatchQueue.main.async { [weak client] in
                ClientHost.log("Viewer input script: asleep: in the foreground: \(client?.appInForeground ?? true)")
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + 1) { [weak client] in
                center.post(name: NSWorkspace.didWakeNotification, object: NSWorkspace.shared)
                DispatchQueue.main.async { [weak client] in
                    ClientHost.log("Viewer input script: awake: in the foreground: \(client?.appInForeground ?? false)")
                }
            }
        }
    }

    /// The Mac's menu item at `titles`, each menu on the way read as the menu bar reads it as it opens
    /// (MacMenusBar's loaders), then chosen (StreamClient.pressMenuItem). Only the test app's.
    @MainActor
    private static func choose(_ titles: [String], client: StreamClient) {
        let path = titles.joined(separator: " › ")
        guard client.menus.app == "menufixture" else {
            ClientHost.log("Viewer input script: menu refused: the menus are \(client.menus.app ?? "no app")'s, not the test app's (menufixture)")
            return
        }
        guard let first = titles.first, let version = client.menus.version,
              let top = client.menus.menus.first(where: { $0.title == first }), let id = top.id else {
            ClientHost.log("Viewer input script: menu: no menu \(titles.first ?? "")")
            return
        }
        func open(_ content: MacMenuState.Content, _ rest: ArraySlice<String>) {
            guard let next = rest.first, case .sections(let sections, _) = content,
                  let row = sections.flatMap({ $0 }).first(where: { $0.title == next }) else {
                ClientHost.log("Viewer input script: menu: nothing at \(path)")
                return
            }
            if rest.count > 1 {
                client.fetchMenu(row) { open($0, rest.dropFirst()) }
            } else if row.kind == .item {
                client.pressMenuItem(row)
                ClientHost.log("Viewer input script: menu: chose \(path)")
            } else {
                ClientHost.log("Viewer input script: menu: \(path) is not an item")
            }
        }
        client.fetchTopMenu(id: id, title: top.title, builtVersion: version) { open($0, titles.dropFirst()) }
    }

    /// A fraction of the picture as a point of the input view.
    @MainActor
    private static func point(_ f: CGPoint, in v: StreamInputView) -> CGPoint {
        let rect = MacInputMapping.pictureRect(in: v.bounds, video: v.display?.videoSize ?? .zero)
        return CGPoint(x: rect.minX + f.x * rect.width, y: rect.minY + f.y * rect.height)
    }
}
#endif
