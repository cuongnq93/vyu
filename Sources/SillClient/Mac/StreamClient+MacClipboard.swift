import Foundation
import StreamProtocol

struct ClipboardNote: Equatable {
    var text: String
    var spoken: String
    var warning: Bool
    var at: TimeInterval
}

struct ClipboardReceipt: Equatable {
    let nonce: Data
    let changeCount: Int
    var late = false
}

// The clipboard, Sill.app's client side (kind 32; the spec's §7): the entry points StreamClient.swift
// calls, whose iOS app's versions are in iOSClient/StreamClient+Clipboard.swift. In plan 1 the client
// shares nothing: it never subscribes, so the other Mac sends none of its text, and nothing of this
// Mac's clipboard is read. Plan 3 replaces these with the sharing itself. Main thread.
extension StreamClient {
    /// This Mac's switch, Share Clipboard: on unless turned off. Its own preference, never sent.
    static let clipboardKey = "Sill.shareClipboard"
    static var clipboardOn: Bool {
        let defaults = UserDefaults.standard
        return defaults.object(forKey: clipboardKey) == nil || defaults.bool(forKey: clipboardKey)
    }
    func observeClipboardActivation() {}

    func hostClipboardChanged(_ value: Int?) {
        if hostClipboard != value { hostClipboard = value }
    }

    func clipboardMoved() {
        clipboardSubscribed = false
    }

    func resetClipboard() {
        hostClipboard = nil
        clipboardSubscribed = false
        clipboardSent = nil
        clipboardReceipt = nil
        clipboardNote = nil
    }

    func receiveClipboard(_ payload: Data) {}

    func clipboardReceiptCame(_ payload: Data) {}
}
