import AppKit
import AVFoundation
import StreamProtocol

/// The picture on the Mac: a layer-hosting NSView whose layer is the AVSampleBufferDisplayLayer that
/// HEVCSampleFeed feeds. It has the members StreamClient.swift calls on the iOS app's view of the same
/// name (the client makes it and wires it: `displayView`), so the shared session code compiles here
/// unchanged. Over the picture, the other Mac's pointer while it moves it (`setPointer`), in its cursor's
/// shape.
final class HEVCDisplayView: NSView {
    private let feed: HEVCSampleFeed

    /// The streamed frame's pixel size, on main, whenever new parameter sets arrive. StreamClient's
    /// `displayView` builder sets this hook (StreamClient.swift, about line 497) to keep
    /// `client.videoSize`; a viewer reads `client.$videoSize` instead and never sets it. This view is
    /// layer-hosting, so it takes no subviews: input views are siblings above it, and the pointer sprite
    /// is a sublayer (plan 2).
    var onVideoSize: ((CGSize) -> Void)?
    /// Main-thread copy of the frame's size: zero before a picture and after `clear`.
    private(set) var videoSize: CGSize = .zero
    /// The other Mac's pointer while it, or another device, moves it (kind 26, PointerPresence), in that
    /// Mac's cursor's shape (kind 14): a sublayer over the picture. This Mac's own pointer is its real cursor,
    /// which takes the same shape over the picture (StreamInputView).
    private let sprite = CALayer()
    private var pointer: CGPoint?
    private var shape: StreamClient.CursorShape?

    override init(frame: NSRect) {
        let layer = AVSampleBufferDisplayLayer()
        layer.videoGravity = .resizeAspect
        layer.backgroundColor = NSColor.black.cgColor
        feed = HEVCSampleFeed(layer: layer)
        super.init(frame: frame)
        // The layer first, then wantsLayer: a layer-hosting view, whose layer AppKit leaves alone.
        self.layer = layer
        wantsLayer = true
        sprite.zPosition = 1
        sprite.isHidden = true
        layer.addSublayer(sprite)
        feed.onFrameSize = { [weak self] size in
            self?.videoSize = size
            self?.placeSprite()
            self?.onVideoSize?(size)
        }
        feed.onCleared = { [weak self] in
            self?.videoSize = .zero
            self?.placeSprite()
        }
    }

    required init?(coder: NSCoder) { fatalError() }

    /// Where the other Mac's pointer is, a fraction of the frame, or nil to hide it (StreamClient.onPointerChange).
    func setPointer(_ p: CGPoint?) {
        pointer = p
        placeSprite()
    }

    /// The other Mac's cursor (StreamClient.onCursorShapeChange).
    func setCursorShape(_ s: StreamClient.CursorShape?) {
        shape = s
        // Inside a transaction without actions, as `placeSprite`'s moves are: a layer's new contents otherwise
        // crossfade over 0.25 s, and the old shape shows through the new one.
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        sprite.contents = s?.image.cgImage(forProposedRect: nil, context: nil, hints: nil)
        CATransaction.commit()
        placeSprite()
    }

    override func setFrameSize(_ newSize: NSSize) {
        super.setFrameSize(newSize)
        placeSprite()
    }

    /// The sprite at the pointer's place on the letterboxed picture, its hotspot there, at the cursor's own size.
    private func placeSprite() {
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        defer { CATransaction.commit() }
        let rect = MacInputMapping.pictureRect(in: bounds, video: videoSize)
        guard let p = pointer, let shape, rect.width > 0 else { sprite.isHidden = true; return }
        // The picture is centred, so its rectangle is the same with y up; the point's y is measured down.
        let x = rect.minX + p.x * rect.width, y = bounds.height - (rect.minY + p.y * rect.height)
        sprite.frame = CGRect(x: x - shape.hotspot.x, y: y - (shape.size.height - shape.hotspot.y),
                              width: shape.size.width, height: shape.size.height)
        sprite.isHidden = false
    }

    /// The queue `apply` and `enqueue` run on (the client's network queue).
    var renderQueue: DispatchQueue? {
        get { feed.renderQueue }
        set { feed.renderQueue = newValue }
    }
    /// The picture was interrupted and needs a keyframe. On `renderQueue`.
    var onNeedsKeyframe: (() -> Void)? {
        get { feed.onNeedsKeyframe }
        set { feed.onNeedsKeyframe = newValue }
    }
    /// A keyframe ended a wait: the picture is back. On `renderQueue`.
    var onPictureBack: (() -> Void)? {
        get { feed.onPictureBack }
        set { feed.onPictureBack = newValue }
    }

    func apply(_ ps: ParameterSets) { feed.apply(ps) }
    func blank() { feed.blank() }
    func clear() { feed.clear() }
    func enqueue(_ data: Data, isKeyframe: Bool) { feed.enqueue(data, isKeyframe: isKeyframe) }
    @discardableResult
    func checkLayer(_ why: String, failedToDecode: Error? = nil, droppingKeyframe: Bool = false) -> Bool {
        feed.checkLayer(why, failedToDecode: failedToDecode, droppingKeyframe: droppingKeyframe)
    }
}
