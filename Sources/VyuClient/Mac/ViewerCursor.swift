import AppKit

/// The other Mac's cursor as this Mac's own over the picture (kind 14, StreamInputView). The blob's PNG is
/// the cursor's representation nearest 2× (CursorShapeWatcher) and NSImage(data:) sizes a PNG by its
/// pixels, so as it comes the cursor is twice its size and its hotspot, in points, sits off the tip: it
/// takes the blob's point size. A copy: the shape's own image is the sprite's too (HEVCDisplayView).
enum ViewerCursor {
    static func make(image: NSImage, hotspot: CGPoint, size: CGSize) -> NSCursor {
        let sized = image.copy() as! NSImage
        sized.size = size   // zero (no size sent) is AppKit's "the PNG's own"
        return NSCursor(image: sized, hotSpot: hotspot)
    }
}
