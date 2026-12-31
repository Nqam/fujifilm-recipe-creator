import CoreGraphics
import Foundation
import UIKit

struct PhotoAnalysisResult {
    let recipe: FilmRecipe
    let reason: String
}

enum PhotoToRecipeAnalyzer {
    static func analyze(image: UIImage, sourceName: String? = nil, lang: AppLanguage = .system) -> PhotoAnalysisResult? {
        let scaled = PreviewImageLoader.shared.downscale(image, maxDimension: 256)
        guard let cg = PreviewImageLoader.shared.normalizedRGBAImage(scaled) else {
            return nil
        }
        let targetW = cg.width
        let targetH = cg.height
        var rgba = [UInt8](repeating: 0, count: targetW * targetH * 4)
        let colorSpace = PreviewImageLoader.sRGBColorSpace
        let bitmapInfo = CGImageAlphaInfo.premultipliedLast.rawValue | CGBitmapInfo.byteOrder32Big.rawValue
        guard let ctx = CGContext(
            data: &rgba,
            width: targetW,
            height: targetH,
            bitsPerComponent: 8,
            bytesPerRow: targetW * 4,
            space: colorSpace,
            bitmapInfo: bitmapInfo
        ) else {
            return nil
        }
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: targetW, height: targetH))
        return analyzeRgba(rgba, width: targetW, height: targetH, sourceName: sourceName, lang: lang)
    }

    static func analyzeRgba(_ data: [UInt8], width: Int, height: Int, sourceName: String?, lang: AppLanguage = .system) -> PhotoAnalysisResult {
        let total = width * height
        var lumaHist = [Int](repeating: 0, count: 256)
        var satValues: [Double] = []
        satValues.reserveCapacity(total / 2)

        var sumR = 0.0, sumG = 0.0, sumB = 0.0, sumSat = 0.0
        var midCount = 0, midRB = 0.0, midGM = 0.0
        var shadowCount = 0, shadowRB = 0.0
        var highCount = 0, highRB = 0.0
        var highSatCount = 0
        var warmHueCount = 0, greenHueCount = 0, blueHueCount = 0, hueTotal = 0

        for i in 0..<total {
            let idx = i * 4
            let r = Double(data[idx]) / 255.0
            let g = Double(data[idx + 1]) / 255.0
            let b = Double(data[idx + 2]) / 255.0

            sumR += r; sumG += g; sumB += b
            let luma = 0.2126 * r + 0.7152 * g + 0.0722 * b
            let bin = max(0, min(255, Int((luma * 255.0).rounded())))
            lumaHist[bin] += 1

            let maxC = max(r, g, b)
            let minC = min(r, g, b)
            let delta = maxC - minC
            let sat = maxC > 0.001 ? delta / maxC : 0.0

            if luma > 0.05 && luma < 0.96 {
                satValues.append(sat)
                sumSat += sat
                if sat > 0.52 { highSatCount += 1 }
            }

            let rb = r - b
            let gm = g - (r + b) * 0.5
            if luma < 0.26 {
                shadowCount += 1; shadowRB += rb
            } else if luma > 0.74 {
                highCount += 1; highRB += rb
            } else {
                midCount += 1; midRB += rb; midGM += gm
            }

            if sat > 0.14 && delta > 0.01 {
                var hue: Double
                if maxC == r { hue = ((g - b) / delta).truncatingRemainder(dividingBy: 6) }
                else if maxC == g { hue = (b - r) / delta + 2 }
                else { hue = (r - g) / delta + 4 }
                hue *= 60.0
                if hue < 0 { hue += 360.0 }

                hueTotal += 1
                if hue < 65 || hue > 330 { warmHueCount += 1 }
                else if hue >= 70 && hue <= 165 { greenHueCount += 1 }
                else if hue > 165 && hue <= 265 { blueHueCount += 1 }
            }
        }

        func percentile(_ q: Double) -> Double {
            let target = Double(total) * q
            var acc = 0
            for b in 0..<256 {
                acc += lumaHist[b]
                if Double(acc) >= target { return Double(b) / 255.0 }
            }
            return 1.0
        }

        let p05 = percentile(0.05)
        let p25 = percentile(0.25)
        let p75 = percentile(0.75)
        let p95 = percentile(0.95)
        let contrastSpan = p95 - p05

        satValues.sort()
        let avgSat = satValues.isEmpty ? 0 : sumSat / Double(satValues.count)
        let p90Sat = satValues.isEmpty ? 0 : satValues[min(satValues.count - 1, Int(Double(satValues.count) * 0.9))]
        let highSatRatio = satValues.isEmpty ? 0 : Double(highSatCount) / Double(satValues.count)

        let meanR = sumR / Double(total)
        let meanG = sumG / Double(total)
        let meanB = sumB / Double(total)
        let globalRB = meanR - meanB
        let globalGM = meanG - (meanR + meanB) * 0.5

        let midCastRB = midCount > 0 ? midRB / Double(midCount) : globalRB
        let midCastGM = midCount > 0 ? midGM / Double(midCount) : globalGM
        let shadowWarmth = shadowCount > 0 ? shadowRB / Double(shadowCount) : midCastRB
        let highWarmth = highCount > 0 ? highRB / Double(highCount) : midCastRB
        let splitWarmHighCoolShadow = highWarmth - shadowWarmth

        var edgeSum = 0.0, edgeSamples = 0
        var flatNoiseSum = 0.0, flatSamples = 0
        for y in stride(from: 1, to: height - 1, by: 2) {
            for x in stride(from: 1, to: width - 1, by: 2) {
                let i = (y * width + x) * 4
                let c = 0.2126 * Double(data[i]) + 0.7152 * Double(data[i + 1]) + 0.0722 * Double(data[i + 2])
                let rIdx = i + 4
                let dIdx = i + width * 4
                let lIdx = i - 4
                let uIdx = i - width * 4
                let cr = 0.2126 * Double(data[rIdx]) + 0.7152 * Double(data[rIdx + 1]) + 0.0722 * Double(data[rIdx + 2])
                let cd = 0.2126 * Double(data[dIdx]) + 0.7152 * Double(data[dIdx + 1]) + 0.0722 * Double(data[dIdx + 2])
                let cl = 0.2126 * Double(data[lIdx]) + 0.7152 * Double(data[lIdx + 1]) + 0.0722 * Double(data[lIdx + 2])
                let cu = 0.2126 * Double(data[uIdx]) + 0.7152 * Double(data[uIdx + 1]) + 0.0722 * Double(data[uIdx + 2])

                let grad = abs(cr - cl) + abs(cd - cu)
                let lap = abs(4 * c - cr - cl - cd - cu) / 255.0
                edgeSum += lap
                edgeSamples += 1
                if grad < 18 {
                    flatNoiseSum += lap
                    flatSamples += 1
                }
            }
        }
        let edgeEnergy = edgeSamples > 0 ? edgeSum / Double(edgeSamples) : 0.04
        let flatNoise = flatSamples > 10 ? flatNoiseSum / Double(flatSamples) : 0.015

        var simulation: FilmSimulation = .provia
        var category: RecipeCategory = .universal
        var simBaselineSat = 0.34
        var reasonParts: [String] = []
        var isTintedMono = false

        let isMonochromeLike = p90Sat < 0.125 || avgSat < 0.065

        if isMonochromeLike {
            let tintStrength = hypot(globalRB, globalGM)
            if tintStrength < 0.025 {
                if contrastSpan > 0.72 || p05 < 0.08 {
                    simulation = .acros
                    reasonParts.append(L10n.tr("контрастное ч/б без цветового сдвига — выбрана плёнка ACROS", "high-contrast B&W — selected ACROS", lang: lang))
                } else {
                    simulation = .monochrome
                    reasonParts.append(L10n.tr("мягкое ч/б без цветового сдвига — выбрана плёнка MONOCHROME", "soft B&W — selected MONOCHROME", lang: lang))
                }
                category = .blackAndWhite
                simBaselineSat = 0
            } else if globalRB > 0.03 && globalRB < 0.085 && abs(globalGM) < 0.025 {
                simulation = .sepia
                category = .blackAndWhite
                simBaselineSat = 0
                reasonParts.append(L10n.tr("тёплое винтажное тонирование — выбрана плёнка SEPIA", "warm vintage toning — selected SEPIA", lang: lang))
            } else {
                simulation = .eternaBleachBypass
                category = .blackAndWhite
                isTintedMono = true
                simBaselineSat = 0.08
                reasonParts.append(L10n.tr("цветной монохром/дуотон — выбран ETERNA BLEACH BYPASS (Color -4) с тонированием ББ", "tinted monochrome — selected ETERNA BLEACH BYPASS (Color -4) with WB shift", lang: lang))
            }
        } else {
            let warmRatio = hueTotal > 0 ? Double(warmHueCount) / Double(hueTotal) : 0.33
            let blueRatio = hueTotal > 0 ? Double(blueHueCount) / Double(hueTotal) : 0.33
            let greenRatio = hueTotal > 0 ? Double(greenHueCount) / Double(hueTotal) : 0.33

            let scores: [(FilmSimulation, Double)] = [
                (.velvia, (avgSat > 0.36 ? (avgSat - 0.32) * 8 : -2) + highSatRatio * 3.5 + (contrastSpan > 0.62 ? 1.2 : 0)),
                (.astia, (avgSat >= 0.25 && avgSat <= 0.44 ? 2.2 : 0.5) + (p05 > 0.07 ? 1.4 : -0.5) + (contrastSpan < 0.68 ? 1.0 : 0)),
                (.classicChrome, (avgSat >= 0.14 && avgSat <= 0.31 ? 2.6 : 0) + (p05 < 0.11 ? 1.3 : 0) + (blueRatio > 0.25 ? 0.9 : 0)),
                (.classicNeg, (contrastSpan > 0.64 ? 2.1 : 0.4) + (splitWarmHighCoolShadow > 0.025 ? 2.4 : 0) + (avgSat >= 0.18 && avgSat <= 0.36 ? 1.4 : 0)),
                (.nostalgicNeg, (highWarmth > 0.03 ? 2.2 : 0) + (midCastRB > 0.03 ? 1.8 : 0) + (warmRatio > 0.4 ? 1.5 : 0) + (p05 < 0.12 ? 0.8 : 0)),
                (.eterna, (avgSat < 0.27 ? 2.0 : -1) + (contrastSpan < 0.58 ? 2.5 : -0.5) + (p05 > 0.09 ? 1.5 : 0)),
                (.eternaBleachBypass, (avgSat < 0.22 ? 2.4 : -1.5) + (contrastSpan > 0.62 ? 2.6 : -0.5)),
                (.realaAce, (avgSat >= 0.22 && avgSat <= 0.39 ? 1.9 : 0.5) + (contrastSpan >= 0.56 && contrastSpan <= 0.74 ? 1.5 : 0) + (abs(midCastRB) < 0.04 ? 1.0 : 0)),
                (.proNegStd, (avgSat >= 0.18 && avgSat <= 0.32 ? 1.6 : 0) + (contrastSpan < 0.56 ? 1.4 : 0) + (warmRatio > 0.35 ? 0.9 : 0)),
                (.provia, 1.5),
            ]
            simulation = scores.max(by: { $0.1 < $1.1 })?.0 ?? .provia

            let baselineBySim: [FilmSimulation: Double] = [
                .velvia: 0.48, .astia: 0.37, .provia: 0.34, .realaAce: 0.32,
                .proNegStd: 0.28, .nostalgicNeg: 0.33, .classicNeg: 0.29,
                .classicChrome: 0.24, .eterna: 0.22, .eternaBleachBypass: 0.15
            ]
            simBaselineSat = baselineBySim[simulation] ?? 0.32

            if blueRatio > 0.45 && contrastSpan > 0.6 { category = .cityArchitecture }
            else if greenRatio > 0.42 { category = .natureLandscape }
            else if warmRatio > 0.52 && highWarmth > 0.05 { category = .sunsetsSunrises }
            else if p75 < 0.35 { category = .night }
            else if simulation == .classicNeg || simulation == .eterna { category = .street }
            else if simulation == .nostalgicNeg { category = .travel }
            else { category = .universal }

            reasonParts.append(L10n.fmt("подобрана симуляция %@", "matched %@", lang: lang, simulation.shortName))
        }

        let dynamicRange: DynamicRange = (contrastSpan > 0.76 && p95 < 0.96 && p05 > 0.03)
            ? .dr400
            : (contrastSpan < 0.52 ? .dr100 : .dr200)

        let highlight = clampHalf((p95 - 0.84) * 14 - (p95 - p75 - 0.22) * 4, min: -2, max: 4)
        let shadow = clampHalf((0.14 - p05) * 16 + (0.28 - p25) * 4, min: -2, max: 4)
        let color = isTintedMono ? -4 : (isMonochromeLike ? 0 : clampInt((avgSat - simBaselineSat) * 18, min: -4, max: 4))

        var wbTemp = 5500
        var wbShiftR = 0
        var wbShiftB = 0
        if isTintedMono {
            wbTemp = clampInt((5500 + globalRB * 18000) / 100, min: 25, max: 100) * 100
            wbShiftR = clampInt(globalRB * 45 - globalGM * 35, min: -9, max: 9)
            wbShiftB = clampInt(-globalRB * 45 - globalGM * 25, min: -9, max: 9)
        } else if !isMonochromeLike {
            wbTemp = clampInt((5500 + midCastRB * 11000) / 100, min: 29, max: 85) * 100
            wbShiftR = clampInt(midCastRB * 18 - midCastGM * 22, min: -6, max: 6)
            wbShiftB = clampInt(-midCastRB * 18 - midCastGM * 18, min: -6, max: 6)
        }

        let ccEffect: ColorChromeLevel = isMonochromeLike ? .off : (p90Sat > 0.68 ? .strong : (p90Sat > 0.5 ? .weak : .off))
        let blueFrac = Double(blueHueCount) / Double(max(1, hueTotal))
        let ccBlue: ColorChromeLevel = isMonochromeLike ? .off : (blueFrac > 0.35 && p90Sat > 0.55 ? .strong : (blueFrac > 0.2 && p90Sat > 0.42 ? .weak : .off))

        let grain: GrainEffect = flatNoise > 0.036 ? .strongLarge : (flatNoise > 0.026 ? .strongSmall : (flatNoise > 0.017 ? .weakSmall : .off))
        let sharpness = clampInt((edgeEnergy - 0.042) * 65, min: -3, max: 3)
        let clarity = clampInt((contrastSpan - 0.62) * 8 + (edgeEnergy - 0.045) * 30, min: -4, max: 4)
        let highIsoNr = flatNoise > 0.02 ? -4 : -2

        let settings = RecipeSettings(
            dynamicRange: dynamicRange,
            dRangePriority: .off,
            whiteBalance: (isMonochromeLike && !isTintedMono) ? .daylight : .colorTemp,
            wbColorTemp: wbTemp,
            wbShiftR: wbShiftR,
            wbShiftB: wbShiftB,
            highlight: highlight,
            shadow: shadow,
            color: color,
            sharpness: sharpness,
            highIsoNR: highIsoNr,
            clarity: clarity,
            grainEffect: grain,
            colorChromeEffect: ccEffect,
            colorChromeFxBlue: ccBlue,
            monoWC: 0,
            monoMG: 0
        )

        if highlight != 0 || shadow != 0 {
            let hStr = highlight >= 0 ? "+\(highlight)" : "\(highlight)"
            let sStr = shadow >= 0 ? "+\(shadow)" : "\(shadow)"
            reasonParts.append(L10n.fmt("тона H%@ / S%@", "tones H%@ / S%@", lang: lang, hStr, sStr))
        }
        if settings.whiteBalance == .colorTemp {
            reasonParts.append(L10n.fmt("ББ %dK (R:%d, B:%d)", "WB %dK (R:%d, B:%d)", lang: lang, wbTemp, wbShiftR, wbShiftB))
        }

        let cleanName = sourceName.map { ($0 as NSString).deletingPathExtension.prefix(24) }.map(String.init) ?? "Photo Match"
        let reasonText = reasonParts.joined(separator: ", ")
        let today = ISO8601DateFormatter().string(from: Date()).prefix(10)

        let recipe = FilmRecipe(
            id: "photo-\(UUID().uuidString.prefix(8).lowercased())",
            name: "Photo: \(cleanName)",
            description: reasonText,
            cameraModels: ["Fujifilm X-M5"],
            category: category.rawValue,
            tags: ["photo-match"],
            author: "Photo Analyzer",
            version: 1,
            simulation: simulation,
            settings: settings,
            previewAsset: category.defaultPreviewFile,
            createdAt: String(today),
            updatedAt: String(today),
            isUserCreated: true
        )

        return PhotoAnalysisResult(recipe: recipe, reason: reasonText)
    }

    private static func clampHalf(_ v: Double, min minV: Double, max maxV: Double) -> Double {
        let r = (v * 2.0).rounded() / 2.0
        return Swift.max(minV, Swift.min(maxV, r))
    }

    private static func clampInt(_ v: Double, min minV: Int, max maxV: Int) -> Int {
        Swift.max(minV, Swift.min(maxV, Int(v.rounded())))
    }
}
