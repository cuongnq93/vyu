"""mac-input mutants: each changes Sources/SillClient/Mac/MacInputMapping.swift (or ViewerCursor.swift) in one place, must
compile and make Tests/checks/mac-input/main.swift fail. usage: mutants.py ROOT"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import module
F = "Sources/SillClient/Mac/MacInputMapping.swift"
C = "Sources/SillClient/Mac/ViewerCursor.swift"
V = "Sources/SillClient/Mac/ViewerCatalog.swift"
M = [
    ("the cursor at the PNG's pixels", C, "        sized.size = size", ""),
    ("the shape's own image resized", C, "let sized = image.copy() as! NSImage", "let sized = image"),
    ("aspect fill instead of fit", F, "let scale = min(bounds.width / video.width, bounds.height / video.height)",
     "let scale = max(bounds.width / video.width, bounds.height / video.height)"),
    ("the bars count as picture", F, "guard x >= 0, x < 1, y >= 0, y < 1 else { return nil }", "guard x < 1, y < 1 else { return nil }"),
    ("the far edges count as picture", F, "guard x >= 0, x < 1, y >= 0, y < 1 else { return nil }", "guard x >= 0, x <= 1, y >= 0, y <= 1 else { return nil }"),
    ("a drag off the picture lands at 1", F, "let below1 = 1 - 1.0 / 65_536", "let below1 = 1.0"),
    ("own events with no host known", F, "tag != nil && userData == tag", "userData == (tag ?? 0)"),
    ("the scroll turned around", F, "dy = Double(deltaY * step / picture.height)", "dy = Double(-deltaY * step / picture.height)"),
    ("a wheel's line of 1 pt", F, "static let lineHeight: CGFloat = 12", "static let lineHeight: CGFloat = 1"),
    ("began over an open gesture leaves it open", F, "out += close(at: p)\n            gestureOpen = true", "gestureOpen = true"),
    ("the gesture's end not sent", F, "if gestureOpen { gestureOpen = false; out.append(.scrollGesture(.ended, x: x, y: y)) }", "gestureOpen = false"),
    ("no momentum gesture", F, "            out.append(.scrollGesture(.momentumBegan, x: x, y: y))\n", ""),
    ("the momentum's end not sent", F, "if momentumOpen { momentumOpen = false; out.append(.scrollGesture(.momentumEnded, x: x, y: y)) }", "momentumOpen = false"),
    ("a resting finger scrolls", F, "case (.changed, _), (.stationary, _):\n            out += delta", "case (.changed, _), (.stationary, _):\n            out += delta + delta"),
    ("keys let go in the order pressed", F, "keys.reversed().map", "keys.map"),
    ("buttons not forgotten", F, "keys.removeAll(); left = false; right = false", "keys.removeAll()"),
    ("a key down twice comes up twice", F, "            keys.removeAll { $0 == usage }\n", ""),
    ("momentum over an open gesture leaves it open", F,
     "out += close(at: p)\n            momentumOpen = true",
     "if momentumOpen { out.append(.scrollGesture(.momentumEnded, x: x, y: y)) }\n            momentumOpen = true"),
    ("Caps Lock's key sent", F, "guard keyCode != capsLockKeyCode, let usage", "guard let usage"),
    ("a repeat always sent", F,
     "        if down, !MacKeyMap.sends(isRepeat: isRepeat, hostKeyRepeat: hostKeyRepeat) { return nil }\n", ""),
    ("an up dropped as a repeat", F, "if down, !MacKeyMap.sends", "if !MacKeyMap.sends"),
    ("a key without its modifiers", F,
     "return .key(hidUsage: usage, down: down, modifiers: MacKeyMap.modifiers(flags))",
     "return .key(hidUsage: usage, down: down, modifiers: 0)"),
    ("a modifier key without its modifiers", F,
     "return .key(hidUsage: side.usage, down: side.down, modifiers: MacKeyMap.modifiers(flags))",
     "return .key(hidUsage: side.usage, down: side.down, modifiers: 0)"),
    ("the chord without ⌃", F, "== control | option | command", "== option | command"),
    ("a repeat follows its flags", F, "isRepeat ? pressWent : !sillChord", "!sillChord"),
    ("a repeat always goes", F, "isRepeat ? pressWent : !sillChord", "isRepeat ? true : !sillChord"),
    ("a press with the chord goes", F, "isRepeat ? pressWent : !sillChord", "isRepeat ? pressWent : true"),
    ("a drag goes without its press", F, "case .move: return !drag || left || right", "case .move: return true"),
    ("a right drag needs the left button", F, "case .move: return !drag || left || right", "case .move: return !drag || left"),
    ("a release goes without its press", F, "case .leftUp: return left", "case .leftUp: return true"),
    ("open apps grouped wrong", V, "if grouped[w.bundleID] == nil { order.append(w.bundleID) }", "order.append(w.bundleID)"),
    ("closed apps include open ones", V, "!open.contains($0.bundleID) && ", ""),
    ("closed apps in plain order", V, "$0.name.localizedStandardCompare($1.name) == .orderedAscending", "$0.name < $1.name"),
    ("the search minds the case", V, "options: .caseInsensitive", "options: []"),
    ("the search keeps its spaces", V, "let q = query.trimmingCharacters(in: .whitespaces)", "let q = query"),
    ("an open app's next window never", V, "return app.windows[(i + 1) % app.windows.count].id", "return app.windows[i].id"),
]
module.mutate("mac-input", M, sys.argv[1])
