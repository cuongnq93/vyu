import AVFoundation
import CoreMedia
import Foundation
import QuartzCore
import StreamProtocol

/// The picture's decoding half: the Mac's HEVC fed to an AVSampleBufferDisplayLayer, which decodes in
/// hardware itself, and the recovery of a picture that was interrupted (`checkLayer`; KeyframeRecovery
/// asks the Mac for the keyframe). Shared by the iOS app's HEVCDisplayView, whose layer this is, and
/// Sill.app's client (Sources/SillClient/Mac/HEVCDisplayView.swift, an NSView); each draws what goes
/// over the picture. `apply`, `enqueue`, `blank`, `clear` and `checkLayer` run on `renderQueue` (the
/// client's network queue): the layer's enqueue and flush are safe off main.
final class HEVCSampleFeed {
    let layer: AVSampleBufferDisplayLayer

    /// A new frame size, from new parameter sets: on main, for the view's own copy and its hooks.
    var onFrameSize: ((CGSize) -> Void)?
    /// The picture forgotten (`clear`): on main.
    var onCleared: (() -> Void)?

    init(layer: AVSampleBufferDisplayLayer) {
        self.layer = layer
        observeLayer()
    }

    deinit { layerObservers.forEach(NotificationCenter.default.removeObserver) }


    private var formatDescription: CMVideoFormatDescription?
    private var waitingForKeyframe = true
    private var lastParameterSets: Data?

    /// The queue `apply` and `enqueue` run on (the client's network queue): the layer's own
    /// notifications, which come on whatever thread AVFoundation posts them, are looked at there.
    var renderQueue: DispatchQueue?
    /// The picture was interrupted: the layer was flushed and waits for a keyframe (`checkLayer`),
    /// which a still window on the Mac never sends by itself. The client asks for one
    /// (KeyframeRecovery). On `renderQueue`.
    var onNeedsKeyframe: (() -> Void)?
    /// A keyframe ended a wait: the picture is back (after an interruption, or a new source's first).
    /// When the layer still read interrupted at that keyframe, `checkLayer` throws it away with its
    /// flush and says so first, then `onNeedsKeyframe`: for the client the picture came back and was
    /// lost again at once, so it asks again, as for a repeat (KeyframeRecovery). On `renderQueue`.
    var onPictureBack: (() -> Void)?
    /// The layer's notifications (`observeLayer`).
    private var layerObservers: [NSObjectProtocol] = []
    /// When a keyframe last ended a wait (`CACurrentMediaTime`): a decode failure posted before then
    /// is about a frame from before the picture came back. On `renderQueue`.
    private var resumedAt: CFTimeInterval = 0

    /// The layer says it could not decode a frame, or that it needs a flush before it decodes again
    /// (iOS says so when Sill goes to the background, or another app takes the decoder): looked at on
    /// `renderQueue` at once, since a still window sends no frame that would show it (`checkLayer`).
    private func observeLayer() {
        let center = NotificationCenter.default
        layerObservers.append(center.addObserver(forName: .AVSampleBufferDisplayLayerFailedToDecode, object: layer,
                                                 queue: nil) { [weak self] note in
            let error = note.userInfo?[AVSampleBufferDisplayLayerFailedToDecodeNotificationErrorKey] as? Error
            let postedAt = CACurrentMediaTime()
            self?.renderQueue?.async { [weak self] in
                // A frame enqueued before the picture came back failed: the flush that preceded the
                // keyframe already dealt with it, and acting now would throw the new picture away.
                guard let self, postedAt >= self.resumedAt else { return }
                self.checkLayer("(its notification)", failedToDecode: error)
            }
        })
        layerObservers.append(center.addObserver(forName: .AVSampleBufferDisplayLayerRequiresFlushToResumeDecodingDidChange,
                                                 object: layer, queue: nil) { [weak self] _ in
            self?.renderQueue?.async { [weak self] in self?.checkLayer("(its notification)") }
        })
    }

    /// Thread-safe: AVSampleBufferDisplayLayer's enqueue/flush are documented as safe off main.
    func apply(_ ps: ParameterSets) {
        // The host repeats the parameter sets with every keyframe. Only a real change (a new source,
        // a resize) needs a new format description and a blank layer; a repeat must not flicker.
        let encoded = ps.encoded()
        if encoded == lastParameterSets, formatDescription != nil { return }
        lastParameterSets = encoded
        let buffers = ps.sets.map { set -> UnsafeMutablePointer<UInt8> in
            let p = UnsafeMutablePointer<UInt8>.allocate(capacity: set.count)
            set.copyBytes(to: p, count: set.count)
            return p
        }
        defer { buffers.forEach { $0.deallocate() } }
        let pointers = buffers.map { UnsafePointer($0) }
        let sizes = ps.sets.map(\.count)

        var desc: CMVideoFormatDescription?
        let status = CMVideoFormatDescriptionCreateFromHEVCParameterSets(
            allocator: nil, parameterSetCount: pointers.count, parameterSetPointers: pointers,
            parameterSetSizes: sizes, nalUnitHeaderLength: Int32(ps.nalUnitHeaderLength),
            extensions: nil, formatDescriptionOut: &desc)
        guard status == noErr, let desc else { print("format description failed: \(status)"); return }
        formatDescription = desc
        waitingForKeyframe = true
        let dimensions = CMVideoFormatDescriptionGetDimensions(desc)
        let size = CGSize(width: CGFloat(dimensions.width), height: CGFloat(dimensions.height))
        DispatchQueue.main.async { [weak self] in self?.onFrameSize?(size) }
        // Remove the last frame too: switching sources should show black until the new keyframe,
        // not the previous window frozen in place.
        layer.flushAndRemoveImage()
    }

    /// A locked Mac (docs/locked-mac-plan.md): the picture removed at once, nothing shown until the next
    /// keyframe, the format kept. On `renderQueue` (the client's network queue), as `apply` and `enqueue`.
    func blank() {
        waitingForKeyframe = true
        layer.flushAndRemoveImage()
    }

    /// Session over: drop the picture and forget the format so the next Mac starts clean.
    func clear() {
        formatDescription = nil
        lastParameterSets = nil
        waitingForKeyframe = true
        #if DEBUG
        interruptedAt = nil
        #endif
        layer.flushAndRemoveImage()
        // The view's copy of the size is main-thread state; the client zeroes its own alongside.
        DispatchQueue.main.async { [weak self] in self?.onCleared?() }
    }

    func enqueue(_ data: Data, isKeyframe: Bool) {
        guard let desc = formatDescription else { return }
        let resuming = waitingForKeyframe
        if waitingForKeyframe {
            guard isKeyframe else { return }
            waitingForKeyframe = false
        }

        let count = data.count
        var block: CMBlockBuffer?
        guard CMBlockBufferCreateWithMemoryBlock(allocator: nil, memoryBlock: nil, blockLength: count, blockAllocator: nil,
                                                 customBlockSource: nil, offsetToData: 0, dataLength: count, flags: 0,
                                                 blockBufferOut: &block) == noErr, let block,
              CMBlockBufferAssureBlockMemory(block) == noErr else { return }
        let replaced = data.withUnsafeBytes { raw in
            CMBlockBufferReplaceDataBytes(with: raw.baseAddress!, blockBuffer: block, offsetIntoDestination: 0, dataLength: count)
        }
        guard replaced == noErr else { return }

        var timing = CMSampleTimingInfo(duration: .invalid, presentationTimeStamp: .invalid, decodeTimeStamp: .invalid)
        var size = count
        var sample: CMSampleBuffer?
        guard CMSampleBufferCreateReady(allocator: nil, dataBuffer: block, formatDescription: desc, sampleCount: 1,
                                        sampleTimingEntryCount: 1, sampleTimingArray: &timing,
                                        sampleSizeEntryCount: 1, sampleSizeArray: &size,
                                        sampleBufferOut: &sample) == noErr, let sample else { return }

        // Show each frame as soon as it decodes instead of scheduling by timestamp.
        if let attachments = CMSampleBufferGetSampleAttachmentsArray(sample, createIfNecessary: true) as NSArray?,
           let first = attachments.firstObject as? NSMutableDictionary {
            first[kCMSampleAttachmentKey_DisplayImmediately as String] = true
        }

        var lost: Error?
        #if DEBUG
        if resuming, interruptedAt != nil, keyframesToLose > 0 {     // -SillKeyframeLost
            keyframesToLose -= 1
            print("display: -SillKeyframeLost: the keyframe that ends the wait is thrown away, as though the layer still read failed (\(keyframesToLose) more)")
            lost = NSError(domain: "SillKeyframeLost", code: 0)
        }
        #endif
        if checkLayer("at a frame", failedToDecode: lost, droppingKeyframe: resuming) { return }
        if resuming { resumedAt = CACurrentMediaTime() }
        layer.enqueue(sample)
        if resuming {
            #if DEBUG
            if let at = interruptedAt {
                print("display: the picture is back, \(Int(((CACurrentMediaTime() - at) * 1000).rounded())) ms after it was interrupted")
                interruptedAt = nil
            }
            armLayerFailure()
            #endif
            onPictureBack?()
        }
    }

    /// Whether the picture was interrupted: the layer failed (its `status`, with its `error`), could
    /// not decode a frame (`failedToDecode`, from its notification), or needs a flush before it
    /// decodes again (Sill was in the background, or another app took the decoder). If so the layer
    /// is flushed (it keeps the last image it showed), waits for a keyframe, and `onNeedsKeyframe` is
    /// told, since a still window on the Mac sends none. The Mac sends its parameter sets before
    /// every keyframe and every sample carries the format, so nothing else needs sending again. From
    /// each frame let through, the layer's notifications, and the picture's window becoming active
    /// (StreamClient). `droppingKeyframe`: the frame is the keyframe that ends the wait, which the
    /// flush throws away: `onPictureBack` is told first, so the client counts the picture back and
    /// lost again and asks again at a repeat's spacing (KeyframeRecovery), rather than taking the
    /// layer's word as part of an interruption whose keyframe already came. On `renderQueue`. True
    /// when it flushed.
    @discardableResult
    func checkLayer(_ why: String, failedToDecode: Error? = nil, droppingKeyframe: Bool = false) -> Bool {
        guard formatDescription != nil else { return false }    // no picture yet: nothing to lose
        let failed = layer.status == .failed || layer.error != nil
        let needsFlush = layer.requiresFlushToResumeDecoding
        guard failed || needsFlush || failedToDecode != nil else { return false }
        #if DEBUG
        let what = failedToDecode.map { "could not decode a frame (\(($0 as NSError).code))" }
            ?? (failed ? "failed (\(layer.error.map { "\(($0 as NSError).domain) \(($0 as NSError).code)" } ?? "no error"))"
                       : "needs a flush to decode again")
        print("display: the picture was interrupted \(why): the layer \(what)\(needsFlush && failed ? " and needs a flush" : ""); flushed"
              + (droppingKeyframe ? " with the keyframe it waited for" : "") + ", waiting for a keyframe")
        if interruptedAt == nil { interruptedAt = CACurrentMediaTime() }
        #endif
        layer.flush()
        waitingForKeyframe = true
        if droppingKeyframe { onPictureBack?() }    // first: both reach the client in this order
        onNeedsKeyframe?()
        return true
    }

    #if DEBUG
    /// When the picture was first interrupted, for the console's "back, N ms after" line.
    private var interruptedAt: CFTimeInterval?
    /// `-SillKeyframeLost <n>` (ContentView's harness contract): the first n keyframes that end a wait
    /// after an interruption are thrown away by `checkLayer`'s flush, as though the layer still read
    /// failed when they came (as it can while another app holds the decoder), so the client's next
    /// ask runs for real.
    private var keyframesToLose = UserDefaults.standard.integer(forKey: "SillKeyframeLost")
    /// `-SillLayerFail <s>[,<s>…]` (ContentView's harness contract): at each of these seconds after the
    /// launch's first picture, a frame that cannot decode goes onto the layer, so the recovery runs for
    /// real: the layer's notification, the flush, the client's one ask (kind 44) and the Mac's keyframe.
    private static let layerFailTimes: [Double] = (UserDefaults.standard.string(forKey: "SillLayerFail") ?? "")
        .split(whereSeparator: { $0 == "," || $0 == " " }).compactMap { Double($0) }.filter { $0 > 0 }
    private var layerFailArmed = true

    /// On the first picture of the launch (`enqueue`, on `renderQueue`).
    private func armLayerFailure() {
        guard layerFailArmed, !Self.layerFailTimes.isEmpty, let queue = renderQueue else { return }
        layerFailArmed = false
        print("display: -SillLayerFail: a frame that cannot decode goes onto the layer at \(Self.layerFailTimes) s")
        for time in Self.layerFailTimes {
            queue.asyncAfter(deadline: .now() + time) { [weak self] in self?.breakLayer() }
        }
    }

    /// A sample of noise behind an HEVC NAL length far longer than the sample, marked a keyframe to be
    /// shown at once, in the stream's own format: the decoder refuses it.
    private func breakLayer() {
        guard let desc = formatDescription else { print("display: -SillLayerFail: no picture to break"); return }
        var bytes: [UInt8] = [0x7F, 0xFF, 0xFF, 0xFF, 0x26, 0x01]
        bytes += (0..<506).map { _ in UInt8.random(in: 0...255) }
        var block: CMBlockBuffer?
        var sample: CMSampleBuffer?
        var size = bytes.count
        var timing = CMSampleTimingInfo(duration: .invalid, presentationTimeStamp: .invalid, decodeTimeStamp: .invalid)
        guard CMBlockBufferCreateWithMemoryBlock(allocator: nil, memoryBlock: nil, blockLength: bytes.count, blockAllocator: nil,
                                                 customBlockSource: nil, offsetToData: 0, dataLength: bytes.count, flags: 0,
                                                 blockBufferOut: &block) == noErr, let block,
              CMBlockBufferReplaceDataBytes(with: bytes, blockBuffer: block, offsetIntoDestination: 0, dataLength: bytes.count) == noErr,
              CMSampleBufferCreateReady(allocator: nil, dataBuffer: block, formatDescription: desc, sampleCount: 1,
                                        sampleTimingEntryCount: 1, sampleTimingArray: &timing, sampleSizeEntryCount: 1,
                                        sampleSizeArray: &size, sampleBufferOut: &sample) == noErr, let sample else {
            print("display: -SillLayerFail: could not make the frame"); return
        }
        if let attachments = CMSampleBufferGetSampleAttachmentsArray(sample, createIfNecessary: true) as NSArray?,
           let first = attachments.firstObject as? NSMutableDictionary {
            first[kCMSampleAttachmentKey_DisplayImmediately as String] = true
        }
        print("display: -SillLayerFail: a frame that cannot decode goes onto the layer now")
        layer.enqueue(sample)
    }
    #endif
}
