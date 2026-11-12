import Foundation
import CoreGraphics
// viewer-chrome: ViewerChrome (Sources/SillClient/Mac): the viewer window's two styles, and when the
// full-window style's toolbar shows over the picture. Compiled with that file alone (module.txt).
var failures = 0, checks = 0
func check(_ ok: Bool, _ what: @autoclosure () -> String, line: Int = #line) {
    checks += 1
    if !ok { failures += 1; print("FAIL (line \(line)): \(what())") }
}

typealias Bar = ViewerChrome.Bar
typealias Inputs = ViewerChrome.Inputs
let delay = ViewerChrome.hideDelay
let zone = ViewerChrome.revealZone
let height: CGFloat = 52

/// A session running in the full-window style, nothing open, the pointer where it says.
func inputs(_ pointer: ViewerChrome.Pointer, fullWindow: Bool = true, fullScreen: Bool = false, sessionRuns: Bool = true,
            popoverOpen: Bool = false, menuOpen: Bool = false, voiceOver: Bool = false) -> Inputs {
    Inputs(fullWindow: fullWindow, fullScreen: fullScreen, sessionRuns: sessionRuns, popoverOpen: popoverOpen,
           menuOpen: menuOpen, voiceOver: voiceOver, pointer: pointer, barHeight: height)
}
let onPicture = ViewerChrome.Pointer.inside(fromTop: 300)

/// A bar that has hidden: shown at first, the pointer on the picture, the delay run out.
func hiddenBar(at t: TimeInterval = 0) -> Bar {
    var b = Bar()
    b.update(inputs(onPicture), now: t)
    b.update(inputs(onPicture), now: t + delay)
    return b
}

// MARK: The setting

check(ViewerChrome.fullWindowKey == "Sill.viewerFullWindow", "the key")
check(ViewerChrome.fullWindow(stored: nil), "on unless the person turned it off")
check(ViewerChrome.fullWindow(stored: true) && !ViewerChrome.fullWindow(stored: false), "a stored choice wins")
check(ViewerChrome.switchTitle == "Hide Toolbar and Title Bar", "the switch's title: \(ViewerChrome.switchTitle)")
check(ViewerChrome.footnote(on: true) == "The picture fills the window. Move the pointer to the window’s top edge for the toolbar.",
      "the footnote, on: \(ViewerChrome.footnote(on: true))")
check(ViewerChrome.footnote(on: false) == "The toolbar and the title bar stay above the picture.",
      "the footnote, off: \(ViewerChrome.footnote(on: false))")
check(ViewerChrome.logLine(fullWindow: true) == "Viewer: full window: the picture fills the window, the toolbar shows at its top edge.",
      "the log's line, on")
check(ViewerChrome.logLine(fullWindow: false) == "Viewer: toolbar and title bar above the picture.", "the log's line, off")
check(delay == 1 && zone == 6, "a second, and 6 points")

// MARK: The pointer

let bounds = CGRect(x: 0, y: 0, width: 960, height: 632)       // a content view's, y up
check(ViewerChrome.pointer(inside: CGPoint(x: 480, y: 632), in: bounds) == .inside(fromTop: 0), "the top edge is 0 from the top")
check(ViewerChrome.pointer(inside: CGPoint(x: 480, y: 600), in: bounds) == .inside(fromTop: 32), "32 points down")
check(ViewerChrome.pointer(inside: CGPoint(x: 480, y: 0), in: bounds) == .inside(fromTop: 632), "the bottom edge")
check(ViewerChrome.pointer(inside: CGPoint(x: 480, y: 640), in: bounds) == .inside(fromTop: 0), "never less than 0")
check(ViewerChrome.pointer(exitedAt: CGPoint(x: 480, y: 633), in: bounds) == .above, "out through the top edge")
check(ViewerChrome.pointer(exitedAt: CGPoint(x: 480, y: 900), in: bounds) == .above, "flung far above it")
check(ViewerChrome.pointer(exitedAt: CGPoint(x: 480, y: 632), in: bounds) == .above, "at the edge itself")
check(ViewerChrome.pointer(exitedAt: CGPoint(x: 480, y: 631), in: bounds) == .away, "a point inside the top is not above")
check(ViewerChrome.pointer(exitedAt: CGPoint(x: 480, y: -1), in: bounds) == .away, "out through the bottom")
check(ViewerChrome.pointer(exitedAt: CGPoint(x: -1, y: 300), in: bounds) == .away, "out through the left")
check(ViewerChrome.pointer(exitedAt: CGPoint(x: 961, y: 300), in: bounds) == .away, "out through the right")
check(ViewerChrome.pointer(exitedAt: CGPoint(x: -1, y: 640), in: bounds) == .away, "above, but left of the window")
check(ViewerChrome.pointer(exitedAt: CGPoint(x: 961, y: 640), in: bounds) == .away, "above, but right of the window")
check(ViewerChrome.pointer(exitedAt: CGPoint(x: 0, y: 640), in: bounds) == .above
      && ViewerChrome.pointer(exitedAt: CGPoint(x: 960, y: 640), in: bounds) == .above, "above its corners")
let moved = CGRect(x: 10, y: 20, width: 400, height: 300)
check(ViewerChrome.pointer(inside: CGPoint(x: 100, y: 310), in: moved) == .inside(fromTop: 10), "bounds with an origin")
check(ViewerChrome.pointer(exitedAt: CGPoint(x: 9, y: 330), in: moved) == .away
      && ViewerChrome.pointer(exitedAt: CGPoint(x: 10, y: 320), in: moved) == .above, "bounds with an origin, out")

// MARK: The toolbar style: always shown, never Sill's to hide

do {
    var b = Bar()
    check(b.shown && b.recheckAt == nil && !b.hides, "a new bar shows")
    for t in stride(from: 0.0, through: 5, by: 0.5) {
        b.update(inputs(onPicture, fullWindow: false), now: t)
        check(b.shown && b.recheckAt == nil && !b.hides, "the toolbar style at \(t) s")
    }
    b.update(inputs(.away, fullWindow: false), now: 9)
    check(b.shown && b.recheckAt == nil, "the pointer away")
}

// MARK: Full screen: the system hides the toolbar with the menu bar, Sill never

do {
    var b = Bar()
    for t in stride(from: 0.0, through: 5, by: 0.5) {
        b.update(inputs(onPicture, fullScreen: true), now: t)
        check(b.shown && b.recheckAt == nil && !b.hides, "full screen at \(t) s")
    }
    // Out of full screen it counts down afresh.
    b.update(inputs(onPicture), now: 6)
    check(b.shown && b.recheckAt == 6 + delay && b.hides, "out of full screen: shown, then a look in a second")
    b.update(inputs(onPicture), now: 6 + delay)
    check(!b.shown, "and hidden then")
    // Into full screen brings a hidden one back.
    b.update(inputs(onPicture, fullScreen: true), now: 9)
    check(b.shown && b.recheckAt == nil, "into full screen: shown")
}

// MARK: The full-window style: shown as the window opens, hidden a second later

do {
    var b = Bar()
    b.update(inputs(onPicture), now: 10)
    check(b.shown && b.recheckAt == 10 + delay && b.hides, "shown at first, a look due in a second")
    b.update(inputs(onPicture), now: 10.5)
    check(b.shown && b.recheckAt == 10 + delay, "half a second on: still shown, the same look")
    b.update(inputs(onPicture), now: 10 + delay - 0.001)
    check(b.shown, "a moment before: shown")
    b.update(inputs(onPicture), now: 10 + delay)
    check(!b.shown && b.recheckAt == nil, "at the second: hidden, nothing due")
    b.update(inputs(onPicture), now: 60)
    check(!b.shown && b.recheckAt == nil, "and stays hidden")
    b.update(inputs(.away), now: 61)
    check(!b.shown, "the pointer away: hidden")
}

// The pointer away from the start hides it too.
do {
    var b = Bar()
    b.update(inputs(.away), now: 0)
    b.update(inputs(.away), now: delay)
    check(!b.shown, "hidden with the pointer away")
}

// MARK: The top edge reveals it

do {
    var b = hiddenBar()
    b.update(inputs(.inside(fromTop: zone + 0.5)), now: 5)
    check(!b.shown, "just under the reveal zone: hidden")
    b.update(inputs(.inside(fromTop: height)), now: 5.1)
    check(!b.shown, "where the bar would be, but hidden: the picture's (the other Mac's menu bar)")
    b.update(inputs(.inside(fromTop: zone)), now: 5.2)
    check(b.shown && b.recheckAt == nil, "at the zone's edge: shown, nothing due while the pointer is there")
    var c = hiddenBar()
    c.update(inputs(.inside(fromTop: 0)), now: 5)
    check(c.shown && c.recheckAt == nil, "at the top edge: shown")
}

// Once shown, the whole bar holds it; under it, a second.
do {
    var b = hiddenBar()
    b.update(inputs(.inside(fromTop: 2)), now: 5)
    b.update(inputs(.inside(fromTop: height)), now: 6)
    check(b.shown && b.recheckAt == nil, "at the bar's lower edge: held")
    b.update(inputs(.inside(fromTop: height - 1)), now: 30)
    check(b.shown && b.recheckAt == nil, "half a minute over the bar: held")
    b.update(inputs(.inside(fromTop: height + 0.5)), now: 31)
    check(b.shown && b.recheckAt == 31 + delay, "just under the bar: a second left")
    b.update(inputs(.inside(fromTop: height + 40)), now: 31.5)
    check(b.shown && b.recheckAt == 31 + delay, "further down: the same second")
    b.update(inputs(.inside(fromTop: 10)), now: 31.9)
    check(b.shown && b.recheckAt == nil, "back over the bar in time: held again")
    b.update(inputs(onPicture), now: 40)
    check(b.shown && b.recheckAt == 40 + delay, "off it again: a new second")
    b.update(inputs(onPicture), now: 40 + delay + 0.01)
    check(!b.shown, "hidden after it")
    // A taller bar reaches further.
    var c = hiddenBar()
    c.update(inputs(.inside(fromTop: 0)), now: 5)
    var tall = inputs(.inside(fromTop: 70)); tall.barHeight = 80
    c.update(tall, now: 6)
    check(c.shown && c.recheckAt == nil, "the bar's own height is its reach")
}

// MARK: Out through the top edge reveals it once, for a second

do {
    var b = hiddenBar()
    b.update(inputs(.above), now: 5)
    check(b.shown && b.recheckAt == 5 + delay, "out through the top: shown, a second left")
    b.update(inputs(.above), now: 5.5)
    check(b.shown && b.recheckAt == 5 + delay, "still above: the same second")
    b.update(inputs(.above), now: 5 + delay)
    check(!b.shown && b.recheckAt == nil, "still above after it: hidden")
    b.update(inputs(.above), now: 20)
    check(!b.shown, "above for good never shows it again")
    b.update(inputs(.away), now: 21)
    b.update(inputs(.above), now: 22)
    check(b.shown && b.recheckAt == 22 + delay, "above again, after elsewhere: shown again")
    // Back in over the bar holds it.
    b.update(inputs(.inside(fromTop: 20)), now: 22.5)
    check(b.shown && b.recheckAt == nil, "back in over the bar: held")
}

// Out through the top with the bar already shown: a second from then.
do {
    var b = hiddenBar()
    b.update(inputs(.inside(fromTop: 3)), now: 5)
    b.update(inputs(.above), now: 7)
    check(b.shown && b.recheckAt == 7 + delay, "shown, out through the top: a second")
    b.update(inputs(.above), now: 7 + delay)
    check(!b.shown, "then hidden")
}

// Out through another edge reveals nothing.
do {
    var b = hiddenBar()
    b.update(inputs(.away), now: 5)
    check(!b.shown && b.recheckAt == nil, "away: hidden")
}

// MARK: What holds it whatever the pointer does

for (name, held) in [("no session", inputs(onPicture, sessionRuns: false)),
                     ("a popover open", inputs(onPicture, popoverOpen: true)),
                     ("VoiceOver on", inputs(onPicture, voiceOver: true)),
                     ("no session, the pointer away", inputs(.away, sessionRuns: false)),
                     ("a popover open, the pointer above", inputs(.above, popoverOpen: true))] {
    var b = hiddenBar()
    b.update(held, now: 5)
    check(b.shown && b.recheckAt == nil, "\(name): a hidden bar shows, nothing due")
    b.update(held, now: 500)
    check(b.shown && b.recheckAt == nil, "\(name): for as long as it lasts")
    var after = held
    after.sessionRuns = true; after.popoverOpen = false; after.voiceOver = false; after.pointer = onPicture
    b.update(after, now: 501)
    check(b.shown && b.recheckAt == 501 + delay, "\(name) over: a second from then")
    b.update(after, now: 501 + delay)
    check(!b.shown, "\(name) over: hidden after it")
}

// The toolbar's own menu (Text Size) holds a shown bar, and never shows a hidden one.
do {
    var b = hiddenBar()
    b.update(inputs(onPicture, menuOpen: true), now: 5)
    check(!b.shown && b.recheckAt == nil, "a menu never reveals a hidden bar")
    b.update(inputs(.inside(fromTop: 3)), now: 6)
    b.update(inputs(onPicture, menuOpen: true), now: 7)
    check(b.shown && b.recheckAt == nil, "its menu open, the pointer in the menu: held")
    b.update(inputs(.away, menuOpen: true), now: 60)
    check(b.shown && b.recheckAt == nil, "for as long as the menu tracks")
    b.update(inputs(onPicture), now: 61)
    check(b.shown && b.recheckAt == 61 + delay, "the menu closed: a second from then")
    b.update(inputs(onPicture), now: 61 + delay)
    check(!b.shown, "then hidden")
    // A menu that opens during the countdown stops it.
    var c = hiddenBar()
    c.update(inputs(.inside(fromTop: 3)), now: 5)
    c.update(inputs(onPicture), now: 6)
    c.update(inputs(onPicture, menuOpen: true), now: 6.5)
    c.update(inputs(onPicture, menuOpen: true), now: 9)
    check(c.shown && c.recheckAt == nil, "a menu opened mid-countdown holds the bar past it")
}

// MARK: The style switched while the window is open

do {
    var b = Bar()
    b.update(inputs(onPicture, fullWindow: false), now: 0)
    b.update(inputs(onPicture, popoverOpen: true), now: 10)      // the switch, in the Settings popover
    check(b.shown && b.recheckAt == nil && b.hides, "switched on under the popover: shown")
    b.update(inputs(onPicture), now: 12)
    check(b.shown && b.recheckAt == 12 + delay, "the popover closed: a second")
    b.update(inputs(onPicture), now: 12 + delay)
    check(!b.shown, "hidden")
    b.update(inputs(onPicture, fullWindow: false), now: 20)
    check(b.shown && b.recheckAt == nil && !b.hides, "switched off: shown for good")
}

// MARK: Random sessions, against what must always hold

struct Rng { var s: UInt64; mutating func next() -> UInt64 { s = s &* 6364136223846793005 &+ 1442695040888963407; return s >> 33 } }
var rng = Rng(s: 0x51_11)
var revealsSeen = 0, hidesSeen = 0, holdsSeen = 0
for session in 0..<3000 {
    var b = Bar()
    var now: TimeInterval = 0
    var lastPointer = ViewerChrome.Pointer.away
    var lastReason: TimeInterval = 0        // the last time something kept or made it shown
    for _ in 0..<40 {
        now += [0.05, 0.2, 0.5, 0.99, 1, 1.01, 3][Int(rng.next() % 7)]
        let pointer: ViewerChrome.Pointer
        switch rng.next() % 6 {
        case 0: pointer = .away
        case 1: pointer = .above
        case 2: pointer = .inside(fromTop: CGFloat(rng.next() % 7))            // in the reveal zone
        case 3: pointer = .inside(fromTop: 7 + CGFloat(rng.next() % 46))        // where the bar is, under the zone
        default: pointer = .inside(fromTop: 53 + CGFloat(rng.next() % 500))     // the picture
        }
        let rare = { (n: UInt64) in rng.next() % n == 0 }
        let i = inputs(pointer, fullWindow: !rare(12), fullScreen: rare(12), sessionRuns: !rare(10),
                       popoverOpen: rare(10), menuOpen: rare(8), voiceOver: rare(25))
        let was = b.shown
        b.update(i, now: now)
        let managed = i.fullWindow && !i.fullScreen
        check(b.hides == managed, "session \(session): Sill hides it only in the full-window style out of full screen")
        var over = false
        if case .inside(let fromTop) = pointer { over = fromTop <= (was ? height : zone) }
        let forced = !managed || !i.sessionRuns || i.popoverOpen || i.voiceOver || over
        let newlyAbove = pointer == .above && lastPointer != .above
        if forced { check(b.shown && b.recheckAt == nil, "session \(session): held shown, nothing due"); holdsSeen += 1 }
        if !was && b.shown {
            check(forced || newlyAbove, "session \(session): a hidden bar shows only for a reason")
            revealsSeen += 1
        }
        if forced || newlyAbove || (was && i.menuOpen) { lastReason = now }
        if was && !b.shown {
            check(now - lastReason >= delay - 1e-9, "session \(session): hidden \(now - lastReason) s after its last reason")
            check(!i.menuOpen, "session \(session): never hidden under its own menu")
            hidesSeen += 1
        }
        if b.shown && !forced && !(was && i.menuOpen) {
            check(b.recheckAt != nil && b.recheckAt! <= now + delay + 1e-9 && b.recheckAt! > now - 1e-9,
                  "session \(session): a shown bar that nothing holds has a look due within a second")
        }
        if !b.shown { check(b.recheckAt == nil, "session \(session): a hidden bar has nothing due") }
        // Left alone from here, it is hidden by its look.
        if b.shown, let at = b.recheckAt, managed, !forced, !i.menuOpen {
            var later = b
            var quiet = i
            if case .above = pointer { quiet.pointer = .above }
            later.update(quiet, now: at)
            check(!later.shown, "session \(session): left alone, hidden at its look")
        }
        lastPointer = pointer
    }
}
check(revealsSeen > 500 && hidesSeen > 500 && holdsSeen > 5000, "the sessions reveal, hide and hold: \(revealsSeen), \(hidesSeen), \(holdsSeen)")

print(failures == 0 ? "viewer-chrome: \(checks) checks passed" : "viewer-chrome: \(failures) of \(checks) checks FAILED")
exit(failures == 0 ? 0 : 1)
