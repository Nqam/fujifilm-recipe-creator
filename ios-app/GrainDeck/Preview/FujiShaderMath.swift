import CoreGraphics
import CoreImage
import Foundation
import ImageIO
import simd
import UIKit

struct FujiShaderUniforms {
    var bypass: Int32 = 0
    var splitMode: Int32 = 0
    var splitPos: Float = 0.5
    var isMono: Int32 = 0
    var saturation: Float = 1.0
    var contrast: Float = 1.0
    var highlight: Float = 0.0
    var shadow: Float = 0.0
    var clarity: Float = 0.0
    var sharpness: Float = 0.0
    var highIsoNR: Float = 0.0
    var drCompression: Float = 0.0
    var colorChrome: Float = 0.0
    var colorChromeBlue: Float = 0.0
    var grainAmount: Float = 0.0
    var grainScale: Float = 900.0
    var scale: SIMD2<Float> = SIMD2<Float>(1, 1)
    var monoShift: SIMD2<Float> = SIMD2<Float>(0, 0)
    var wbGain: SIMD4<Float> = SIMD4<Float>(1, 1, 1, 1)
    var monoWeights: SIMD4<Float> = SIMD4<Float>(0.2126, 0.7152, 0.0722, 0)
}

enum FujiShaderMath {
    static func computeFilmSimParameters(_ sim: FilmSimulation) -> (sat: Float, contrast: Float, warmTint: Float, magTint: Float) {
        switch sim {
        case .provia: return (1.0, 1.0, 0.0, 0.0)
        case .velvia: return (1.38, 1.15, 0.02, 0.02)
        case .astia: return (1.05, 0.94, 0.02, 0.01)
        case .proNegHi: return (0.90, 1.06, 0.0, 0.0)
        case .proNegStd: return (0.80, 0.88, 0.0, 0.0)
        case .classicChrome: return (0.72, 1.12, 0.03, -0.02)
        case .realaAce: return (0.98, 1.06, 0.01, 0.0)
        case .classicNeg: return (0.88, 1.18, 0.05, -0.03)
        case .nostalgicNeg: return (0.95, 0.96, 0.08, 0.03)
        case .eterna: return (0.62, 0.82, -0.01, 0.0)
        case .eternaBleachBypass: return (0.36, 1.28, -0.02, 0.0)
        case .acros, .acrosYe, .acrosR, .acrosG: return (0.0, 1.16, 0.0, 0.0)
        case .monochrome, .monochromeYe, .monochromeR, .monochromeG: return (0.0, 1.04, 0.0, 0.0)
        case .sepia: return (0.0, 1.02, 0.08, 0.02)
        }
    }

    static func computeMonoFilterWeights(_ sim: FilmSimulation) -> SIMD4<Float> {
        switch sim {
        case .monochromeYe, .acrosYe: return SIMD4<Float>(0.42, 0.52, 0.06, 0)
        case .monochromeR, .acrosR: return SIMD4<Float>(0.65, 0.30, 0.05, 0)
        case .monochromeG, .acrosG: return SIMD4<Float>(0.18, 0.72, 0.10, 0)
        default: return SIMD4<Float>(0.2126, 0.7152, 0.0722, 0)
        }
    }

    static func computeWbGains(_ s: RecipeSettings, warmTint: Float, magTint: Float) -> SIMD4<Float> {
        var kelvinDelta: Float = 0
        var tintG: Float = 0
        switch s.whiteBalance {
        case .colorTemp:
            kelvinDelta = Float(s.wbColorTemp - 5500) / 4500.0
        case .daylight:
            kelvinDelta = 0.02
        case .shade:
            kelvinDelta = 0.18
        case .incandescent:
            kelvinDelta = -0.24
        case .autoAmbiencePriority:
            kelvinDelta = 0.09
        case .autoWhitePriority:
            kelvinDelta = -0.06
        case .fluorescent1:
            kelvinDelta = -0.06
            tintG = -0.04
        case .fluorescent2:
            kelvinDelta = 0.05
            tintG = -0.05
        case .fluorescent3:
            kelvinDelta = -0.10
            tintG = -0.03
        case .underwater:
            kelvinDelta = 0.26
        case .auto, .custom1, .custom2, .custom3:
            kelvinDelta = 0
        }
        let gainR = max(0.5, 1.0 + Float(s.wbShiftR) * 0.025 - Float(s.wbShiftB) * 0.008 + warmTint + kelvinDelta * 0.18)
        let gainG = max(0.5, 1.0 - magTint * 0.5 + tintG)
        let gainB = max(0.5, 1.0 + Float(s.wbShiftB) * 0.028 - Float(s.wbShiftR) * 0.008 - warmTint - kelvinDelta * 0.18)
        return SIMD4<Float>(gainR, gainG, gainB, 1.0)
    }

    static func buildUniforms(
        simulation: FilmSimulation,
        settings s: RecipeSettings,
        bypass: Bool = false,
        splitMode: Bool = false,
        splitPos: Float = 0.5
    ) -> FujiShaderUniforms {
        let (baseSat, baseContrast, warmTint, magTint) = computeFilmSimParameters(simulation)
        let wbGains = computeWbGains(s, warmTint: warmTint, magTint: magTint)

        let sat: Float = simulation.isMonochrome ? 0 : max(0, min(2, baseSat * (1 + Float(s.color) * 0.08)))
        let contrast: Float = max(0.5, min(1.8, baseContrast))

        var drComp: Float
        switch s.dynamicRange {
        case .dr100: drComp = 0.0
        case .auto: drComp = 0.12
        case .dr200: drComp = 0.22
        case .dr400: drComp = 0.36
        }
        let toneFactor: Float
        switch s.dRangePriority {
        case .off:
            toneFactor = 1.0
        case .auto:
            drComp = max(drComp, 0.20)
            toneFactor = 0.75
        case .weak:
            drComp = max(drComp, 0.28)
            toneFactor = 0.55
        case .strong:
            drComp = max(drComp, 0.44)
            toneFactor = 0.35
        }

        let ccLevel: Float = s.colorChromeEffect == .strong ? 0.24 : (s.colorChromeEffect == .weak ? 0.12 : 0.0)
        let ccBlueLevel: Float = s.colorChromeFxBlue == .strong ? 0.28 : (s.colorChromeFxBlue == .weak ? 0.14 : 0.0)

        let baseGrainAmount: Float
        let grainScale: Float
        switch s.grainEffect {
        case .off: baseGrainAmount = 0; grainScale = 900
        case .weakSmall: baseGrainAmount = 0.028; grainScale = 1100
        case .strongSmall: baseGrainAmount = 0.055; grainScale = 1100
        case .weakLarge: baseGrainAmount = 0.035; grainScale = 600
        case .strongLarge: baseGrainAmount = 0.07; grainScale = 600
        }
        let grainAmount = baseGrainAmount * max(0.55, 1.0 - Float(max(0, s.highIsoNR)) * 0.10)

        let monoShift: SIMD2<Float>
        if simulation == .sepia {
            monoShift = SIMD2<Float>(14 * 0.0032, 3 * 0.0032)
        } else if simulation.supportsMonoToning {
            monoShift = SIMD2<Float>(Float(s.monoWC) * 0.0032, Float(s.monoMG) * 0.0032)
        } else {
            monoShift = SIMD2<Float>(0, 0)
        }

        return FujiShaderUniforms(
            bypass: bypass ? 1 : 0,
            splitMode: splitMode ? 1 : 0,
            splitPos: splitPos,
            isMono: simulation.isMonochrome ? 1 : 0,
            saturation: sat,
            contrast: contrast,
            highlight: Float(s.highlight) * toneFactor,
            shadow: Float(s.shadow) * toneFactor,
            clarity: Float(s.clarity),
            sharpness: Float(s.sharpness),
            highIsoNR: Float(s.highIsoNR),
            drCompression: drComp,
            colorChrome: ccLevel,
            colorChromeBlue: ccBlueLevel,
            grainAmount: grainAmount,
            grainScale: grainScale,
            scale: SIMD2<Float>(1, 1),
            monoShift: monoShift,
            wbGain: wbGains,
            monoWeights: computeMonoFilterWeights(simulation)
        )
    }

    @inline(__always)
    static func applyToneChannel(_ c: Float, contrast: Float, hi: Float, sh: Float, clarity: Float, drCompression: Float = 0) -> Float {
        var res = 0.5 + (c - 0.5) * contrast
        let hiMask = min(max((res - 0.45) / 0.55, 0), 1)
        let shMask = min(max((0.55 - res) / 0.55, 0), 1)
        if drCompression > 0.001 {
            res -= drCompression * 0.14 * pow(hiMask, 1.4)
            res += drCompression * 0.04 * shMask
        }
        res += hi * 0.045 * hiMask
        res -= sh * 0.045 * shMask
        let midMask = 1.0 - abs(res - 0.5) * 2.0
        res += (res - 0.5) * clarity * 0.04 * midMask
        return min(max(res, 0), 1)
    }
}

final class PreviewImageLoader {
    static let shared = PreviewImageLoader()
    static let sRGBColorSpace = CGColorSpace(name: CGColorSpace.sRGB) ?? CGColorSpaceCreateDeviceRGB()

    private let rawCache = NSCache<NSString, UIImage>()
    private let thumbCache = NSCache<NSString, UIImage>()
    private let scaledThumbSourceCache = NSCache<NSNumber, UIImage>()
    private let thumbRenderQueue = DispatchQueue(label: "com.graindeck.thumb.render", qos: .userInitiated)
    private lazy var ciContext = CIContext(options: [.workingColorSpace: Self.sRGBColorSpace])

    private init() {
        rawCache.totalCostLimit = 32 * 1024 * 1024
        thumbCache.totalCostLimit = 36 * 1024 * 1024
        scaledThumbSourceCache.countLimit = 24
        scaledThumbSourceCache.totalCostLimit = 12 * 1024 * 1024
        NotificationCenter.default.addObserver(
            forName: UIApplication.didReceiveMemoryWarningNotification,
            object: nil,
            queue: nil
        ) { [weak self] _ in
            self?.clearCache()
        }
    }

    func clearCache() {
        rawCache.removeAllObjects()
        thumbCache.removeAllObjects()
        scaledThumbSourceCache.removeAllObjects()
    }

    func downsampleImage(url: URL, maxDimension: CGFloat) -> UIImage? {
        let sourceOptions = [kCGImageSourceShouldCache: false] as CFDictionary
        guard let source = CGImageSourceCreateWithURL(url as CFURL, sourceOptions) else {
            return nil
        }
        return createThumbnail(from: source, maxDimension: maxDimension)
    }

    func downsampleImage(data: Data, maxDimension: CGFloat) -> UIImage? {
        let sourceOptions = [kCGImageSourceShouldCache: false] as CFDictionary
        guard let source = CGImageSourceCreateWithData(data as CFData, sourceOptions) else {
            return nil
        }
        return createThumbnail(from: source, maxDimension: maxDimension)
    }

    private func createThumbnail(from source: CGImageSource, maxDimension: CGFloat) -> UIImage? {
        let maxPixel = max(16, Int(maxDimension.rounded()))
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceShouldCacheImmediately: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: maxPixel
        ]
        guard let cgImage = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else {
            return nil
        }
        return UIImage(cgImage: cgImage, scale: 1, orientation: .up)
    }

    func loadBundledImage(named filename: String, maxDimension: CGFloat = 1200) -> UIImage {
        let baseName = URL(fileURLWithPath: filename).lastPathComponent
        let cacheKey = "\(baseName)_\(Int(maxDimension))" as NSString
        if let cached = rawCache.object(forKey: cacheKey) {
            return cached
        }

        let nameNoExt = (baseName as NSString).deletingPathExtension
        let ext = (baseName as NSString).pathExtension.isEmpty ? "jpg" : (baseName as NSString).pathExtension

        let url = Bundle.main.url(forResource: nameNoExt, withExtension: ext, subdirectory: "Previews")
            ?? Bundle.main.url(forResource: nameNoExt, withExtension: ext)

        if let url {
            if let scaled = downsampleImage(url: url, maxDimension: maxDimension) {
                let cost = Int(scaled.size.width * scaled.size.height * 4)
                rawCache.setObject(scaled, forKey: cacheKey, cost: cost)
                return scaled
            }
            if let img = UIImage(contentsOfFile: url.path) {
                let scaled = downscale(img, maxDimension: maxDimension)
                let cost = Int(scaled.size.width * scaled.size.height * 4)
                rawCache.setObject(scaled, forKey: cacheKey, cost: cost)
                return scaled
            }
        }

        let fallback = generateFallbackScene(size: CGSize(width: 600, height: 400))
        rawCache.setObject(fallback, forKey: cacheKey)
        return fallback
    }

    func downscale(_ image: UIImage, maxDimension: CGFloat) -> UIImage {
        let pixelW = image.size.width * image.scale
        let pixelH = image.size.height * image.scale
        let maxSide = max(pixelW, pixelH, 1)
        if maxSide <= maxDimension && image.imageOrientation == .up && image.cgImage != nil {
            return image
        }
        let scale = min(1.0, maxDimension / maxSide)
        let targetSize = CGSize(width: max(16, (pixelW * scale).rounded()), height: max(16, (pixelH * scale).rounded()))
        guard let outCg = renderCGImage(image, targetPixelSize: targetSize) else {
            return image
        }
        return UIImage(cgImage: outCg, scale: 1, orientation: .up)
    }

    /// Converts any UIImage (including 1-channel grayscale JPEGs and any EXIF orientation) into a 32-bit sRGB RGBA8 CGImage using pure CoreGraphics (thread-safe).
    func normalizedRGBAImage(_ image: UIImage) -> CGImage? {
        let w = max(16, (image.size.width * image.scale).rounded())
        let h = max(16, (image.size.height * image.scale).rounded())
        return renderCGImage(image, targetPixelSize: CGSize(width: w, height: h)) ?? image.cgImage
    }

    /// Renders any UIImage directly into an sRGB RGBA8 byte buffer for lock-free Metal texture upload (no MTKTextureLoader semaphore).
    func normalizedRGBABuffer(_ image: UIImage) -> (bytes: [UInt8], width: Int, height: Int, bytesPerRow: Int)? {
        let targetW = image.size.width * image.scale
        let targetH = image.size.height * image.scale
        guard targetW.isFinite, targetH.isFinite, targetW > 0, targetH > 0 else { return nil }
        let rawCg: CGImage?
        if let cg = image.cgImage {
            rawCg = cg
        } else if let ci = image.ciImage {
            rawCg = ciContext.createCGImage(ci, from: ci.extent)
        } else {
            rawCg = nil
        }
        guard let cg = rawCg else { return nil }

        let w = min(4096, max(16, Int(targetW.rounded())))
        let h = min(4096, max(16, Int(targetH.rounded())))
        let bytesPerRow = w * 4
        var bytes = [UInt8](repeating: 0, count: h * bytesPerRow)
        let bi = CGImageAlphaInfo.premultipliedLast.rawValue | CGBitmapInfo.byteOrder32Big.rawValue
        guard let ctx = CGContext(
            data: &bytes,
            width: w,
            height: h,
            bitsPerComponent: 8,
            bytesPerRow: bytesPerRow,
            space: Self.sRGBColorSpace,
            bitmapInfo: bi
        ) else {
            return nil
        }
        ctx.interpolationQuality = .high
        let fw = CGFloat(w)
        let fh = CGFloat(h)
        let orientation = image.imageOrientation
        switch orientation {
        case .down, .downMirrored:
            ctx.translateBy(x: fw, y: fh)
            ctx.rotate(by: .pi)
        case .left, .leftMirrored:
            ctx.translateBy(x: fw, y: 0)
            ctx.rotate(by: .pi / 2)
        case .right, .rightMirrored:
            ctx.translateBy(x: 0, y: fh)
            ctx.rotate(by: -.pi / 2)
        case .up, .upMirrored:
            break
        @unknown default:
            break
        }
        switch orientation {
        case .upMirrored, .downMirrored:
            ctx.translateBy(x: fw, y: 0)
            ctx.scaleBy(x: -1, y: 1)
        case .leftMirrored, .rightMirrored:
            ctx.translateBy(x: fh, y: 0)
            ctx.scaleBy(x: -1, y: 1)
        default:
            break
        }
        let drawRect: CGRect
        switch orientation {
        case .left, .leftMirrored, .right, .rightMirrored:
            drawRect = CGRect(x: 0, y: 0, width: fh, height: fw)
        default:
            drawRect = CGRect(x: 0, y: 0, width: fw, height: fh)
        }
        ctx.draw(cg, in: drawRect)
        return (bytes, w, h, bytesPerRow)
    }

    private func renderCGImage(_ image: UIImage, targetPixelSize: CGSize) -> CGImage? {
        guard targetPixelSize.width.isFinite,
              targetPixelSize.height.isFinite,
              targetPixelSize.width > 0,
              targetPixelSize.height > 0 else {
            return nil
        }
        let rawCg: CGImage?
        if let cg = image.cgImage {
            rawCg = cg
        } else if let ci = image.ciImage {
            rawCg = ciContext.createCGImage(ci, from: ci.extent)
        } else {
            rawCg = nil
        }
        guard let cg = rawCg else { return nil }

        let w = min(4096, max(16, Int(targetPixelSize.width.rounded())))
        let h = min(4096, max(16, Int(targetPixelSize.height.rounded())))
        let cs = Self.sRGBColorSpace
        let bi = CGImageAlphaInfo.premultipliedLast.rawValue | CGBitmapInfo.byteOrder32Big.rawValue
        guard let ctx = CGContext(
            data: nil,
            width: w,
            height: h,
            bitsPerComponent: 8,
            bytesPerRow: w * 4,
            space: cs,
            bitmapInfo: bi
        ) else {
            return nil
        }
        ctx.interpolationQuality = .high

        let fw = CGFloat(w)
        let fh = CGFloat(h)
        let orientation = image.imageOrientation

        switch orientation {
        case .down, .downMirrored:
            ctx.translateBy(x: fw, y: fh)
            ctx.rotate(by: .pi)
        case .left, .leftMirrored:
            ctx.translateBy(x: fw, y: 0)
            ctx.rotate(by: .pi / 2)
        case .right, .rightMirrored:
            ctx.translateBy(x: 0, y: fh)
            ctx.rotate(by: -.pi / 2)
        case .up, .upMirrored:
            break
        @unknown default:
            break
        }

        switch orientation {
        case .upMirrored, .downMirrored:
            ctx.translateBy(x: fw, y: 0)
            ctx.scaleBy(x: -1, y: 1)
        case .leftMirrored, .rightMirrored:
            ctx.translateBy(x: fh, y: 0)
            ctx.scaleBy(x: -1, y: 1)
        default:
            break
        }

        let drawRect: CGRect
        switch orientation {
        case .left, .leftMirrored, .right, .rightMirrored:
            drawRect = CGRect(x: 0, y: 0, width: fh, height: fw)
        default:
            drawRect = CGRect(x: 0, y: 0, width: fw, height: fh)
        }
        ctx.draw(cg, in: drawRect)
        return ctx.makeImage()
    }

    private func cachedThumbSource(for source: UIImage) -> UIImage {
        let key = NSNumber(value: ObjectIdentifier(source).hashValue)
        if let cached = scaledThumbSourceCache.object(forKey: key) {
            return cached
        }
        let scaled = downscale(source, maxDimension: 360)
        let cost = Int(scaled.size.width * scaled.size.height * 4)
        scaledThumbSourceCache.setObject(scaled, forKey: key, cost: cost)
        return scaled
    }

    func renderStyledThumbnailAsync(
        source: UIImage?,
        bundledAsset: String?,
        simulation: FilmSimulation,
        settings: RecipeSettings,
        cacheKeyPrefix: String,
        splitBeforeAfter: Bool
    ) async -> UIImage? {
        let key = "gpu_v3:\(cacheKeyPrefix):\(simulation.rawValue):\(settings.hashValue):\(splitBeforeAfter)" as NSString
        if let cached = thumbCache.object(forKey: key) {
            return cached
        }

        let cancellationState = CancellationFlag()
        return await withTaskCancellationHandler {
            await withCheckedContinuation { continuation in
                thumbRenderQueue.async { [weak self] in
                    guard let self, !cancellationState.isCancelled else {
                        continuation.resume(returning: nil)
                        return
                    }
                    let resolvedSource: UIImage
                    if let source {
                        resolvedSource = source
                    } else if let bundledAsset {
                        resolvedSource = self.loadBundledImage(named: bundledAsset, maxDimension: 360)
                    } else {
                        continuation.resume(returning: nil)
                        return
                    }
                    let rendered = self.renderStyledThumbnail(
                        source: resolvedSource,
                        simulation: simulation,
                        settings: settings,
                        cacheKeyPrefix: cacheKeyPrefix,
                        splitBeforeAfter: splitBeforeAfter
                    )
                    continuation.resume(returning: rendered)
                }
            }
        } onCancel: {
            cancellationState.cancel()
        }
    }

    func renderStyledThumbnail(
        source: UIImage,
        simulation: FilmSimulation,
        settings: RecipeSettings,
        cacheKeyPrefix: String,
        splitBeforeAfter: Bool
    ) -> UIImage {
        let key = "gpu_v3:\(cacheKeyPrefix):\(simulation.rawValue):\(settings.hashValue):\(splitBeforeAfter)" as NSString
        if let cached = thumbCache.object(forKey: key) {
            return cached
        }

        let thumbSrc = cachedThumbSource(for: source)
        let uniforms = FujiShaderMath.buildUniforms(
            simulation: simulation,
            settings: settings,
            bypass: false,
            splitMode: splitBeforeAfter,
            splitPos: 0.5
        )
        if let gpuImg = FujiMetalEngine.shared?.renderOffscreen(image: thumbSrc, uniforms: uniforms) {
            let cost = Int(gpuImg.size.width * gpuImg.size.height * 4)
            thumbCache.setObject(gpuImg, forKey: key, cost: cost)
            return gpuImg
        }

        guard let cg = thumbSrc.cgImage else { return thumbSrc }
        let w = cg.width
        let h = cg.height
        let bytesPerRow = w * 4
        var pixels = [UInt8](repeating: 0, count: h * bytesPerRow)

        let colorSpace = Self.sRGBColorSpace
        let bitmapInfo = CGImageAlphaInfo.premultipliedLast.rawValue | CGBitmapInfo.byteOrder32Big.rawValue
        guard let ctx = CGContext(
            data: &pixels,
            width: w,
            height: h,
            bitsPerComponent: 8,
            bytesPerRow: bytesPerRow,
            space: colorSpace,
            bitmapInfo: bitmapInfo
        ) else {
            return thumbSrc
        }
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))

        let u = uniforms
        let isMono = u.isMono == 1
        let midX = w / 2

        for y in 0..<h {
            let startX = splitBeforeAfter ? midX : 0
            for x in startX..<w {
                let idx = (y * w + x) * 4
                var r = Float(pixels[idx]) / 255.0 * u.wbGain.x
                var g = Float(pixels[idx + 1]) / 255.0 * u.wbGain.y
                var b = Float(pixels[idx + 2]) / 255.0 * u.wbGain.z

                if isMono {
                    let mRaw = min(max(u.monoWeights.x * r + u.monoWeights.y * g + u.monoWeights.z * b, 0), 1)
                    let mTone = FujiShaderMath.applyToneChannel(mRaw, contrast: u.contrast, hi: u.highlight, sh: u.shadow, clarity: u.clarity, drCompression: u.drCompression)
                    let toneWeight = min(max(sin(mTone * .pi) * 1.15, 0), 1)
                    r = min(max(mTone + (u.monoShift.x + u.monoShift.y * 0.6) * toneWeight, 0), 1)
                    g = min(max(mTone - u.monoShift.y * toneWeight, 0), 1)
                    b = min(max(mTone + (-u.monoShift.x + u.monoShift.y * 0.6) * toneWeight, 0), 1)
                } else {
                    let luma = 0.2126 * r + 0.7152 * g + 0.0722 * b
                    let cr = r - luma
                    let cgVal = g - luma
                    let cb = b - luma
                    r = luma + cr * u.saturation
                    g = luma + cgVal * u.saturation
                    b = luma + cb * u.saturation

                    if u.colorChrome > 0 {
                        let satMeasure = sqrt(cr * cr + cgVal * cgVal + cb * cb)
                        let ccFactor = 1.0 - u.colorChrome * satMeasure * 0.45
                        r *= ccFactor; g *= ccFactor; b *= ccFactor
                    }
                    if u.colorChromeBlue > 0 {
                        let blueDom = min(max(b - max(r, g), 0), 1)
                        let bf = 1.0 - u.colorChromeBlue * blueDom * 0.55
                        r *= bf; g *= bf; b *= bf
                    }

                    r = FujiShaderMath.applyToneChannel(r, contrast: u.contrast, hi: u.highlight, sh: u.shadow, clarity: u.clarity, drCompression: u.drCompression)
                    g = FujiShaderMath.applyToneChannel(g, contrast: u.contrast, hi: u.highlight, sh: u.shadow, clarity: u.clarity, drCompression: u.drCompression)
                    b = FujiShaderMath.applyToneChannel(b, contrast: u.contrast, hi: u.highlight, sh: u.shadow, clarity: u.clarity, drCompression: u.drCompression)
                }

                pixels[idx] = UInt8(min(max(Int(r * 255.0 + 0.5), 0), 255))
                pixels[idx + 1] = UInt8(min(max(Int(g * 255.0 + 0.5), 0), 255))
                pixels[idx + 2] = UInt8(min(max(Int(b * 255.0 + 0.5), 0), 255))
            }
        }

        guard let outCg = ctx.makeImage() else { return thumbSrc }
        let result = UIImage(cgImage: outCg)
        thumbCache.setObject(result, forKey: key, cost: h * bytesPerRow)
        return result
    }

    private func generateFallbackScene(size: CGSize) -> UIImage {
        let format = UIGraphicsImageRendererFormat.default()
        format.scale = 1
        return UIGraphicsImageRenderer(size: size, format: format).image { ctx in
            let colors = [UIColor(red: 0.16, green: 0.28, blue: 0.44, alpha: 1).cgColor,
                          UIColor(red: 0.85, green: 0.58, blue: 0.38, alpha: 1).cgColor,
                          UIColor(red: 0.18, green: 0.20, blue: 0.22, alpha: 1).cgColor] as CFArray
            if let grad = CGGradient(colorsSpace: CGColorSpaceCreateDeviceRGB(), colors: colors, locations: [0, 0.55, 1]) {
                ctx.cgContext.drawLinearGradient(grad, start: .zero, end: CGPoint(x: 0, y: size.height), options: [])
            }
        }
    }
}

private final class CancellationFlag: @unchecked Sendable {
    private let lock = NSLock()
    private var cancelled = false

    var isCancelled: Bool {
        lock.lock()
        defer { lock.unlock() }
        return cancelled
    }

    func cancel() {
        lock.lock()
        cancelled = true
        lock.unlock()
    }
}
