import Foundation

/// Parses Fujifilm MakerNote tag 0x1438 (ImageCount / shutter actuations)
/// from original Fujifilm JPEG or RAF files without external dependencies.
enum FujiMakerNotesParser {
    private static let tagExifIfd = 0x8769
    private static let tagMakerNote = 0x927C
    private static let tagFujiImageCount = 0x1438

    static func parseImageCount(fromFileURL url: URL) -> Int? {
        let didStart = url.startAccessingSecurityScopedResource()
        defer {
            if didStart { url.stopAccessingSecurityScopedResource() }
        }
        guard let handle = try? FileHandle(forReadingFrom: url) else { return nil }
        defer { try? handle.close() }

        let prefix = handle.readData(ofLength: 128)
        guard prefix.count >= 16 else { return nil }

        let isRaf = prefix.count >= 92 && String(data: prefix.subdata(in: 0..<16), encoding: .ascii) == "FUJIFILMCCD-RAW "
        if isRaf {
            let jpegOffset = UInt64(readU32BE(prefix, offset: 0x54))
            guard jpegOffset >= 16, jpegOffset <= 64 * 1024 * 1024 else { return nil }
            try? handle.seek(toOffset: jpegOffset)
            let jpegHeader = handle.readData(ofLength: 256 * 1024)
            guard jpegHeader.count >= 32 else { return nil }
            return parseFromJpegData(jpegHeader)
        }

        let rest = handle.readData(ofLength: 256 * 1024 - prefix.count)
        var jpegData = prefix
        jpegData.append(rest)
        return parseFromJpegData(jpegData)
    }

    static func parseImageCount(fromData data: Data) -> Int? {
        guard data.count >= 16, data.count <= 2 * 1024 * 1024 else { return nil }
        if data.count >= 92, String(data: data.subdata(in: 0..<16), encoding: .ascii) == "FUJIFILMCCD-RAW " {
            let jpegOffset = Int(readU32BE(data, offset: 0x54))
            guard jpegOffset > 0, jpegOffset < data.count - 16 else { return nil }
            return parseFromJpegData(data.subdata(in: jpegOffset..<data.count))
        }
        return parseFromJpegData(data)
    }

    private static func parseFromJpegData(_ data: Data) -> Int? {
        let length = data.count
        guard length >= 16, data[0] == 0xFF, data[1] == 0xD8 else { return nil }

        var pos = 2
        var segments = 0
        while pos + 4 <= length && segments < 512 {
            segments += 1
            if data[pos] != 0xFF { break }
            let marker = Int(data[pos + 1])
            pos += 2
            if marker == 0xDA || marker == 0xD9 { break }
            if marker == 0x00 || (marker >= 0xD0 && marker <= 0xD7) || marker == 0x01 { continue }
            guard pos + 2 <= length else { break }
            let segLen = readU16BE(data, offset: pos)
            guard segLen >= 2, pos + segLen <= length else { break }
            if marker == 0xE1 && segLen >= 8 {
                if data.subdata(in: (pos + 2)..<(pos + 8)) == Data([0x45, 0x78, 0x69, 0x66, 0x00, 0x00]) {
                    let tiffStart = pos + 8
                    let tiffEnd = pos + segLen
                    return parseTiffForFujiImageCount(data, tiffStart: tiffStart, tiffEnd: tiffEnd)
                }
            }
            pos += segLen
        }
        return nil
    }

    private static func parseTiffForFujiImageCount(_ data: Data, tiffStart: Int, tiffEnd: Int) -> Int? {
        guard tiffStart + 8 <= tiffEnd else { return nil }
        let order = String(data: data.subdata(in: tiffStart..<(tiffStart + 2)), encoding: .ascii)
        let le: Bool
        switch order {
        case "II": le = true
        case "MM": le = false
        default: return nil
        }

        guard readU16(data, offset: tiffStart + 2, le: le) == 42 else { return nil }
        let ifd0Rel = Int(readU32(data, offset: tiffStart + 4, le: le))
        guard ifd0Rel >= 8, ifd0Rel <= tiffEnd - tiffStart else { return nil }
        let ifd0 = tiffStart + ifd0Rel
        guard let exifIfdRel = findIfdTagEntry(data, ifdStart: ifd0, limit: tiffEnd, le: le, targetTag: tagExifIfd)?.valueOrOffset,
              exifIfdRel >= 8, exifIfdRel <= tiffEnd - tiffStart else {
            return nil
        }
        let exifIfd = tiffStart + exifIfdRel
        guard let makerEntry = findIfdTagEntry(data, ifdStart: exifIfd, limit: tiffEnd, le: le, targetTag: tagMakerNote),
              makerEntry.count >= 14,
              makerEntry.valueOrOffset >= 8,
              makerEntry.valueOrOffset <= tiffEnd - tiffStart else {
            return nil
        }

        let makerStart = tiffStart + makerEntry.valueOrOffset
        guard makerStart >= tiffStart, makerStart + 14 <= tiffEnd else { return nil }
        guard String(data: data.subdata(in: makerStart..<(makerStart + 8)), encoding: .ascii) == "FUJIFILM" else {
            return nil
        }

        let fujiIfdRel = Int(readU32(data, offset: makerStart + 8, le: true))
        guard fujiIfdRel >= 12, fujiIfdRel <= tiffEnd - makerStart else { return nil }
        let fujiIfd = makerStart + fujiIfdRel
        if let count = findIfdTagIntValue(data, ifdStart: fujiIfd, limit: tiffEnd, le: true, targetTag: tagFujiImageCount),
           count > 0 {
            return count
        }
        return nil
    }

    private static func findIfdTagIntValue(_ data: Data, ifdStart: Int, limit: Int, le: Bool, targetTag: Int) -> Int? {
        guard ifdStart >= 0, ifdStart + 2 <= limit else { return nil }
        let count = min(readU16(data, offset: ifdStart, le: le), 512)
        var pos = ifdStart + 2
        for _ in 0..<count {
            if pos + 12 > limit { break }
            let tag = readU16(data, offset: pos, le: le)
            if tag == targetTag {
                let type = readU16(data, offset: pos + 2, le: le)
                switch type {
                case 3: return readU16(data, offset: pos + 8, le: le)
                case 4: return Int(readU32(data, offset: pos + 8, le: le))
                default: return nil
                }
            }
            pos += 12
        }
        return nil
    }

    private static func findIfdTagEntry(
        _ data: Data,
        ifdStart: Int,
        limit: Int,
        le: Bool,
        targetTag: Int
    ) -> (type: Int, count: Int, valueOrOffset: Int)? {
        guard ifdStart >= 0, ifdStart + 2 <= limit else { return nil }
        let count = min(readU16(data, offset: ifdStart, le: le), 512)
        var pos = ifdStart + 2
        for _ in 0..<count {
            if pos + 12 > limit { break }
            let tag = readU16(data, offset: pos, le: le)
            if tag == targetTag {
                let type = readU16(data, offset: pos + 2, le: le)
                let valCount = Int(readU32(data, offset: pos + 4, le: le))
                let valOffset = Int(readU32(data, offset: pos + 8, le: le))
                return (type, valCount, valOffset)
            }
            pos += 12
        }
        return nil
    }

    private static func readU16BE(_ data: Data, offset: Int) -> Int {
        (Int(data[offset]) << 8) | Int(data[offset + 1])
    }

    private static func readU32BE(_ data: Data, offset: Int) -> UInt32 {
        (UInt32(data[offset]) << 24) |
        (UInt32(data[offset + 1]) << 16) |
        (UInt32(data[offset + 2]) << 8) |
        UInt32(data[offset + 3])
    }

    private static func readU16(_ data: Data, offset: Int, le: Bool) -> Int {
        let b0 = Int(data[offset])
        let b1 = Int(data[offset + 1])
        return le ? ((b1 << 8) | b0) : ((b0 << 8) | b1)
    }

    private static func readU32(_ data: Data, offset: Int, le: Bool) -> UInt32 {
        let b0 = UInt32(data[offset])
        let b1 = UInt32(data[offset + 1])
        let b2 = UInt32(data[offset + 2])
        let b3 = UInt32(data[offset + 3])
        return le
            ? ((b3 << 24) | (b2 << 16) | (b1 << 8) | b0)
            : ((b0 << 24) | (b1 << 16) | (b2 << 8) | b3)
    }
}
