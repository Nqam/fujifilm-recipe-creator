import Foundation

enum PtpWireCodec {
    // MARK: - PTP Operation & Response Codes (ISO 15740)
    static let opGetDeviceInfo: UInt16 = 0x1001
    static let opOpenSession: UInt16 = 0x1002
    static let opCloseSession: UInt16 = 0x1003
    static let opGetDevicePropValue: UInt16 = 0x1015
    static let opSetDevicePropValue: UInt16 = 0x1016

    static let respOK: UInt16 = 0x2001
    static let respGeneralError: UInt16 = 0x2002
    static let respOperationNotSupported: UInt16 = 0x2005
    static let respDevicePropNotSupported: UInt16 = 0x200A
    static let respDeviceBusy: UInt16 = 0x2019
    static let respInvalidDevicePropValue: UInt16 = 0x201C
    static let respSessionAlreadyOpen: UInt16 = 0x201E

    // MARK: - Fujifilm X-M5 Custom Bank PTP Properties (0xD18C-0xD1A2)
    static let propUsbMode: UInt32 = 0xD16E
    static let propSlotSelector: UInt32 = 0xD18C
    static let propSlotName: UInt32 = 0xD18D
    // Intentionally NOT written: 0xD18E (Image Size), 0xD18F (Image Quality),
    // 0xD198 (Smooth Skin), 0xD1A3 (Lens Mod Opt), 0xD1A4 (Color Space).
    static let propDynamicRange: UInt32 = 0xD190
    static let propDRangePriority: UInt32 = 0xD191
    static let propFilmSimulation: UInt32 = 0xD192
    static let propMonoWarmCool: UInt32 = 0xD193
    static let propMonoMagentaGreen: UInt32 = 0xD194
    static let propGrainEffect: UInt32 = 0xD195
    static let propColorChrome: UInt32 = 0xD196
    static let propColorChromeFxBlue: UInt32 = 0xD197
    static let propWhiteBalance: UInt32 = 0xD199
    static let propWbShiftR: UInt32 = 0xD19A
    static let propWbShiftB: UInt32 = 0xD19B
    static let propColorTempKelvin: UInt32 = 0xD19C
    static let propHighlightTone: UInt32 = 0xD19D
    static let propShadowTone: UInt32 = 0xD19E
    static let propColor: UInt32 = 0xD19F
    static let propSharpness: UInt32 = 0xD1A0
    static let propHighIsoNR: UInt32 = 0xD1A1
    static let propClarity: UInt32 = 0xD1A2

    // Non-linear High ISO NR lookup table confirmed on X-M5 firmware 1.30
    static let nrEncodeMap: [Int: UInt16] = [
        -4: 0x8000,
        -3: 0x7000,
        -2: 0x4000,
        -1: 0x3000,
         0: 0x2000,
         1: 0x1000,
         2: 0x0000,
         3: 0x6000,
         4: 0x5000
    ]

    static let nrDecodeMap: [UInt16: Int] = {
        var map: [UInt16: Int] = [:]
        for (k, v) in nrEncodeMap {
            map[v] = k
        }
        return map
    }()

    // MARK: - Container Building & Parsing

    /// Builds a standard ISO 15740 little-endian PTP Command Block Container.
    static func buildCommandContainer(
        opCode: UInt16,
        transactionID: UInt32,
        params: [UInt32] = []
    ) -> Data {
        let totalLength = UInt32(12 + params.count * 4)
        var data = Data(capacity: Int(totalLength))
        appendLE(totalLength, to: &data)
        appendLE(UInt16(0x0001), to: &data) // Command Container Type
        appendLE(opCode, to: &data)
        appendLE(transactionID, to: &data)
        for param in params {
            appendLE(param, to: &data)
        }
        return data
    }

    /// Parses the PTP Response Code from ImageCaptureCore's `responseData`.
    /// Standard PTP Response Container places Response Code at bytes 6..<8 (LE).
    static func parseResponseCode(from responseData: Data) -> UInt16? {
        if responseData.count >= 8 {
            return decodeUInt16LE(responseData, offset: 6)
        }
        if responseData.count >= 2 {
            return decodeUInt16LE(responseData, offset: 0)
        }
        return nil
    }

    // MARK: - Primitive Little-Endian Codecs

    static func encodeUInt16LE(_ value: UInt16) -> Data {
        var le = value.littleEndian
        return Data(bytes: &le, count: MemoryLayout<UInt16>.size)
    }

    static func decodeUInt16LE(_ data: Data, offset: Int = 0) -> UInt16? {
        guard offset >= 0, offset + 2 <= data.count else { return nil }
        return UInt16(data[offset]) | (UInt16(data[offset + 1]) << 8)
    }

    static func decodeInt16LE(_ data: Data, offset: Int = 0) -> Int16? {
        guard let u16 = decodeUInt16LE(data, offset: offset) else { return nil }
        return Int16(bitPattern: u16)
    }

    static func toUInt16BitPattern(_ signedValue: Int) -> UInt16 {
        let clamped = max(Int(Int16.min), min(Int(Int16.max), signedValue))
        return UInt16(bitPattern: Int16(clamped))
    }

    static func encodeTimes10(_ value: Double) -> UInt16 {
        toUInt16BitPattern(Int((value * 10.0).rounded()))
    }

    static func decodeDiv10(_ data: Data) -> Double {
        guard let s16 = decodeInt16LE(data, offset: 0) else { return 0 }
        return Double(s16) / 10.0
    }

    static func decodeIntDiv10(_ data: Data) -> Int {
        guard let s16 = decodeInt16LE(data, offset: 0) else { return 0 }
        return Int((Double(s16) / 10.0).rounded())
    }

    // MARK: - PTP UCS-2LE Strings (Slot Names & DeviceInfo)

    static func encodePtpString(_ text: String, fallback: String = "Recipe") -> Data {
        let asciiAllowed = text.unicodeScalars
            .filter { $0.value >= 0x20 && $0.value <= 0x7E }
            .map { Character($0) }
        let cleaned = String(asciiAllowed).trimmingCharacters(in: .whitespacesAndNewlines)
        let finalStr = String((cleaned.isEmpty ? fallback : cleaned).prefix(15))

        let charCountWithNull = UInt8(finalStr.utf16.count + 1)
        var data = Data(capacity: 1 + Int(charCountWithNull) * 2)
        data.append(charCountWithNull)
        for unit in finalStr.utf16 {
            appendLE(unit, to: &data)
        }
        appendLE(UInt16(0), to: &data)
        return data
    }

    static func decodePtpString(_ data: Data) -> String {
        guard let count = data.first, count > 0 else { return "" }
        var units: [UInt16] = []
        var offset = 1
        let maxChars = Int(count) - 1
        while offset + 1 < data.count && units.count < maxChars {
            let unit = UInt16(data[offset]) | (UInt16(data[offset + 1]) << 8)
            if unit == 0 { break }
            units.append(unit)
            offset += 2
        }
        return String(utf16CodeUnits: units, count: units.count)
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    /// Parses Manufacturer + Model from PTP GetDeviceInfo (0x1001) payload.
    static func parseDeviceInfoModel(from data: Data) -> String? {
        guard data.count > 20 else { return nil }
        var off = 8

        func skipString() -> Bool {
            guard off < data.count else { return false }
            let n = Int(data[off])
            off += 1 + n * 2
            return off <= data.count
        }

        func skipUInt16Array() -> Bool {
            guard off + 4 <= data.count else { return false }
            let count = Int(UInt32(data[off]) |
                            (UInt32(data[off + 1]) << 8) |
                            (UInt32(data[off + 2]) << 16) |
                            (UInt32(data[off + 3]) << 24))
            off += 4 + count * 2
            return off <= data.count
        }

        func readString() -> String? {
            guard off < data.count else { return nil }
            let n = Int(data[off])
            let end = off + 1 + n * 2
            guard end <= data.count else { return nil }
            let s = decodePtpString(data.subdata(in: off..<end))
            off = end
            return s
        }

        guard skipString() else { return nil } // VendorExtensionDesc
        off += 2 // FunctionalMode
        guard skipUInt16Array(), // OperationsSupported
              skipUInt16Array(), // EventsSupported
              skipUInt16Array(), // DevicePropertiesSupported
              skipUInt16Array(), // CaptureFormats
              skipUInt16Array()  // ImageFormats
        else { return nil }

        _ = readString() // Manufacturer
        let model = readString()
        if let model, !model.isEmpty {
            return model
        }
        return nil
    }

    // MARK: - X-M5 Dependency-Ordered Write Plan

    static func buildWriteOperations(for recipe: FilmRecipe) -> [(prop: UInt32, value: UInt16, label: String)] {
        let s = recipe.settings
        let sim = recipe.simulation

        var ops: [(UInt32, UInt16, String)] = [
            (propDRangePriority, s.dRangePriority.ptpWire, "D-Range Priority"),
            (propFilmSimulation, sim.ptpCode, "Film Simulation"),
            (propGrainEffect, s.grainEffect.ptpWrite, "Grain Effect"),
            (propColorChrome, s.colorChromeEffect.ptpWire, "Color Chrome"),
            (propColorChromeFxBlue, s.colorChromeFxBlue.ptpWire, "Color Chrome FX Blue"),
            (propWhiteBalance, s.whiteBalance.ptpWire, "White Balance")
        ]

        if s.whiteBalance == .colorTemp {
            let kelvin = UInt16(max(2500, min(10000, s.wbColorTemp)))
            ops.append((propColorTempKelvin, kelvin, "Color Temp (K)"))
        }

        ops.append((propWbShiftR, toUInt16BitPattern(s.wbShiftR), "WB Shift R"))
        ops.append((propWbShiftB, toUInt16BitPattern(s.wbShiftB), "WB Shift B"))

        if s.dRangePriority == .off {
            ops.append((propDynamicRange, s.dynamicRange.ptpWire, "Dynamic Range"))
            ops.append((propHighlightTone, encodeTimes10(s.highlight), "Highlight Tone"))
            ops.append((propShadowTone, encodeTimes10(s.shadow), "Shadow Tone"))
        }

        if sim.isMonochrome {
            if sim.supportsMonoToning {
                ops.append((propMonoWarmCool, toUInt16BitPattern(s.monoWC * 10), "Mono Warm/Cool"))
                ops.append((propMonoMagentaGreen, toUInt16BitPattern(s.monoMG * 10), "Mono Magenta/Green"))
            }
        } else {
            ops.append((propColor, toUInt16BitPattern(s.color * 10), "Color"))
        }

        ops.append((propSharpness, toUInt16BitPattern(s.sharpness * 10), "Sharpness"))
        ops.append((propHighIsoNR, nrEncodeMap[s.highIsoNR] ?? 0x2000, "High ISO NR"))
        ops.append((propClarity, toUInt16BitPattern(s.clarity * 10), "Clarity"))

        return ops
    }

    static func hexString(_ data: Data, maxBytes: Int = 32) -> String {
        let prefix = data.prefix(maxBytes).map { String(format: "%02X", $0) }.joined(separator: " ")
        return data.count > maxBytes ? "\(prefix) ... (\(data.count)B)" : prefix
    }

    private static func appendLE<T: FixedWidthInteger>(_ value: T, to data: inout Data) {
        var le = value.littleEndian
        data.append(Data(bytes: &le, count: MemoryLayout<T>.size))
    }
}
