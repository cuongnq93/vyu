import Foundation

// The framing of a copy's files on the wire (kind 46, issue #5): `ClipboardFileMessage` alone, which
// needs StreamMessage.swift's big-endian helpers on Data, where ClipboardFiles.swift's rules and
// FileOffer's JSON need nothing but Foundation and so are compiled on their own by the checks that
// only want the limits (Tests/checks/away-quality).

/// A kind 46 payload. The first byte says which; a reader skips a type it does not know, as kind 43's
/// does. Binary for the chunk and the ack, JSON for the offer and the cancel.
///
///     type 1 offer   JSON FileOffer
///     type 2 chunk   transfer UInt32 · file UInt16 · offset UInt64 · bytes
///     type 3 cancel  JSON FileCancel
///     type 4 ack     transfer UInt32 · received UInt64
public enum ClipboardFileMessage: Equatable, Sendable {
    case offer(FileOffer)
    case chunk(transfer: Int, file: Int, offset: Int, bytes: Data)
    case cancel(FileCancel)
    case ack(transfer: Int, received: Int)

    public static let typeOffer: UInt8 = 1
    public static let typeChunk: UInt8 = 2
    public static let typeCancel: UInt8 = 3
    public static let typeAck: UInt8 = 4

    /// Before a chunk's bytes: the type, the transfer, the file and the offset.
    public static let chunkHeaderBytes = 15
    /// The caps a reader holds each type to. Part of the compatibility floor once a public build reads
    /// kind 46: a later sender keeps within them, and every one is under `StreamMessage.maxClientPayload`
    /// (1 MiB), so the same message goes either way.
    public static let maxOfferPayload = 64 * 1024
    public static let maxChunkPayload = chunkHeaderBytes + ClipboardFiles.chunkBytes
    public static let maxControlPayload = 4096

    public func serialized() -> Data {
        switch self {
        case .offer(let offer):
            var d = Data([Self.typeOffer]); d.append(Wire.encode(offer)); return d
        case .chunk(let transfer, let file, let offset, let bytes):
            var d = Data(capacity: Self.chunkHeaderBytes + bytes.count)
            d.append(Self.typeChunk)
            d.appendBigEndian(UInt32(truncatingIfNeeded: transfer))
            d.appendBigEndian(UInt16(truncatingIfNeeded: file))
            d.appendBigEndian(UInt64(truncatingIfNeeded: offset))
            d.append(bytes)
            return d
        case .cancel(let cancel):
            var d = Data([Self.typeCancel]); d.append(Wire.encode(cancel)); return d
        case .ack(let transfer, let received):
            var d = Data(capacity: 13)
            d.append(Self.typeAck)
            d.appendBigEndian(UInt32(truncatingIfNeeded: transfer))
            d.appendBigEndian(UInt64(truncatingIfNeeded: received))
            return d
        }
    }

    /// Nil for an empty payload, a type this build does not know, one over its cap, a header cut short,
    /// a chunk with no bytes, and JSON that does not decode. Never traps, whatever the input.
    public static func parse(_ payload: Data) -> ClipboardFileMessage? {
        guard let type = payload.first else { return nil }
        let d = Data(payload)       // indices from 0
        switch type {
        case typeOffer:
            guard d.count <= maxOfferPayload, let offer = Wire.decode(FileOffer.self, from: d.dropFirst()) else { return nil }
            return .offer(offer)
        case typeChunk:
            guard d.count <= maxChunkPayload, d.count > chunkHeaderBytes else { return nil }
            return .chunk(transfer: Int(d.readBigEndian(UInt32.self, at: 1)),
                          file: Int(d.readBigEndian(UInt16.self, at: 5)),
                          offset: Int(d.readBigEndian(UInt64.self, at: 7) & 0x7fff_ffff_ffff_ffff),
                          bytes: d.subdata(in: chunkHeaderBytes..<d.count))
        case typeCancel:
            guard d.count <= maxControlPayload, let cancel = Wire.decode(FileCancel.self, from: d.dropFirst()) else { return nil }
            return .cancel(cancel)
        case typeAck:
            guard d.count == 13 else { return nil }
            return .ack(transfer: Int(d.readBigEndian(UInt32.self, at: 1)),
                        received: Int(d.readBigEndian(UInt64.self, at: 5) & 0x7fff_ffff_ffff_ffff))
        default:
            return nil
        }
    }
}
