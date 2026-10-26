import AppKit

/// The status item's image: direction A's mark ("the sill", design/icons/mac/menubar/) as a menu
/// bar template. A window pane, outlined, rests above the sill; the state shows in the pane: empty
/// (idle), a dot (a device is connected), a small window (streaming), or a badge at the lower right,
/// cut out of the sill (Sill needs attention).
///
/// Drawn in code from the SVGs' own point coordinates (design/android/icons.md, "Glyph thanh
/// menu"), so there is no asset to keep in sync, and marked as a template so the menu bar tints it
/// for light and dark bars and highlights it when the menu is open. `symbolFallback` (SF Symbol
/// macwindow) is the stand-in if this drawing is ever dropped; the previews render both side by side.
enum StatusGlyph {
    enum State: Equatable, CaseIterable { case idle, connected, streaming, attention }

    /// 18 pt tall: 16 pt of drawing and a point above and below, like the system's own items.
    static let size = NSSize(width: 21, height: 18)

    static let symbolFallback: NSImage? = {
        let image = NSImage(systemSymbolName: "macwindow", accessibilityDescription: "Sill")
        image?.isTemplate = true
        return image
    }()

    static func image(_ state: State) -> NSImage {
        let image = NSImage(size: size, flipped: true) { _ in
            guard let ctx = NSGraphicsContext.current?.cgContext else { return false }
            draw(state, in: ctx)
            return true
        }
        image.isTemplate = true
        image.accessibilityDescription = "Sill"
        return image
    }

    // MARK: Geometry, in points, from the top left (the SVGs' viewBox 0 0 21 18)

    /// The pane's outline: (4, 1) to (17, 12), corners 1.5, 1.5 pt thick; its inside (5.5, 2.5) to (15.5, 10.5).
    private static let pane = CGRect(x: 4, y: 1, width: 13, height: 11)
    private static let paneInside = CGRect(x: 5.5, y: 2.5, width: 10, height: 8)
    /// The sill: (1, 14) to (20, 17), its ends round.
    private static let sill = CGRect(x: 1, y: 14, width: 19, height: 3)
    /// Connected: a dot of radius 2 at (10.5, 6.5).
    private static let dot = CGRect(x: 8.5, y: 4.5, width: 4, height: 4)
    /// Streaming: a window 6 × 4, corners 0.75, at (7.5, 4.5).
    private static let window = CGRect(x: 7.5, y: 4.5, width: 6, height: 4)
    /// Attention: a badge of radius 3.25 at (17.5, 14.5), and the gap cut around it out of the sill (radius 4.6).
    private static let badgeCentre = CGPoint(x: 17.5, y: 14.5)
    private static let badgeRadius: CGFloat = 3.25
    private static let gapRadius: CGFloat = 4.6

    private static func circle(_ centre: CGPoint, _ radius: CGFloat) -> CGRect {
        CGRect(x: centre.x - radius, y: centre.y - radius, width: radius * 2, height: radius * 2)
    }

    private static func draw(_ state: State, in ctx: CGContext) {
        ctx.setFillColor(NSColor.black.cgColor)

        // The pane: its outline, the inside cut out (even-odd), as the SVG's path.
        let outline = CGMutablePath()
        outline.addRoundedRect(in: pane, cornerWidth: 1.5, cornerHeight: 1.5)
        outline.addRect(paneInside)
        ctx.addPath(outline)
        ctx.fillPath(using: .evenOdd)

        // The sill.
        ctx.addPath(CGPath(roundedRect: sill, cornerWidth: sill.height / 2, cornerHeight: sill.height / 2, transform: nil))
        ctx.fillPath()

        switch state {
        case .idle:
            break
        case .connected:
            ctx.fillEllipse(in: dot)
        case .streaming:
            ctx.addPath(CGPath(roundedRect: window, cornerWidth: 0.75, cornerHeight: 0.75, transform: nil))
            ctx.fillPath()
        case .attention:
            // The gap first, cut out of the sill, then the badge in it.
            ctx.setBlendMode(.clear)
            ctx.fillEllipse(in: circle(badgeCentre, gapRadius))
            ctx.setBlendMode(.normal)
            ctx.fillEllipse(in: circle(badgeCentre, badgeRadius))
        }
    }
}
