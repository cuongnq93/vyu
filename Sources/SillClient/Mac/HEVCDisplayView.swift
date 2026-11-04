import AppKit
import AVFoundation
import StreamProtocol

/// The picture on the Mac: a layer-hosting NSView whose layer is the AVSampleBufferDisplayLayer that
/// HEVCSampleFeed feeds. It has the members StreamClient.swift calls on the iOS app's view of the same
/// name (the client makes it and wires it: `displayView`), so the shared session code compiles here
/// unchanged. What goes over the picture (the Mac's pointer, its cursor's shape) comes with the viewer
/// window (plan 2).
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

    override init(frame: NSRect) {
        let layer = AVSampleBufferDisplayLayer()
        layer.videoGravity = .resizeAspect
        layer.backgroundColor = NSColor.black.cgColor
        feed = HEVCSampleFeed(layer: layer)
        super.init(frame: frame)
        // The layer first, then wantsLayer: a layer-hosting view, whose layer AppKit leaves alone.
        self.layer = layer
        wantsLayer = true
        feed.onFrameSize = { [weak self] size in
            self?.videoSize = size
            self?.onVideoSize?(size)
        }
        feed.onCleared = { [weak self] in self?.videoSize = .zero }
    }

    required init?(coder: NSCoder) { fatalError() }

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
