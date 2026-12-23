import AppKit

/// The viewer window, drawn with no session, for the README's pictures (`Scripts/make-readme-shots.sh`,
/// `VyuMenuBar -VyuReadmeShots <dir>`).
///
/// It is the real window: `ViewerHostWindow` with the same style mask, the real `ViewerToolbar` and
/// the same title, so what the README shows is what Vyu shows. Only the picture is invented. Nothing
/// here opens a connection, reads this Mac's screen or orders a window in: the window is laid out
/// offscreen and its frame view drawn into a bitmap.
///
/// The desktop in it is made up on purpose: a README must not carry this Mac's windows, its
/// wallpaper or anyone's name, so `MadeUpDesktop` draws a wallpaper, a menu bar and one plain
/// window with nothing in it but grey lines, and the pointer the icon carries.
package enum ViewerPreview {
    /// A viewer window showing the made-up desktop. The caller draws it; nobody orders it in.
    @MainActor
    package static func window(mac: String, showing: String, size: NSSize) -> NSWindow {
        let window = ViewerHostWindow(contentRect: NSRect(origin: .zero, size: size),
                                      styleMask: [.titled, .closable, .miniaturizable, .resizable],
                                      backing: .buffered, defer: false)
        window.isReleasedWhenClosed = false
        window.backgroundColor = .black
        window.title = "\(mac) — \(showing)"
        window.contentView = MadeUpDesktop(frame: NSRect(origin: .zero, size: size))
        let toolbar = ViewerToolbar()
        toolbar.sessionRuns = true
        window.toolbar = toolbar.toolbar
        window.toolbarStyle = .unified
        keptAlive.append(toolbar)
        return window
    }

    /// An NSToolbar holds its delegate weakly, and in Vyu it is the viewer's controller that keeps
    /// the ViewerToolbar alive. Nothing would here, so each one stays until the process exits.
    @MainActor private static var keptAlive: [ViewerToolbar] = []
}

/// A desktop that belongs to nobody: a wallpaper, a menu bar, one window with grey lines in it, and
/// the pointer. Letterboxed on black, as the viewer letterboxes the Mac it shows.
final class MadeUpDesktop: NSView {
    /// 16:10, the shape a Mac's display usually has.
    private static let desktop = CGSize(width: 1_440, height: 900)

    override var isFlipped: Bool { true }

    override func draw(_ dirty: NSRect) {
        guard let ctx = NSGraphicsContext.current?.cgContext else { return }
        ctx.setFillColor(NSColor.black.cgColor)
        ctx.fill(bounds)

        // Letterboxed, as the viewer does it.
        let scale = min(bounds.width / Self.desktop.width, bounds.height / Self.desktop.height)
        let shown = CGSize(width: Self.desktop.width * scale, height: Self.desktop.height * scale)
        let at = CGPoint(x: (bounds.width - shown.width) / 2, y: (bounds.height - shown.height) / 2)
        ctx.saveGState()
        ctx.translateBy(x: at.x, y: at.y)
        ctx.scaleBy(x: scale, y: scale)
        draw(in: ctx)
        ctx.restoreGState()
    }

    private func draw(in ctx: CGContext) {
        let w = Self.desktop.width, h = Self.desktop.height
        let colours = [NSColor(srgbRed: 0.24, green: 0.28, blue: 0.38, alpha: 1).cgColor,
                       NSColor(srgbRed: 0.12, green: 0.14, blue: 0.20, alpha: 1).cgColor] as CFArray
        if let space = CGColorSpace(name: CGColorSpace.sRGB),
           let wallpaper = CGGradient(colorsSpace: space, colors: colours, locations: [0, 1]) {
            ctx.drawLinearGradient(wallpaper, start: .zero, end: CGPoint(x: w * 0.55, y: h),
                                   options: [.drawsBeforeStartLocation, .drawsAfterEndLocation])
        }

        // The menu bar, as shapes: no words, so no language and nothing to read.
        ctx.setFillColor(NSColor(white: 1, alpha: 0.18).cgColor)
        ctx.fill(CGRect(x: 0, y: 0, width: w, height: 34))
        ctx.setFillColor(NSColor(white: 1, alpha: 0.55).cgColor)
        var x: CGFloat = 26
        for width in [18.0, 52.0, 38.0, 44.0, 36.0, 48.0] {
            ctx.addPath(CGPath(roundedRect: CGRect(x: x, y: 13, width: width, height: 8),
                               cornerWidth: 4, cornerHeight: 4, transform: nil))
            x += width + 22
        }
        x = w - 40
        for width in [26.0, 20.0, 20.0, 62.0] {
            x -= width
            ctx.addPath(CGPath(roundedRect: CGRect(x: x, y: 13, width: width, height: 8),
                               cornerWidth: 4, cornerHeight: 4, transform: nil))
            x -= 18
        }
        ctx.fillPath()

        // One window, with nothing in it: a title bar, a sidebar and grey lines.
        let window = CGRect(x: 232, y: 150, width: 976, height: 606)
        ctx.setShadow(offset: CGSize(width: 0, height: 26), blur: 60,
                      color: NSColor(white: 0, alpha: 0.45).cgColor)
        ctx.setFillColor(NSColor(srgbRed: 0.98, green: 0.98, blue: 0.99, alpha: 1).cgColor)
        ctx.addPath(CGPath(roundedRect: window, cornerWidth: 14, cornerHeight: 14, transform: nil))
        ctx.fillPath()
        ctx.setShadow(offset: .zero, blur: 0, color: nil)

        ctx.saveGState()
        ctx.addPath(CGPath(roundedRect: window, cornerWidth: 14, cornerHeight: 14, transform: nil))
        ctx.clip()
        ctx.setFillColor(NSColor(srgbRed: 0.93, green: 0.93, blue: 0.95, alpha: 1).cgColor)
        ctx.fill(CGRect(x: window.minX, y: window.minY, width: window.width, height: 46))
        ctx.setFillColor(NSColor(srgbRed: 0.96, green: 0.96, blue: 0.97, alpha: 1).cgColor)
        ctx.fill(CGRect(x: window.minX, y: window.minY + 46, width: 232, height: window.height - 46))
        for (i, colour) in [NSColor(srgbRed: 1, green: 0.37, blue: 0.34, alpha: 1),
                            NSColor(srgbRed: 1, green: 0.74, blue: 0.18, alpha: 1),
                            NSColor(srgbRed: 0.23, green: 0.79, blue: 0.25, alpha: 1)].enumerated() {
            ctx.setFillColor(colour.cgColor)
            ctx.fillEllipse(in: CGRect(x: window.minX + 18 + CGFloat(i) * 22, y: window.minY + 17, width: 12, height: 12))
        }
        // The sidebar's rows and the text, all of it grey: nothing to read, nothing of anyone's.
        func line(_ rect: CGRect, _ alpha: CGFloat) {
            ctx.setFillColor(NSColor(white: 0.35, alpha: alpha).cgColor)
            ctx.addPath(CGPath(roundedRect: rect, cornerWidth: rect.height / 2, cornerHeight: rect.height / 2,
                               transform: nil))
            ctx.fillPath()
        }
        for i in 0..<7 {
            let y = window.minY + 78 + CGFloat(i) * 42
            line(CGRect(x: window.minX + 26, y: y, width: 14, height: 14), 0.28)
            line(CGRect(x: window.minX + 52, y: y + 3, width: [120.0, 96.0, 134.0, 88.0, 112.0, 104.0, 78.0][i], height: 9), 0.3)
        }
        let text = window.minX + 272
        for i in 0..<11 {
            let y = window.minY + 86 + CGFloat(i) * 44
            let widths: [CGFloat] = [560, 648, 430, 600, 512, 664, 388, 596, 470, 628, 340]
            line(CGRect(x: text, y: y, width: widths[i], height: 11), i == 0 ? 0.55 : 0.26)
        }
        ctx.restoreGState()

        // The pointer, the icon's own arrow, where someone left it.
        let tip = CGPoint(x: 742, y: 404)
        let arrow: [CGPoint] = [(0, 0), (56, 146), (84, 81), (146, 56)]
            .map { CGPoint(x: tip.x + $0.0 * 0.62, y: tip.y + $0.1 * 0.62) }
        let path = CGMutablePath()
        path.addLines(between: arrow)
        path.closeSubpath()
        ctx.setShadow(offset: CGSize(width: 0, height: 2), blur: 6, color: NSColor(white: 0, alpha: 0.5).cgColor)
        ctx.setLineWidth(9)
        ctx.setLineJoin(.round)
        ctx.setStrokeColor(NSColor.white.cgColor)
        ctx.setFillColor(NSColor(srgbRed: 0.851, green: 0.180, blue: 0.384, alpha: 1).cgColor)  // the icon's #D92E62
        ctx.addPath(path)
        ctx.drawPath(using: .fillStroke)
        ctx.setShadow(offset: .zero, blur: 0, color: nil)
    }
}
