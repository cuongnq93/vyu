import AppKit

/// The status item's image: the app icon's mark ("two windows", design/icons/mac/menubar/) as a menu
/// bar template. A window outlined behind, a solid window in front of it, and the state cut out of
/// the one in front: nothing (idle), a dot (a device is connected), a picture (a window is going
/// out), or, for attention, a badge at the lower right with the window notched to clear it.
///
/// Drawn in code from the icon's own geometry, scaled to the 21 x 18 pt box, so there is no asset to
/// keep in sync: `Scripts/make-icon-art.py` writes design/icons/mac/menubar/ from the same numbers,
/// and its `--check` holds this file to them. The image is marked as a template, so the menu bar
/// tints it for light and dark bars and highlights it when the menu is open. `symbolFallback` (SF
/// Symbol macwindow) is the stand-in if this drawing is ever dropped; the previews render both side
/// by side, and `VyuMenuBar -VyuRenderPreviews <dir>` writes glyphs.png with every state on a light
/// and a dark bar.
///
/// The icon's pointer is no mark here: at 18 pt it is six pixels across and reads as noise, which is
/// why streaming is a picture in the window instead (looked at, pixel for pixel, on 2026-12-23).
enum StatusGlyph {
    enum State: Equatable, CaseIterable { case idle, connected, streaming, attention }

    /// 18 pt tall: 16 pt of drawing and a point above and below, like the system's own items.
    static let size = NSSize(width: 21, height: 18)

    static let symbolFallback: NSImage? = {
        let image = NSImage(systemSymbolName: "macwindow", accessibilityDescription: "Vyu")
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
        image.accessibilityDescription = "Vyu"
        return image
    }

    // MARK: Geometry, in points, from the top left (the SVGs' viewBox 0 0 21 18)

    /// The icon's own grid (Scripts/make-icon-art.py): the window behind at (150, 226), the one in
    /// front at (314, 368), both 560 x 430 with a corner of 84, so the mark spans 724 x 572.
    private static let iconBack = CGRect(x: 150, y: 226, width: 560, height: 430)
    private static let iconFront = CGRect(x: 314, y: 368, width: 560, height: 430)
    private static let iconCorner: CGFloat = 84
    private static let iconMark = iconBack.union(iconFront)

    /// 19 pt of the 21 wide, centred in the 18 tall: the icon's own proportions.
    private static let scale = 19 / iconMark.width
    private static let origin = CGPoint(x: 1, y: (size.height - iconMark.height * scale) / 2)

    private static func place(_ rect: CGRect) -> CGRect {
        CGRect(x: origin.x + (rect.minX - iconMark.minX) * scale,
               y: origin.y + (rect.minY - iconMark.minY) * scale,
               width: rect.width * scale, height: rect.height * scale)
    }

    /// The window behind is an outline 1.5 pt thick, where the icon has it translucent: a template
    /// image is one colour, and an outline stays crisp at 18 pt.
    private static let back = place(iconBack)
    private static let front = place(iconFront)
    private static let corner = iconCorner * scale
    private static let ring: CGFloat = 1.5
    private static let middle = CGPoint(x: front.midX, y: front.midY)
    /// Connected: a dot of radius 1.9 cut out of the window in front.
    private static let dotRadius: CGFloat = 1.9
    /// Streaming: a picture 7 x 4.6, corners 1, cut out of it.
    private static let picture = CGSize(width: 7, height: 4.6)
    private static let pictureCorner: CGFloat = 1
    /// Attention: a badge of radius 3 near the lower right, with a 1 pt gap notched around it.
    private static let badgeCentre = CGPoint(x: front.maxX - 3, y: front.maxY - 2.3)
    private static let badgeRadius: CGFloat = 3
    private static let badgeGap: CGFloat = 1

    private static func circle(_ centre: CGPoint, _ radius: CGFloat) -> CGRect {
        CGRect(x: centre.x - radius, y: centre.y - radius, width: radius * 2, height: radius * 2)
    }

    /// What the state cuts out of the window in front; nil for idle, which cuts nothing.
    private static func cut(_ state: State) -> CGPath? {
        switch state {
        case .idle:
            return nil
        case .connected:
            return CGPath(ellipseIn: circle(middle, dotRadius), transform: nil)
        case .streaming:
            let rect = CGRect(x: middle.x - picture.width / 2, y: middle.y - picture.height / 2,
                              width: picture.width, height: picture.height)
            return CGPath(roundedRect: rect, cornerWidth: pictureCorner, cornerHeight: pictureCorner,
                          transform: nil)
        case .attention:
            return CGPath(ellipseIn: circle(badgeCentre, badgeRadius + badgeGap), transform: nil)
        }
    }

    private static func draw(_ state: State, in ctx: CGContext) {
        ctx.setFillColor(NSColor.black.cgColor)

        // The window behind: its outline, the inside cut out (even-odd).
        let outline = CGMutablePath()
        outline.addRoundedRect(in: back, cornerWidth: corner, cornerHeight: corner)
        outline.addRoundedRect(in: back.insetBy(dx: ring, dy: ring),
                               cornerWidth: max(corner - ring, 0.2), cornerHeight: max(corner - ring, 0.2))
        ctx.addPath(outline)
        ctx.fillPath(using: .evenOdd)

        // The window in front, with the state cut out of it.
        let shape = CGMutablePath()
        shape.addRoundedRect(in: front, cornerWidth: corner, cornerHeight: corner)
        if let cut = cut(state) { shape.addPath(cut) }
        ctx.addPath(shape)
        ctx.fillPath(using: .evenOdd)

        if state == .attention {
            ctx.fillEllipse(in: circle(badgeCentre, badgeRadius))
        }
    }
}
