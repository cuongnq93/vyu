import AppKit
import CoreGraphics
import Foundation
// mac-input: MacInputMapping (Sources/SillClient/Mac), compiled as one module with StreamProtocol.
var failures = 0, checks = 0
func check(_ ok: Bool, _ what: @autoclosure () -> String, line: Int = #line) {
    checks += 1
    if !ok { failures += 1; print("FAIL (line \(line)): \(what())") }
}

// The picture: a 16:10 frame (3200×2000 px) in a 1000×500 pt view sits 800×500 at x 100.
let bounds = CGRect(x: 0, y: 0, width: 1000, height: 500)
let video = CGSize(width: 3200, height: 2000)
let rect = MacInputMapping.pictureRect(in: bounds, video: video)
check(rect == CGRect(x: 100, y: 0, width: 800, height: 500), "bars left and right: \(rect)")
check(MacInputMapping.pictureRect(in: CGRect(x: 0, y: 0, width: 800, height: 800), video: video)
      == CGRect(x: 0, y: 150, width: 800, height: 500), "bars above and below")
check(MacInputMapping.pictureRect(in: bounds, video: .zero) == .zero, "no frame yet: nothing")
check(MacInputMapping.fraction(of: CGPoint(x: 500, y: 250), in: bounds, video: video) == CGPoint(x: 0.5, y: 0.5), "the middle")
check(MacInputMapping.fraction(of: CGPoint(x: 100, y: 0), in: bounds, video: video) == CGPoint(x: 0, y: 0), "the top left corner")
check(MacInputMapping.fraction(of: CGPoint(x: 50, y: 250), in: bounds, video: video) == nil, "a bar")
check(MacInputMapping.fraction(of: CGPoint(x: 900, y: 250), in: bounds, video: video) == nil, "the right edge is the next pixel's")
check(MacInputMapping.fraction(of: CGPoint(x: 500, y: 500), in: bounds, video: video) == nil, "the bottom edge too")
check(MacInputMapping.fraction(of: CGPoint(x: 899.9, y: 499.9), in: bounds, video: video) != nil, "just inside")
check(MacInputMapping.fraction(of: CGPoint(x: 500, y: 250), in: bounds, video: .zero) == nil, "no frame: no point")
if let c = MacInputMapping.clampedFraction(of: CGPoint(x: 50, y: 600), in: bounds, video: video) {
    check(c.x == 0 && c.y < 1 && c.y > 0.999, "held to the picture's edge, under 1: \(c)")
} else { check(false, "a drag off the picture still lands") }
check(MacInputMapping.clampedFraction(of: CGPoint(x: 500, y: 250), in: bounds, video: video) == CGPoint(x: 0.5, y: 0.5), "inside: as is")
check(MacInputMapping.clampedFraction(of: .zero, in: bounds, video: .zero) == nil, "no frame: nothing")
// Bars above and below: a picture 800×500 at y 150 in an 800×800 view.
let tall = CGRect(x: 0, y: 0, width: 800, height: 800)
check(MacInputMapping.fraction(of: CGPoint(x: 400, y: 100), in: tall, video: video) == nil, "the bar above")
check(MacInputMapping.fraction(of: CGPoint(x: 400, y: 700), in: tall, video: video) == nil, "the bar below")
check(MacInputMapping.fraction(of: CGPoint(x: 400, y: 150), in: tall, video: video) == CGPoint(x: 0.5, y: 0), "the picture's top edge")
check(MacInputMapping.fraction(of: CGPoint(x: 400, y: 525), in: tall, video: video) == CGPoint(x: 0.5, y: 0.75), "three quarters down")

// The host's own events.
check(MacInputMapping.isOwnHostEvent(userData: 7, tag: 7), "the host's mark")
check(!MacInputMapping.isOwnHostEvent(userData: 0, tag: 7), "the person's")
check(!MacInputMapping.isOwnHostEvent(userData: 0, tag: nil), "no host known: the person's")

// A trackpad's scroll and its momentum.
var s = ScrollMapper()
let p = CGPoint(x: 0.25, y: 0.5), picture = CGSize(width: 800, height: 500)
func ev(_ phase: ScrollMapper.Phase, _ momentum: ScrollMapper.Phase, dx: CGFloat = 0, _ dy: CGFloat, precise: Bool = true) -> [InputEvent] {
    s.events(phase: phase, momentum: momentum, deltaX: dx, deltaY: dy, precise: precise, at: p, picture: picture)
}
check(ev(.mayBegin, .none, 0) == [], "fingers down: nothing yet")
check(ev(.began, .none, 0) == [.scrollGesture(.began, x: 0.25, y: 0.5)], "began")
check(ev(.changed, .none, 10) == [.scroll(x: 0.25, y: 0.5, dx: 0, dy: 0.02)], "10 pt of 500: the content 0.02 down")
check(ev(.changed, .none, dx: -8, 0) == [.scroll(x: 0.25, y: 0.5, dx: -0.01, dy: 0)], "8 pt of 800 left")
check(ev(.stationary, .none, 0) == [], "fingers resting: nothing")
check(ev(.ended, .none, 0) == [.scrollGesture(.ended, x: 0.25, y: 0.5)], "ended")
check(ev(.none, .began, 5) == [.scrollGesture(.momentumBegan, x: 0.25, y: 0.5), .scroll(x: 0.25, y: 0.5, dx: 0, dy: 0.01)],
      "momentum began, with its first step")
check(ev(.none, .changed, -5) == [.scroll(x: 0.25, y: 0.5, dx: 0, dy: -0.01)], "a momentum step, its sign kept")
check(ev(.none, .ended, 0) == [.scrollGesture(.momentumEnded, x: 0.25, y: 0.5)], "momentum ended")
check(!s.gestureOpen && !s.momentumOpen, "nothing open after")
// A wheel: plain steps, a line 12 pt.
check(ev(.none, .none, 1, precise: false) == [.scroll(x: 0.25, y: 0.5, dx: 0, dy: 12.0 / 500)], "a wheel's line")
check(ev(.none, .none, 0, precise: false) == [], "no movement: nothing")
// A resting finger that still reports movement scrolls by it.
_ = ev(.began, .none, 0)
check(ev(.stationary, .none, 5) == [.scroll(x: 0.25, y: 0.5, dx: 0, dy: 0.01)], "stationary with a delta")
// Momentum over a gesture whose end was lost: the gesture ends first.
check(ev(.none, .began, 0) == [.scrollGesture(.ended, x: 0.25, y: 0.5), .scrollGesture(.momentumBegan, x: 0.25, y: 0.5)],
      "momentum over an open gesture")
_ = ev(.none, .ended, 0)
check(!s.gestureOpen && !s.momentumOpen, "nothing open after the momentum's end")
// A new gesture over one left open ends it first; close ends whatever is open.
_ = ev(.began, .none, 0)
check(ev(.began, .none, 0) == [.scrollGesture(.ended, x: 0.25, y: 0.5), .scrollGesture(.began, x: 0.25, y: 0.5)],
      "began over an open gesture")
_ = ev(.ended, .none, 0)
_ = ev(.none, .began, 0)
check(s.close(at: p) == [.scrollGesture(.momentumEnded, x: 0.25, y: 0.5)], "close ends the momentum")
check(s.close(at: p) == [], "twice: nothing")
check(ScrollMapper().gestureOpen == false, "a new mapper has nothing open")
var empty = ScrollMapper()
check(empty.events(phase: .began, momentum: .none, deltaX: 0, deltaY: 0, precise: true, at: p, picture: .zero) == [],
      "no picture: nothing")

// What is let go when the viewer loses the keyboard or the pointer.
var h = HeldInput()
for e: InputEvent in [.key(hidUsage: 0xE3, down: true, modifiers: 0x10_0000),
                      .key(hidUsage: 0x04, down: true, modifiers: 0x10_0000),
                      .pointer(.leftDown, x: 0.5, y: 0.5)] { h.note(e) }
check(h.releaseAll(at: p) == [.key(hidUsage: 0x04, down: false, modifiers: 0), .key(hidUsage: 0xE3, down: false, modifiers: 0),
                              .pointer(.leftUp, x: 0.25, y: 0.5)], "the letter, then ⌘, then the button")
check(h.releaseAll(at: p) == [], "nothing left")
h.note(.key(hidUsage: 0x04, down: true, modifiers: 0)); h.note(.key(hidUsage: 0x04, down: false, modifiers: 0))
h.note(.pointer(.rightDown, x: 0, y: 0)); h.note(.pointer(.rightUp, x: 0, y: 0))
check(h.releaseAll(at: p) == [], "what came up is not let go again")
h.note(.key(hidUsage: 0x04, down: true, modifiers: 0)); h.note(.key(hidUsage: 0x04, down: true, modifiers: 0))
check(h.releaseAll(at: p) == [.key(hidUsage: 0x04, down: false, modifiers: 0)], "a key down twice comes up once")
h.note(.pointer(.rightDown, x: 0, y: 0))
check(h.releaseAll(at: p) == [.pointer(.rightUp, x: 0.25, y: 0.5)], "the right button, where the pointer is")

// The viewer's keys (KeyForwarding).
check(KeyForwarding.key(keyCode: 0, down: true, flags: 0x100, isRepeat: false, hostKeyRepeat: 1)
      == .key(hidUsage: 0x04, down: true, modifiers: 0), "A down")
check(KeyForwarding.key(keyCode: 0, down: false, flags: 0x10_0108, isRepeat: false, hostKeyRepeat: 1)
      == .key(hidUsage: 0x04, down: false, modifiers: 0x10_0000), "A up with ⌘, the side bits dropped")
check(KeyForwarding.key(keyCode: 0, down: true, flags: 0x1_0100, isRepeat: false, hostKeyRepeat: nil)
      == .key(hidUsage: 0x04, down: true, modifiers: 0x1_0000), "caps lock rides as a flag")
check(KeyForwarding.key(keyCode: 57, down: true, flags: 0x1_0100, isRepeat: false, hostKeyRepeat: nil) == nil,
      "Caps Lock's own key is never sent")
check(KeyForwarding.key(keyCode: 0, down: true, flags: 0x100, isRepeat: true, hostKeyRepeat: 1) == nil,
      "a repeat to a Mac that repeats by itself")
check(KeyForwarding.key(keyCode: 0, down: true, flags: 0x100, isRepeat: true, hostKeyRepeat: nil)
      == .key(hidUsage: 0x04, down: true, modifiers: 0), "a repeat to an older Mac")
check(KeyForwarding.key(keyCode: 0, down: false, flags: 0x100, isRepeat: true, hostKeyRepeat: 1)
      == .key(hidUsage: 0x04, down: false, modifiers: 0), "an up always goes")
check(KeyForwarding.key(keyCode: 10, down: true, flags: 0x100, isRepeat: false, hostKeyRepeat: nil) == nil,
      "a key the host has no usage for")
check(KeyForwarding.flagsChanged(keyCode: 55, flags: 0x10_0108) == .key(hidUsage: 0xE3, down: true, modifiers: 0x10_0000),
      "left ⌘ down")
check(KeyForwarding.flagsChanged(keyCode: 55, flags: 0x100) == .key(hidUsage: 0xE3, down: false, modifiers: 0), "left ⌘ up")
check(KeyForwarding.flagsChanged(keyCode: 57, flags: 0x1_0100) == nil, "Caps Lock's change is not a key")
check(KeyForwarding.flagsChanged(keyCode: 63, flags: 0x80_0100) == nil, "fn is not a key")
check(KeyForwarding.isSillChord(0x1C_0000), "⌃⌥⌘")
check(KeyForwarding.isSillChord(0x1E_0100), "⌃⌥⌘ with ⇧ too")
check(!KeyForwarding.isSillChord(0x18_0000), "⌥⌘ alone")
check(!KeyForwarding.isSillChord(0x14_0000), "⌃⌘ alone")
check(!KeyForwarding.isSillChord(0x0C_0000), "⌃⌥ alone")

// The other Mac's cursor as this Mac's (ViewerCursor): kind 14's PNG is 2×, and NSImage(data:) sizes a PNG
// by its pixels, so a 28×40 pt arrow arrives 56×80. The cursor takes the blob's points, hotspot as sent.
let arrowRep = NSBitmapImageRep(bitmapDataPlanes: nil, pixelsWide: 56, pixelsHigh: 80, bitsPerSample: 8,
                                samplesPerPixel: 4, hasAlpha: true, isPlanar: false, colorSpaceName: .deviceRGB,
                                bytesPerRow: 0, bitsPerPixel: 0)!
let arrowPNG = NSImage(data: arrowRep.representation(using: .png, properties: [:])!)!
check(arrowPNG.size == CGSize(width: 56, height: 80), "the PNG read at its pixels: \(arrowPNG.size)")
let arrow = ViewerCursor.make(image: arrowPNG, hotspot: CGPoint(x: 5, y: 5), size: CGSize(width: 28, height: 40))
check(arrow.image.size == CGSize(width: 28, height: 40), "the cursor at its own size: \(arrow.image.size)")
check(arrow.hotSpot == CGPoint(x: 5, y: 5), "the hotspot as sent: \(arrow.hotSpot)")
check(arrowPNG.size == CGSize(width: 56, height: 80), "the shape's image left as it is (the sprite's): \(arrowPNG.size)")
let unsized = ViewerCursor.make(image: arrowPNG, hotspot: .zero, size: .zero)
check(unsized.image.size == CGSize(width: 56, height: 80), "no size sent: the PNG's, never nothing: \(unsized.image.size)")

// A pointer event goes by what the view holds down on the other Mac (MacInputMapping.pointerGoes): a press on
// the black bar is never sent, and so neither is its drag nor its release.
check(MacInputMapping.pointerGoes(.move, drag: false, left: false, right: false), "a plain move goes")
check(MacInputMapping.pointerGoes(.leftDown, drag: false, left: false, right: false), "a press goes")
check(MacInputMapping.pointerGoes(.rightDown, drag: false, left: false, right: false), "a right press goes")
check(!MacInputMapping.pointerGoes(.move, drag: true, left: false, right: false), "a drag whose press never went: nothing")
check(MacInputMapping.pointerGoes(.move, drag: true, left: true, right: false), "a drag of a press that went")
check(MacInputMapping.pointerGoes(.move, drag: true, left: false, right: true), "a right drag of a press that went")
check(!MacInputMapping.pointerGoes(.leftUp, drag: true, left: false, right: true), "a left release with the right button down alone")
check(MacInputMapping.pointerGoes(.leftUp, drag: true, left: true, right: false), "the release of a press that went")
check(!MacInputMapping.pointerGoes(.rightUp, drag: true, left: true, right: false), "a right release whose press never went")
check(MacInputMapping.pointerGoes(.rightUp, drag: true, left: false, right: true), "the right release of a press that went")

// A key's down (KeyForwarding.downGoes): a press by Sill's chord, a repeat by where its press went.
check(KeyForwarding.downGoes(isRepeat: false, sillChord: false, pressWent: false), "a press goes")
check(!KeyForwarding.downGoes(isRepeat: false, sillChord: true, pressWent: false), "a press with ⌃⌥⌘ stays Sill's")
check(KeyForwarding.downGoes(isRepeat: true, sillChord: false, pressWent: true), "a repeat of a press that went")
check(KeyForwarding.downGoes(isRepeat: true, sillChord: true, pressWent: true), "⌃⌥⌘ pressed mid-hold takes no repeat from the other Mac")
check(!KeyForwarding.downGoes(isRepeat: true, sillChord: false, pressWent: false), "a repeat of Sill's press stays Sill's")

// The Windows and Apps popovers' lists (ViewerCatalog), as the iPad's Apps drawer has them.
let catalogWindows = [WindowInfo(id: 1, title: "a", appName: "Safari", bundleID: "s", width: 800, height: 600),
                      WindowInfo(id: 2, title: "b", appName: "Notes", bundleID: "n", width: 800, height: 600),
                      WindowInfo(id: 3, title: "c", appName: "Safari", bundleID: "s", width: 800, height: 600)]
let openApps = ViewerCatalog.openApps(catalogWindows, query: "")
check(openApps.map(\.bundleID) == ["s", "n"], "open apps in the window list's order: \(openApps.map(\.bundleID))")
check(openApps.first?.windows.map(\.id) == [1, 3], "each with its windows")
check(ViewerCatalog.openApps(catalogWindows, query: " saf ").map(\.bundleID) == ["s"], "a search, its case and spaces aside")
let installed = [AppInfo(name: "Notes", bundleID: "n"), AppInfo(name: "zed", bundleID: "z"), AppInfo(name: "Mail", bundleID: "m"),
                 AppInfo(name: "App 10", bundleID: "a10"), AppInfo(name: "App 9", bundleID: "a9")]
let closedApps = ViewerCatalog.closedApps(installed, windows: catalogWindows, query: "")
check(closedApps.map(\.bundleID) == ["a9", "a10", "m", "z"], "installed and not open, as Finder sorts them: \(closedApps.map(\.bundleID))")
check(ViewerCatalog.closedApps(installed, windows: catalogWindows, query: "MA").map(\.bundleID) == ["m"], "a search among them")
check(ViewerCatalog.matches("Safari", query: ""), "no search keeps everything")
check(ViewerCatalog.windowToShow(openApps[0], active: .desktop) == 1, "an open app's first window")
check(ViewerCatalog.windowToShow(openApps[0], active: .window(1)) == 3, "its next while one of its windows streams")
check(ViewerCatalog.windowToShow(openApps[0], active: .window(3)) == 1, "round to its first")
check(ViewerCatalog.windowToShow(openApps[0], active: .window(2)) == 1, "another app's window streaming: its first")

// The Viewer menu's gestures and a swipe on the picture (ViewerGestures), as the other Mac's host maps them.
check(ViewerGestures.gesture(for: .missionControl) == .swipeUp, "Mission Control: a swipe up")
check(ViewerGestures.gesture(for: .appExpose) == .swipeDown, "App Exposé: a swipe down")
check(ViewerGestures.gesture(for: .showDesktop) == .spread, "Show Desktop: a spread")
check(ViewerGestures.gesture(for: .spaceLeft) == .swipeRight, "the Space on the left: a swipe to the right")
check(ViewerGestures.gesture(for: .spaceRight) == .swipeLeft, "the Space on the right: a swipe to the left")
check(Set(ViewerGestures.Item.allCases.map { ViewerGestures.title($0) }).count == 5, "five items, five names")
check(ViewerGestures.swipe(deltaX: 1, deltaY: 0) == .swipeLeft, "NSEvent's deltaX 1: a swipe to the left")
check(ViewerGestures.swipe(deltaX: -1, deltaY: 0) == .swipeRight, "deltaX -1: to the right")
check(ViewerGestures.swipe(deltaX: 0, deltaY: 1) == .swipeUp, "deltaY 1: up")
check(ViewerGestures.swipe(deltaX: 0, deltaY: -1) == .swipeDown, "deltaY -1: down")
check(ViewerGestures.swipe(deltaX: 0, deltaY: 0) == nil, "no swipe: nothing")
check(ViewerGestures.swipe(deltaX: 0.4, deltaY: -1) == .swipeDown, "the larger of the two")
check(ViewerGestures.available(connected: true, hostGestures: 1), "a Mac that takes them")
check(!ViewerGestures.available(connected: true, hostGestures: nil), "a Mac from before them")
check(!ViewerGestures.available(connected: false, hostGestures: 1), "no session")

print("mac-input: \(checks - failures) of \(checks) checks passed")
exit(failures == 0 ? 0 : 1)
