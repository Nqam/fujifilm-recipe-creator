import MetalKit
import PhotosUI
import SwiftUI
import UIKit

final class FujiMetalEngine {
    static let shared = FujiMetalEngine()

    let device: MTLDevice
    let commandQueue: MTLCommandQueue
    let offscreenCommandQueue: MTLCommandQueue
    let viewPipelineState: MTLRenderPipelineState
    let offscreenPipelineState: MTLRenderPipelineState
    let vertexBuffer: MTLBuffer
    let samplerState: MTLSamplerState
    private let renderLock = NSLock()
    private let textureLock = NSLock()
    private let textureCache = NSCache<NSNumber, MTLTexture>()

    private init?() {
        guard let device = MTLCreateSystemDefaultDevice(),
              let commandQueue = device.makeCommandQueue(),
              let offscreenCommandQueue = device.makeCommandQueue(),
              let library = (try? device.makeLibrary(source: Self.metalSource, options: nil)) ?? device.makeDefaultLibrary(),
              let vFunc = library.makeFunction(name: "fujiVertex"),
              let fFunc = library.makeFunction(name: "fujiFragment") else {
            return nil
        }

        let vDesc = MTLVertexDescriptor()
        vDesc.attributes[0].format = .float2
        vDesc.attributes[0].offset = 0
        vDesc.attributes[0].bufferIndex = 0
        vDesc.attributes[1].format = .float2
        vDesc.attributes[1].offset = MemoryLayout<Float>.size * 2
        vDesc.attributes[1].bufferIndex = 0
        vDesc.layouts[0].stride = MemoryLayout<Float>.size * 4

        let viewDesc = MTLRenderPipelineDescriptor()
        viewDesc.vertexFunction = vFunc
        viewDesc.fragmentFunction = fFunc
        viewDesc.vertexDescriptor = vDesc
        viewDesc.colorAttachments[0].pixelFormat = .bgra8Unorm

        let offDesc = MTLRenderPipelineDescriptor()
        offDesc.vertexFunction = vFunc
        offDesc.fragmentFunction = fFunc
        offDesc.vertexDescriptor = vDesc
        offDesc.colorAttachments[0].pixelFormat = .rgba8Unorm

        guard let viewPSO = try? device.makeRenderPipelineState(descriptor: viewDesc),
              let offPSO = try? device.makeRenderPipelineState(descriptor: offDesc) else {
            return nil
        }

        let quad: [Float] = [
            -1, -1, 0, 1,
             1, -1, 1, 1,
            -1,  1, 0, 0,
             1,  1, 1, 0,
        ]
        guard let vb = device.makeBuffer(bytes: quad, length: quad.count * MemoryLayout<Float>.size, options: .storageModeShared) else {
            return nil
        }

        let sDesc = MTLSamplerDescriptor()
        sDesc.minFilter = .linear
        sDesc.magFilter = .linear
        sDesc.sAddressMode = .clampToEdge
        sDesc.tAddressMode = .clampToEdge
        guard let sampler = device.makeSamplerState(descriptor: sDesc) else {
            return nil
        }

        self.device = device
        self.commandQueue = commandQueue
        self.offscreenCommandQueue = offscreenCommandQueue
        self.viewPipelineState = viewPSO
        self.offscreenPipelineState = offPSO
        self.vertexBuffer = vb
        self.samplerState = sampler
        self.textureCache.countLimit = 24
        self.textureCache.totalCostLimit = 48 * 1024 * 1024
        NotificationCenter.default.addObserver(
            forName: UIApplication.didReceiveMemoryWarningNotification,
            object: nil,
            queue: nil
        ) { [weak self] _ in
            self?.clearTextureCache()
        }
    }

    func clearTextureCache() {
        textureCache.removeAllObjects()
    }

    func cachedTexture(for image: UIImage) -> (texture: MTLTexture, width: Int, height: Int)? {
        let key = NSNumber(value: ObjectIdentifier(image).hashValue)
        textureLock.lock()
        if let existing = textureCache.object(forKey: key) {
            textureLock.unlock()
            return (existing, existing.width, existing.height)
        }
        textureLock.unlock()

        guard let rgba = PreviewImageLoader.shared.normalizedRGBABuffer(image) else {
            return nil
        }

        textureLock.lock()
        defer { textureLock.unlock() }
        if let existing = textureCache.object(forKey: key) {
            return (existing, existing.width, existing.height)
        }
        let desc = MTLTextureDescriptor.texture2DDescriptor(
            pixelFormat: .rgba8Unorm,
            width: rgba.width,
            height: rgba.height,
            mipmapped: false
        )
        desc.usage = [.shaderRead]
        desc.storageMode = .shared
        guard let tex = device.makeTexture(descriptor: desc) else {
            return nil
        }
        rgba.bytes.withUnsafeBytes { ptr in
            if let base = ptr.baseAddress {
                tex.replace(
                    region: MTLRegionMake2D(0, 0, rgba.width, rgba.height),
                    mipmapLevel: 0,
                    withBytes: base,
                    bytesPerRow: rgba.bytesPerRow
                )
            }
        }
        let cost = rgba.bytes.count
        textureCache.setObject(tex, forKey: key, cost: cost)
        return (tex, rgba.width, rgba.height)
    }

    func renderOffscreen(image: UIImage, uniforms: FujiShaderUniforms) -> UIImage? {
        guard let cached = cachedTexture(for: image) else { return nil }
        let inTex = cached.texture
        let w = cached.width
        let h = cached.height
        guard w > 0, h > 0, w <= 4096, h <= 4096 else { return nil }

        renderLock.lock()
        defer { renderLock.unlock() }

        let outDesc = MTLTextureDescriptor.texture2DDescriptor(
            pixelFormat: .rgba8Unorm,
            width: w,
            height: h,
            mipmapped: false
        )
        outDesc.usage = [.renderTarget, .shaderRead]
        outDesc.storageMode = .shared
        guard let outTex = device.makeTexture(descriptor: outDesc),
              let commandBuffer = offscreenCommandQueue.makeCommandBuffer() else {
            return nil
        }

        let rpd = MTLRenderPassDescriptor()
        rpd.colorAttachments[0].texture = outTex
        rpd.colorAttachments[0].loadAction = .clear
        rpd.colorAttachments[0].storeAction = .store
        rpd.colorAttachments[0].clearColor = MTLClearColor(red: 0, green: 0, blue: 0, alpha: 1)

        guard let encoder = commandBuffer.makeRenderCommandEncoder(descriptor: rpd) else {
            return nil
        }

        var drawUniforms = uniforms
        drawUniforms.scale = SIMD2<Float>(1, 1)

        encoder.setRenderPipelineState(offscreenPipelineState)
        encoder.setVertexBuffer(vertexBuffer, offset: 0, index: 0)
        encoder.setVertexBytes(&drawUniforms, length: MemoryLayout<FujiShaderUniforms>.stride, index: 1)
        encoder.setFragmentTexture(inTex, index: 0)
        encoder.setFragmentSamplerState(samplerState, index: 0)
        encoder.setFragmentBytes(&drawUniforms, length: MemoryLayout<FujiShaderUniforms>.stride, index: 0)
        encoder.drawPrimitives(type: .triangleStrip, vertexStart: 0, vertexCount: 4)
        encoder.endEncoding()

        commandBuffer.commit()
        commandBuffer.waitUntilCompleted()
        guard commandBuffer.status != .error else {
            return nil
        }

        let bytesPerRow = w * 4
        var rawBytes = [UInt8](repeating: 0, count: h * bytesPerRow)
        outTex.getBytes(
            &rawBytes,
            bytesPerRow: bytesPerRow,
            from: MTLRegionMake2D(0, 0, w, h),
            mipmapLevel: 0
        )

        let data = Data(rawBytes)
        guard let provider = CGDataProvider(data: data as CFData),
              let outCg = CGImage(
                width: w,
                height: h,
                bitsPerComponent: 8,
                bitsPerPixel: 32,
                bytesPerRow: bytesPerRow,
                space: PreviewImageLoader.sRGBColorSpace,
                bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedLast.rawValue | CGBitmapInfo.byteOrder32Big.rawValue),
                provider: provider,
                decode: nil,
                shouldInterpolate: true,
                intent: .defaultIntent
              ) else {
            return nil
        }
        return UIImage(cgImage: outCg)
    }

    static let metalSource = """
    #include <metal_stdlib>
    using namespace metal;

    struct VertexIn {
        float2 position [[attribute(0)]];
        float2 texCoord [[attribute(1)]];
    };

    struct VertexOut {
        float4 position [[position]];
        float2 texCoord;
    };

    struct FujiUniforms {
        int bypass;
        int splitMode;
        float splitPos;
        int isMono;
        float saturation;
        float contrast;
        float highlight;
        float shadow;
        float clarity;
        float sharpness;
        float highIsoNR;
        float drCompression;
        float colorChrome;
        float colorChromeBlue;
        float grainAmount;
        float grainScale;
        float2 scale;
        float2 monoShift;
        float4 wbGain;
        float4 monoWeights;
    };

    vertex VertexOut fujiVertex(VertexIn in [[stage_in]], constant FujiUniforms &u [[buffer(1)]]) {
        VertexOut out;
        out.position = float4(in.position * u.scale, 0.0, 1.0);
        out.texCoord = in.texCoord;
        return out;
    }

    static float rand2D(float2 co) {
        return fract(sin(dot(co, float2(12.9898, 78.233))) * 43758.5453);
    }

    static float3 applyToneCurve(float3 c, float contrast, float hi, float sh, float clarity, float drCompression) {
        float3 res = float3(0.5) + (c - float3(0.5)) * contrast;
        float3 hiMask = clamp((res - 0.45) / 0.55, 0.0, 1.0);
        float3 shMask = clamp((0.55 - res) / 0.55, 0.0, 1.0);
        if (drCompression > 0.001) {
            res -= drCompression * 0.14 * pow(hiMask, float3(1.4));
            res += drCompression * 0.04 * shMask;
        }
        res += hi * 0.045 * hiMask;
        res -= sh * 0.045 * shMask;
        float3 midMask = 1.0 - abs(res - 0.5) * 2.0;
        res += (res - 0.5) * clarity * 0.04 * midMask;
        return clamp(res, 0.0, 1.0);
    }

    fragment float4 fujiFragment(
        VertexOut in [[stage_in]],
        texture2d<float> tex [[texture(0)]],
        sampler samp [[sampler(0)]],
        constant FujiUniforms &u [[buffer(0)]]
    ) {
        float4 src = tex.sample(samp, in.texCoord);
        if (u.bypass == 1 || (u.splitMode == 1 && in.texCoord.x < u.splitPos)) {
            return src;
        }

        float3 baseRgb = src.rgb;
        if (abs(u.sharpness) > 0.01 || abs(u.highIsoNR) > 0.01) {
            float2 texel = 1.0 / float2(max(tex.get_width(), 1u), max(tex.get_height(), 1u));
            float3 n1 = tex.sample(samp, in.texCoord + float2(texel.x, 0.0)).rgb;
            float3 n2 = tex.sample(samp, in.texCoord - float2(texel.x, 0.0)).rgb;
            float3 n3 = tex.sample(samp, in.texCoord + float2(0.0, texel.y)).rgb;
            float3 n4 = tex.sample(samp, in.texCoord - float2(0.0, texel.y)).rgb;
            float3 avg = (n1 + n2 + n3 + n4) * 0.25;
            float3 detail = baseRgb - avg;
            if (u.highIsoNR > 0.0) {
                baseRgb = mix(baseRgb, avg, clamp(u.highIsoNR * 0.14, 0.0, 0.55));
            } else if (u.highIsoNR < 0.0) {
                baseRgb += detail * (-u.highIsoNR * 0.06);
            }
            baseRgb += detail * (u.sharpness * 0.18);
            baseRgb = clamp(baseRgb, 0.0, 1.0);
        }

        float3 col = baseRgb * u.wbGain.xyz;

        if (u.isMono == 1) {
            float m = clamp(dot(col, u.monoWeights.xyz), 0.0, 1.0);
            float3 mono = applyToneCurve(float3(m), u.contrast, u.highlight, u.shadow, u.clarity, u.drCompression);
            float toneWeight = clamp(sin(mono.r * 3.14159) * 1.15, 0.0, 1.0);
            col = float3(
                mono.r + (u.monoShift.x + u.monoShift.y * 0.6) * toneWeight,
                mono.g - u.monoShift.y * toneWeight,
                mono.b + (-u.monoShift.x + u.monoShift.y * 0.6) * toneWeight
            );
        } else {
            float luma = dot(col, float3(0.2126, 0.7152, 0.0722));
            float3 chroma = col - float3(luma);
            col = float3(luma) + chroma * u.saturation;

            float satMeasure = length(chroma);
            col *= (1.0 - u.colorChrome * satMeasure * 0.45);

            float blueDominance = clamp(col.b - max(col.r, col.g), 0.0, 1.0);
            col *= (1.0 - u.colorChromeBlue * blueDominance * 0.55);

            col = applyToneCurve(col, u.contrast, u.highlight, u.shadow, u.clarity, u.drCompression);
        }

        if (u.grainAmount > 0.001) {
            float n = rand2D(floor(in.texCoord * u.grainScale)) - 0.5;
            col += float3(n * u.grainAmount);
        }

        return float4(clamp(col, 0.0, 1.0), 1.0);
    }
    """
}

struct FujiMetalPreviewView: UIViewRepresentable {
    let image: UIImage
    let simulation: FilmSimulation
    let settings: RecipeSettings
    var bypass: Bool = false
    var splitMode: Bool = false
    var splitPos: Float = 0.5
    var cropToFill: Bool = true

    func makeCoordinator() -> Coordinator {
        Coordinator()
    }

    func makeUIView(context: Context) -> UIView {
        guard let engine = FujiMetalEngine.shared else {
            let iv = UIImageView(image: image)
            iv.contentMode = cropToFill ? .scaleAspectFill : .scaleAspectFit
            iv.clipsToBounds = true
            return iv
        }

        let mtkView = MTKView(frame: .zero, device: engine.device)
        mtkView.isPaused = true
        mtkView.enableSetNeedsDisplay = true
        mtkView.framebufferOnly = true
        mtkView.clearColor = MTLClearColor(red: 0.04, green: 0.04, blue: 0.05, alpha: 1.0)
        mtkView.colorPixelFormat = .bgra8Unorm
        (mtkView.layer as? CAMetalLayer)?.colorspace = PreviewImageLoader.sRGBColorSpace
        (mtkView.layer as? CAMetalLayer)?.presentsWithTransaction = false
        context.coordinator.setup(engine: engine, view: mtkView)
        updateCoordinator(context.coordinator, mtkView: mtkView)
        mtkView.setNeedsDisplay()
        return mtkView
    }

    func updateUIView(_ uiView: UIView, context: Context) {
        if let mtkView = uiView as? MTKView {
            updateCoordinator(context.coordinator, mtkView: mtkView)
            mtkView.setNeedsDisplay()
        } else if let iv = uiView as? UIImageView {
            iv.image = bypass
                ? image
                : PreviewImageLoader.shared.renderStyledThumbnail(
                    source: image,
                    simulation: simulation,
                    settings: settings,
                    cacheKeyPrefix: "fallback_\(image.hash)",
                    splitBeforeAfter: splitMode
                )
        }
    }

    private func updateCoordinator(_ coord: Coordinator, mtkView: MTKView) {
        coord.update(
            image: image,
            uniforms: FujiShaderMath.buildUniforms(
                simulation: simulation,
                settings: settings,
                bypass: bypass,
                splitMode: splitMode,
                splitPos: splitPos
            ),
            cropToFill: cropToFill
        )
    }

    final class Coordinator: NSObject, MTKViewDelegate {
        private var engine: FujiMetalEngine?
        private var currentTexture: MTLTexture?
        private var currentImageId: ObjectIdentifier?
        private var textureWidth: CGFloat = 1
        private var textureHeight: CGFloat = 1
        private var uniforms = FujiShaderUniforms()
        private var cropToFill = false

        func setup(engine: FujiMetalEngine, view: MTKView) {
            self.engine = engine
            view.delegate = self
        }

        func update(image: UIImage, uniforms: FujiShaderUniforms, cropToFill: Bool) {
            self.uniforms = uniforms
            self.cropToFill = cropToFill

            let imgId = ObjectIdentifier(image)
            if currentImageId != imgId || currentTexture == nil {
                currentImageId = imgId
                if let engine, let cached = engine.cachedTexture(for: image) {
                    currentTexture = cached.texture
                    textureWidth = CGFloat(cached.width)
                    textureHeight = CGFloat(cached.height)
                }
            }
        }

        func mtkView(_ view: MTKView, drawableSizeWillChange size: CGSize) {
            view.setNeedsDisplay()
        }

        func draw(in view: MTKView) {
            guard let engine,
                  let drawable = view.currentDrawable,
                  let rpd = view.currentRenderPassDescriptor,
                  let commandBuffer = engine.commandQueue.makeCommandBuffer(),
                  let encoder = commandBuffer.makeRenderCommandEncoder(descriptor: rpd),
                  let texture = currentTexture else {
                return
            }

            let vw = max(view.drawableSize.width, 1)
            let vh = max(view.drawableSize.height, 1)
            let viewAspect = Float(vw / vh)
            let texAspect = Float(textureWidth / max(textureHeight, 1))
            var sx: Float = 1
            var sy: Float = 1
            if cropToFill {
                if texAspect > viewAspect { sx = texAspect / viewAspect } else { sy = viewAspect / texAspect }
            } else {
                if texAspect > viewAspect { sy = viewAspect / texAspect } else { sx = texAspect / viewAspect }
            }
            var drawUniforms = uniforms
            drawUniforms.scale = SIMD2<Float>(sx, sy)

            encoder.setRenderPipelineState(engine.viewPipelineState)
            encoder.setVertexBuffer(engine.vertexBuffer, offset: 0, index: 0)
            encoder.setVertexBytes(&drawUniforms, length: MemoryLayout<FujiShaderUniforms>.stride, index: 1)
            encoder.setFragmentTexture(texture, index: 0)
            encoder.setFragmentSamplerState(engine.samplerState, index: 0)
            encoder.setFragmentBytes(&drawUniforms, length: MemoryLayout<FujiShaderUniforms>.stride, index: 0)
            encoder.drawPrimitives(type: .triangleStrip, vertexStart: 0, vertexCount: 4)
            encoder.endEncoding()

            commandBuffer.present(drawable)
            commandBuffer.commit()
        }
    }
}

struct InteractiveRecipePreviewPanel: View {
    @Binding var simulation: FilmSimulation
    @Binding var settings: RecipeSettings
    let defaultPreviewAsset: String
    let lang: AppLanguage
    @Binding var customPhoto: UIImage?
    var allRecipesForCompare: [FilmRecipe] = []
    var maxPreviewHeight: CGFloat? = nil
    var initialSplitMode: Bool = false
    var onBeforeEdit: () -> Void = {}

    @Environment(\.colorScheme) private var colorScheme

    @State private var selectedScene: RecipeCategory? = nil
    @State private var currentPage: Int = 0
    @State private var useCustomPhoto = false
    @State private var splitMode = false
    @State private var splitPos: Float = 0.5
    @State private var bypass = false
    @State private var showFullscreen = false
    @State private var compareRecipe: FilmRecipe?
    @State private var showComparePicker = false
    @State private var pickerItem: PhotosPickerItem?
    @State private var isLoadingPhoto = false
    @State private var photoLoadError: String?

    init(
        simulation: Binding<FilmSimulation>,
        settings: Binding<RecipeSettings>,
        defaultPreviewAsset: String,
        lang: AppLanguage,
        customPhoto: Binding<UIImage?>,
        allRecipesForCompare: [FilmRecipe] = [],
        maxPreviewHeight: CGFloat? = nil,
        initialSplitMode: Bool = false,
        onBeforeEdit: @escaping () -> Void = {}
    ) {
        self._simulation = simulation
        self._settings = settings
        self.defaultPreviewAsset = defaultPreviewAsset
        self.lang = lang
        self._customPhoto = customPhoto
        self.allRecipesForCompare = allRecipesForCompare
        self.maxPreviewHeight = maxPreviewHeight
        self.initialSplitMode = initialSplitMode
        self.onBeforeEdit = onBeforeEdit
        self._useCustomPhoto = State(initialValue: customPhoto.wrappedValue != nil)
        self._splitMode = State(initialValue: initialSplitMode)
    }

    private var sceneAssets: [String] {
        if let selectedScene {
            return selectedScene.galleryFiles
        }
        var mixed: [String] = []
        if !defaultPreviewAsset.isEmpty {
            mixed.append(defaultPreviewAsset)
        }
        for cat in RecipeCategory.allCases {
            if let first = cat.galleryFiles.first, !mixed.contains(first) {
                mixed.append(first)
            }
        }
        return mixed.isEmpty ? ["universal-01.jpg"] : mixed
    }

    private var activeAssetName: String {
        let list = sceneAssets
        return list[min(max(currentPage, 0), max(list.count - 1, 0))]
    }

    private var activeImage: UIImage {
        if useCustomPhoto, let customPhoto {
            return customPhoto
        }
        return PreviewImageLoader.shared.loadBundledImage(named: activeAssetName, maxDimension: 1200)
    }

    private var activeImageAspect: CGFloat {
        max(activeImage.size.width, 1) / max(activeImage.size.height, 1)
    }

    private var isVerticalCustomPhoto: Bool {
        useCustomPhoto && customPhoto != nil && activeImageAspect < 0.95
    }

    var body: some View {
        VStack(spacing: 8) {
            ZStack {
                if let compareRecipe {
                    HStack(spacing: 4) {
                        compareHalfPreview(
                            label: "\(L10n.tr("Текущий", "Current", lang: lang)) · \(simulation.shortName)",
                            sim: simulation,
                            set: settings,
                            isBypassed: bypass,
                            showClose: false
                        )
                        compareHalfPreview(
                            label: "\(compareRecipe.name) · \(compareRecipe.simulation.shortName)",
                            sim: compareRecipe.simulation,
                            set: compareRecipe.settings,
                            isBypassed: false,
                            showClose: true
                        )
                    }
                } else if !useCustomPhoto && !splitMode {
                    TabView(selection: $currentPage) {
                        ForEach(Array(sceneAssets.enumerated()), id: \.offset) { idx, asset in
                            Group {
                                if abs(idx - currentPage) <= 1 {
                                    FujiMetalPreviewView(
                                        image: PreviewImageLoader.shared.loadBundledImage(named: asset, maxDimension: 1200),
                                        simulation: simulation,
                                        settings: settings,
                                        bypass: bypass,
                                        splitMode: false,
                                        splitPos: splitPos,
                                        cropToFill: false
                                    )
                                } else {
                                    Color.black
                                }
                            }
                            .tag(idx)
                        }
                    }
                    .tabViewStyle(.page(indexDisplayMode: .never))
                } else {
                    previewCanvas(cropToFill: false)
                }
            }
            .frame(maxWidth: .infinity)
            .frame(
                height: maxPreviewHeight ?? (compareRecipe != nil
                    ? (isVerticalCustomPhoto ? 280 : 225)
                    : (isVerticalCustomPhoto ? 320 : 240))
            )
            .background(Color.black)
            .clipShape(RoundedRectangle(cornerRadius: 12))
            .overlay(alignment: .topLeading) {
                if compareRecipe == nil {
                    Text(simulation.shortName)
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(Color.black.opacity(0.62))
                        .clipShape(Capsule())
                        .padding(8)
                }
            }
            .overlay(alignment: .topTrailing) {
                if compareRecipe == nil {
                    HStack(spacing: 8) {
                        Button {
                            bypass.toggle()
                        } label: {
                            Text(bypass ? L10n.tr("Оригинал", "Original", lang: lang) : L10n.tr("Симуляция", "Recipe", lang: lang))
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(.white)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 8)
                                .background(.ultraThinMaterial)
                                .clipShape(Capsule())
                                .overlay(
                                    Capsule()
                                        .stroke(Color.white.opacity(0.18), lineWidth: 1)
                                )
                                .contentShape(Capsule())
                        }
                        .buttonStyle(.plain)

                        Button {
                            showFullscreen = true
                        } label: {
                            Image(systemName: "arrow.up.left.and.arrow.down.right")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(.white)
                                .frame(width: 34, height: 34)
                                .background(.ultraThinMaterial)
                                .clipShape(Circle())
                                .overlay(
                                    Circle()
                                        .stroke(Color.white.opacity(0.18), lineWidth: 1)
                                )
                                .contentShape(Circle())
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(8)
                    .zIndex(10)
                }
            }
            .overlay(alignment: .bottomTrailing) {
                if compareRecipe == nil && !useCustomPhoto && sceneAssets.count > 1 {
                    Label("\(currentPage + 1)/\(sceneAssets.count)", systemImage: "photo.on.rectangle.angled")
                        .font(.caption2.monospacedDigit().weight(.semibold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(Color.black.opacity(0.62))
                        .clipShape(Capsule())
                        .padding(8)
                }
            }
            .overlay(alignment: .bottom) {
                if compareRecipe == nil && !useCustomPhoto && !splitMode && sceneAssets.count > 1 {
                    HStack(spacing: 5) {
                        ForEach(0..<sceneAssets.count, id: \.self) { idx in
                            Circle()
                                .fill(currentPage == idx ? GrainDeckColors.accent(colorScheme) : Color.white.opacity(0.55))
                                .frame(width: currentPage == idx ? 7 : 5, height: currentPage == idx ? 7 : 5)
                        }
                    }
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(Color.black.opacity(0.35))
                    .clipShape(Capsule())
                    .padding(.bottom, 6)
                }
            }

            // Controls + Scene Strip
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 6) {
                    Button {
                        splitMode.toggle()
                    } label: {
                        Label(
                            L10n.tr("До / После", "Before / After", lang: lang),
                            systemImage: "square.split.2x1"
                        )
                        .font(.caption2.weight(.semibold))
                    }
                    .buttonStyle(.bordered)
                    .tint(splitMode ? .accentColor : .secondary)

                    PhotosPicker(selection: $pickerItem, matching: .images) {
                        HStack(spacing: 4) {
                            if isLoadingPhoto {
                                ProgressView()
                                    .controlSize(.mini)
                            } else {
                                Image(systemName: "photo.badge.plus")
                            }
                            Text(customPhoto == nil
                                 ? L10n.tr("Своё фото", "Your Photo", lang: lang)
                                 : L10n.tr("Заменить", "Change", lang: lang))
                        }
                        .font(.caption2.weight(.semibold))
                    }
                    .buttonStyle(.bordered)
                    .tint(.secondary)

                    if customPhoto != nil {
                        Button {
                            useCustomPhoto.toggle()
                        } label: {
                            Text(useCustomPhoto ? L10n.tr("Моё ✓", "Custom ✓", lang: lang) : L10n.tr("Моё", "Custom", lang: lang))
                                .font(.caption2.weight(.semibold))
                        }
                        .buttonStyle(.bordered)
                        .tint(useCustomPhoto ? .accentColor : .secondary)
                    }

                    if !allRecipesForCompare.isEmpty {
                        Button {
                            if compareRecipe != nil {
                                compareRecipe = nil
                            } else {
                                showComparePicker = true
                            }
                        } label: {
                            Label(
                                compareRecipe == nil
                                    ? L10n.tr("Сравнить", "Compare", lang: lang)
                                    : L10n.tr("Скрыть", "Hide", lang: lang),
                                systemImage: "rectangle.split.2x1"
                            )
                            .font(.caption2.weight(.semibold))
                        }
                        .buttonStyle(.bordered)
                        .tint(compareRecipe != nil ? .accentColor : .secondary)
                    }
                }
            }

            VStack(alignment: .leading, spacing: 4) {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        let isAutoSelected = !useCustomPhoto && selectedScene == nil
                        FilterChipButton(
                            title: isAutoSelected
                                ? "\(L10n.tr("Авто", "Auto", lang: lang)) · \(currentPage + 1)/\(max(sceneAssets.count, 1)) ↻"
                                : L10n.tr("Авто", "Auto", lang: lang),
                            selected: isAutoSelected
                        ) {
                            useCustomPhoto = false
                            if selectedScene == nil {
                                currentPage = (currentPage + 1) % max(sceneAssets.count, 1)
                            } else {
                                selectedScene = nil
                                currentPage = 0
                            }
                        }
                        ForEach(RecipeCategory.allCases) { cat in
                            let isCatSelected = !useCustomPhoto && selectedScene == cat
                            let count = max(cat.galleryFiles.count, 1)
                            FilterChipButton(
                                title: isCatSelected
                                    ? "\(cat.title(lang: lang)) · \(currentPage + 1)/\(count) ↻"
                                    : cat.title(lang: lang),
                                selected: isCatSelected
                            ) {
                                useCustomPhoto = false
                                if selectedScene == cat {
                                    currentPage = (currentPage + 1) % count
                                } else {
                                    selectedScene = cat
                                    currentPage = 0
                                }
                            }
                        }
                    }
                }
                if !useCustomPhoto {
                    Text(L10n.tr("Нажмите на категорию ещё раз или свайпните превью для смены фото", "Tap a category again or swipe preview to cycle photos", lang: lang))
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                        .padding(.horizontal, 2)
                }
            }
        }
        .onChange(of: defaultPreviewAsset) { _ in
            if selectedScene == nil && !useCustomPhoto {
                currentPage = 0
            }
        }
        .onChange(of: pickerItem) { newItem in
            guard let newItem else { return }
            pickerItem = nil
            isLoadingPhoto = true
            Task {
                guard let data = try? await newItem.loadTransferable(type: Data.self) else {
                    await MainActor.run {
                        isLoadingPhoto = false
                        photoLoadError = L10n.tr(
                            "Не удалось загрузить выбранное фото. Попробуйте другое изображение.",
                            "Could not load the selected photo. Please try another image.",
                            lang: lang
                        )
                    }
                    return
                }
                let scaled: UIImage? = await withCheckedContinuation { continuation in
                    DispatchQueue.global(qos: .userInitiated).async {
                        let img = PreviewImageLoader.shared.downsampleImage(data: data, maxDimension: 1200)
                            ?? UIImage(data: data).map { PreviewImageLoader.shared.downscale($0, maxDimension: 1200) }
                        continuation.resume(returning: img)
                    }
                }
                await MainActor.run {
                    isLoadingPhoto = false
                    if let scaled {
                        customPhoto = scaled
                        useCustomPhoto = true
                    } else {
                        photoLoadError = L10n.tr(
                            "Не удалось декодировать изображение. Выберите файл JPEG, PNG или HEIC.",
                            "Could not decode image. Please select a JPEG, PNG, or HEIC file.",
                            lang: lang
                        )
                    }
                }
            }
        }
        .alert(
            L10n.tr("Ошибка загрузки фото", "Photo Load Error", lang: lang),
            isPresented: Binding(
                get: { photoLoadError != nil },
                set: { if !$0 { photoLoadError = nil } }
            )
        ) {
            Button("OK", role: .cancel) { photoLoadError = nil }
        } message: {
            Text(photoLoadError ?? "")
        }
        .sheet(isPresented: $showComparePicker) {
            SearchableRecipePickerSheet(
                title: L10n.tr("Сравнить с рецептом", "Compare With Recipe", lang: lang),
                recipes: allRecipesForCompare,
                lang: lang,
                onSelect: { rec in
                    compareRecipe = rec
                    showComparePicker = false
                },
                onCancel: { showComparePicker = false }
            )
        }
        .fullScreenCover(isPresented: $showFullscreen) {
            FullscreenPreviewSheet(
                image: activeImage,
                simulation: $simulation,
                settings: $settings,
                lang: lang,
                splitMode: $splitMode,
                splitPos: $splitPos,
                bypass: $bypass,
                onBeforeEdit: onBeforeEdit
            )
        }
    }

    @ViewBuilder
    private func previewCanvas(cropToFill: Bool) -> some View {
        GeometryReader { geo in
            let imgRect = computeImageRect(in: geo.size, imageSize: activeImage.size, cropToFill: cropToFill)
            ZStack {
                FujiMetalPreviewView(
                    image: activeImage,
                    simulation: simulation,
                    settings: settings,
                    bypass: bypass,
                    splitMode: splitMode && !bypass,
                    splitPos: splitPos,
                    cropToFill: cropToFill
                )

                if splitMode && !bypass {
                    let handleX = imgRect.minX + imgRect.width * CGFloat(splitPos)
                    Rectangle()
                        .fill(GrainDeckColors.accent(colorScheme))
                        .frame(width: 2, height: imgRect.height)
                        .position(x: handleX, y: imgRect.midY)
                        .shadow(color: .black.opacity(0.55), radius: 2)
                        .allowsHitTesting(false)

                    ZStack {
                        Circle()
                            .fill(GrainDeckColors.accent(colorScheme))
                            .frame(width: 30, height: 30)
                            .overlay(
                                Image(systemName: "arrow.left.and.right")
                                    .font(.system(size: 12, weight: .bold))
                                    .foregroundStyle(.black)
                            )
                            .shadow(color: .black.opacity(0.45), radius: 3)
                    }
                    .frame(width: 44, height: 44)
                    .contentShape(Circle())
                    .position(x: handleX, y: imgRect.midY)
                    .highPriorityGesture(
                        DragGesture(minimumDistance: 0, coordinateSpace: .named("splitCanvas"))
                            .onChanged { value in
                                let norm = Float((value.location.x - imgRect.minX) / max(imgRect.width, 1))
                                splitPos = min(max(norm, 0.03), 0.97)
                            }
                    )
                }
            }
            .coordinateSpace(name: "splitCanvas")
        }
    }

    @ViewBuilder
    private func compareHalfPreview(
        label: String,
        sim: FilmSimulation,
        set: RecipeSettings,
        isBypassed: Bool,
        showClose: Bool
    ) -> some View {
        let spaceName = showClose ? "compareSplit_R" : "compareSplit_L"
        GeometryReader { geo in
            let imgRect = computeImageRect(in: geo.size, imageSize: activeImage.size, cropToFill: false)
            ZStack(alignment: .topLeading) {
                FujiMetalPreviewView(
                    image: activeImage,
                    simulation: sim,
                    settings: set,
                    bypass: isBypassed,
                    splitMode: splitMode && !isBypassed,
                    splitPos: splitPos,
                    cropToFill: false
                )

                if splitMode && !isBypassed {
                    let handleX = imgRect.minX + imgRect.width * CGFloat(splitPos)
                    Rectangle()
                        .fill(GrainDeckColors.accent(colorScheme))
                        .frame(width: 2, height: imgRect.height)
                        .position(x: handleX, y: imgRect.midY)
                        .allowsHitTesting(false)

                    ZStack {
                        Circle()
                            .fill(GrainDeckColors.accent(colorScheme))
                            .frame(width: 24, height: 24)
                            .overlay(
                                Image(systemName: "arrow.left.and.right")
                                    .font(.system(size: 10, weight: .bold))
                                    .foregroundStyle(.black)
                            )
                            .shadow(color: .black.opacity(0.4), radius: 2)
                    }
                    .frame(width: 44, height: 44)
                    .contentShape(Circle())
                    .position(x: handleX, y: imgRect.midY)
                    .highPriorityGesture(
                        DragGesture(minimumDistance: 0, coordinateSpace: .named(spaceName))
                            .onChanged { value in
                                let norm = Float((value.location.x - imgRect.minX) / max(imgRect.width, 1))
                                splitPos = min(max(norm, 0.03), 0.97)
                            }
                    )
                }

                HStack(spacing: 4) {
                    Text(label)
                        .font(.system(size: 10, weight: .bold))
                        .lineLimit(1)
                        .foregroundStyle(.white)
                        .padding(.horizontal, 7)
                        .padding(.vertical, 3)
                        .background(Color.black.opacity(0.66))
                        .clipShape(Capsule())
                    Spacer()
                    if showClose {
                        Button {
                            self.compareRecipe = nil
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .font(.caption)
                                .foregroundStyle(.white)
                                .padding(4)
                                .background(Color.black.opacity(0.55))
                                .clipShape(Circle())
                        }
                    }
                }
                .padding(6)
            }
            .coordinateSpace(name: spaceName)
        }
    }
}

private func computeImageRect(in containerSize: CGSize, imageSize: CGSize, cropToFill: Bool) -> CGRect {
    let boxW = max(containerSize.width, 1)
    let boxH = max(containerSize.height, 1)
    if cropToFill {
        return CGRect(x: 0, y: 0, width: boxW, height: boxH)
    }
    let viewAspect = boxW / boxH
    let imgAspect = max(imageSize.width, 1) / max(imageSize.height, 1)
    let imgW = imgAspect > viewAspect ? boxW : boxH * imgAspect
    let imgH = imgAspect > viewAspect ? boxW / imgAspect : boxH
    return CGRect(
        x: (boxW - imgW) * 0.5,
        y: (boxH - imgH) * 0.5,
        width: imgW,
        height: imgH
    )
}

private struct FullscreenPreviewSheet: View {
    let image: UIImage
    @Binding var simulation: FilmSimulation
    @Binding var settings: RecipeSettings
    let lang: AppLanguage
    @Binding var splitMode: Bool
    @Binding var splitPos: Float
    @Binding var bypass: Bool
    let onBeforeEdit: () -> Void

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var zoomScale: CGFloat = 1.0
    @State private var showParamsPanel = false

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()

            GeometryReader { rootGeo in
                let isLandscape = rootGeo.size.width > rootGeo.size.height
                if showParamsPanel && isLandscape {
                    HStack(spacing: 0) {
                        previewStage
                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                        fullscreenParameterPanel
                            .frame(width: 320)
                            .background(Color(hex: 0x14171D))
                    }
                } else if showParamsPanel {
                    VStack(spacing: 0) {
                        previewStage
                            .frame(height: rootGeo.size.height * 0.54)
                        fullscreenParameterPanel
                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                            .background(Color(hex: 0x14171D))
                    }
                } else {
                    previewStage
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            }
        }
        .overlay(alignment: .topTrailing) {
            HStack(spacing: 8) {
                Button {
                    if reduceMotion {
                        showParamsPanel.toggle()
                    } else {
                        withAnimation(.easeInOut(duration: 0.2)) {
                            showParamsPanel.toggle()
                        }
                    }
                } label: {
                    Image(systemName: "slider.horizontal.3")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(showParamsPanel ? Color.black : Color.white)
                        .padding(10)
                        .background(showParamsPanel ? AnyShapeStyle(GrainDeckColors.accent(colorScheme)) : AnyShapeStyle(.ultraThinMaterial))
                        .clipShape(Circle())
                }

                Button {
                    splitMode.toggle()
                } label: {
                    Image(systemName: "square.split.2x1")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(splitMode ? Color.black : Color.white)
                        .padding(10)
                        .background(splitMode ? AnyShapeStyle(GrainDeckColors.accent(colorScheme)) : AnyShapeStyle(.ultraThinMaterial))
                        .clipShape(Circle())
                }

                Button {
                    bypass.toggle()
                } label: {
                    Text(bypass ? L10n.tr("Оригинал", "Original", lang: lang) : L10n.tr("Симуляция", "Recipe", lang: lang))
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        .background(.ultraThinMaterial)
                        .clipShape(Capsule())
                }

                Button {
                    dismiss()
                } label: {
                    Image(systemName: "xmark")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.white)
                        .padding(10)
                        .background(.ultraThinMaterial)
                        .clipShape(Circle())
                }
            }
            .padding(.top, 12)
            .padding(.trailing, 14)
        }
    }

    private var previewStage: some View {
        GeometryReader { geo in
            let imgRect = computeImageRect(in: geo.size, imageSize: image.size, cropToFill: false)
            ZStack {
                FujiMetalPreviewView(
                    image: image,
                    simulation: simulation,
                    settings: settings,
                    bypass: bypass,
                    splitMode: splitMode && !bypass,
                    splitPos: splitPos,
                    cropToFill: false
                )

                if splitMode && !bypass {
                    let handleX = imgRect.minX + imgRect.width * CGFloat(splitPos)
                    Rectangle()
                        .fill(GrainDeckColors.accent(colorScheme))
                        .frame(width: 2.5, height: imgRect.height)
                        .position(x: handleX, y: imgRect.midY)
                        .shadow(color: .black.opacity(0.6), radius: 2)
                        .allowsHitTesting(false)

                    ZStack {
                        Circle()
                            .fill(GrainDeckColors.accent(colorScheme))
                            .frame(width: 38, height: 38)
                            .overlay(
                                Image(systemName: "arrow.left.and.right")
                                    .font(.system(size: 15, weight: .bold))
                                    .foregroundStyle(.black)
                            )
                            .shadow(color: .black.opacity(0.55), radius: 4)
                    }
                    .frame(width: 52, height: 52)
                    .contentShape(Circle())
                    .position(x: handleX, y: imgRect.midY)
                    .highPriorityGesture(
                        DragGesture(minimumDistance: 0, coordinateSpace: .named("fullscreenSplitCanvas"))
                            .onChanged { val in
                                let norm = Float((val.location.x - imgRect.minX) / max(imgRect.width, 1))
                                splitPos = min(max(norm, 0.02), 0.98)
                            }
                    )
                }
            }
            .coordinateSpace(name: "fullscreenSplitCanvas")
            .scaleEffect(splitMode ? 1.0 : zoomScale)
            .simultaneousGesture(
                MagnificationGesture()
                    .onChanged { val in
                        guard !splitMode else { return }
                        zoomScale = min(max(val, 1.0), 4.0)
                    }
            )
        }
        .clipped()
    }

    private var fullscreenParameterPanel: some View {
        ScrollView {
            VStack(spacing: 10) {
                stepperRow(
                    title: L10n.tr("Плёнка", "Film Sim", lang: lang),
                    valueLabel: simulation.shortName,
                    onPrev: {
                        let all = FilmSimulation.allCases
                        let idx = (all.firstIndex(of: simulation) ?? 0) - 1
                        onBeforeEdit()
                        let next = all[(idx + all.count) % all.count]
                        simulation = next
                        settings = settings.normalized(for: next)
                    },
                    onNext: {
                        let all = FilmSimulation.allCases
                        let idx = (all.firstIndex(of: simulation) ?? 0) + 1
                        onBeforeEdit()
                        let next = all[idx % all.count]
                        simulation = next
                        settings = settings.normalized(for: next)
                    }
                )

                stepperRow(
                    title: "DR",
                    valueLabel: settings.dynamicRange.label,
                    onPrev: {
                        let all = DynamicRange.allCases
                        let idx = ((all.firstIndex(of: settings.dynamicRange) ?? 0) - 1 + all.count) % all.count
                        onBeforeEdit()
                        settings.dynamicRange = all[idx]
                    },
                    onNext: {
                        let all = DynamicRange.allCases
                        let idx = ((all.firstIndex(of: settings.dynamicRange) ?? 0) + 1) % all.count
                        onBeforeEdit()
                        settings.dynamicRange = all[idx]
                    }
                )

                stepperRow(
                    title: "DR Priority",
                    valueLabel: settings.dRangePriority.label,
                    onPrev: {
                        let all = DRangePriority.allCases
                        let idx = ((all.firstIndex(of: settings.dRangePriority) ?? 0) - 1 + all.count) % all.count
                        onBeforeEdit()
                        settings.dRangePriority = all[idx]
                    },
                    onNext: {
                        let all = DRangePriority.allCases
                        let idx = ((all.firstIndex(of: settings.dRangePriority) ?? 0) + 1) % all.count
                        onBeforeEdit()
                        settings.dRangePriority = all[idx]
                    }
                )

                stepperRow(
                    title: L10n.tr("ББ", "WB", lang: lang),
                    valueLabel: settings.whiteBalance == .colorTemp ? "\(settings.wbColorTemp)K" : settings.whiteBalance.label,
                    onPrev: {
                        let all = WhiteBalanceMode.allCases
                        let idx = ((all.firstIndex(of: settings.whiteBalance) ?? 0) - 1 + all.count) % all.count
                        onBeforeEdit()
                        settings.whiteBalance = all[idx]
                    },
                    onNext: {
                        let all = WhiteBalanceMode.allCases
                        let idx = ((all.firstIndex(of: settings.whiteBalance) ?? 0) + 1) % all.count
                        onBeforeEdit()
                        settings.whiteBalance = all[idx]
                    }
                )

                if settings.whiteBalance == .colorTemp {
                    intSliderRow(title: L10n.tr("Кельвины", "Temp (K)", lang: lang), value: $settings.wbColorTemp, range: 2500...10000, step: 100, defaultValue: 5500)
                }
                intSliderRow(title: "WB Shift R", value: $settings.wbShiftR, range: -9...9, step: 1, defaultValue: 0)
                intSliderRow(title: "WB Shift B", value: $settings.wbShiftB, range: -9...9, step: 1, defaultValue: 0)
                doubleSliderRow(title: "Highlight", value: $settings.highlight, range: -2.0...4.0, step: 0.5, defaultValue: 0.0)
                doubleSliderRow(title: "Shadow", value: $settings.shadow, range: -2.0...4.0, step: 0.5, defaultValue: 0.0)

                if simulation.isMonochrome {
                    if simulation.supportsMonoToning {
                        intSliderRow(title: "Mono WC", value: $settings.monoWC, range: -18...18, step: 1, defaultValue: 0)
                        intSliderRow(title: "Mono MG", value: $settings.monoMG, range: -18...18, step: 1, defaultValue: 0)
                    }
                } else {
                    intSliderRow(title: "Color", value: $settings.color, range: -4...4, step: 1, defaultValue: 0)
                }

                intSliderRow(title: "Sharpness", value: $settings.sharpness, range: -4...4, step: 1, defaultValue: 0)
                intSliderRow(title: "High ISO NR", value: $settings.highIsoNR, range: -4...4, step: 1, defaultValue: 0)
                intSliderRow(title: "Clarity", value: $settings.clarity, range: -5...5, step: 1, defaultValue: 0)

                stepperRow(
                    title: "Grain",
                    valueLabel: settings.grainEffect.label,
                    onPrev: {
                        let all = GrainEffect.allCases
                        let idx = ((all.firstIndex(of: settings.grainEffect) ?? 0) - 1 + all.count) % all.count
                        onBeforeEdit()
                        settings.grainEffect = all[idx]
                    },
                    onNext: {
                        let all = GrainEffect.allCases
                        let idx = ((all.firstIndex(of: settings.grainEffect) ?? 0) + 1) % all.count
                        onBeforeEdit()
                        settings.grainEffect = all[idx]
                    }
                )

                if !simulation.isMonochrome {
                    stepperRow(
                        title: "CC Effect",
                        valueLabel: settings.colorChromeEffect.label,
                        onPrev: {
                            let all = ColorChromeLevel.allCases
                            let idx = ((all.firstIndex(of: settings.colorChromeEffect) ?? 0) - 1 + all.count) % all.count
                            onBeforeEdit()
                            settings.colorChromeEffect = all[idx]
                        },
                        onNext: {
                            let all = ColorChromeLevel.allCases
                            let idx = ((all.firstIndex(of: settings.colorChromeEffect) ?? 0) + 1) % all.count
                            onBeforeEdit()
                            settings.colorChromeEffect = all[idx]
                        }
                    )
                    stepperRow(
                        title: "CC FX Blue",
                        valueLabel: settings.colorChromeFxBlue.label,
                        onPrev: {
                            let all = ColorChromeLevel.allCases
                            let idx = ((all.firstIndex(of: settings.colorChromeFxBlue) ?? 0) - 1 + all.count) % all.count
                            onBeforeEdit()
                            settings.colorChromeFxBlue = all[idx]
                        },
                        onNext: {
                            let all = ColorChromeLevel.allCases
                            let idx = ((all.firstIndex(of: settings.colorChromeFxBlue) ?? 0) + 1) % all.count
                            onBeforeEdit()
                            settings.colorChromeFxBlue = all[idx]
                        }
                    )
                }
            }
            .padding(14)
        }
        .preferredColorScheme(.dark)
    }

    private func stepperRow(title: String, valueLabel: String, onPrev: @escaping () -> Void, onNext: @escaping () -> Void) -> some View {
        HStack {
            Text(title)
                .font(.caption.weight(.semibold))
                .foregroundStyle(.secondary)
            Spacer()
            Button(action: onPrev) {
                Image(systemName: "chevron.left.circle.fill")
                    .font(.subheadline)
            }
            Text(valueLabel)
                .font(.caption.weight(.bold))
                .foregroundStyle(.white)
                .frame(minWidth: 96)
                .lineLimit(1)
            Button(action: onNext) {
                Image(systemName: "chevron.right.circle.fill")
                    .font(.subheadline)
            }
        }
        .padding(.vertical, 3)
    }

    private func intSliderRow(title: String, value: Binding<Int>, range: ClosedRange<Int>, step: Int, defaultValue: Int) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack {
                Text(title).font(.caption.weight(.medium)).foregroundStyle(.white)
                Spacer()
                Button {
                    onBeforeEdit()
                    value.wrappedValue = defaultValue
                } label: {
                    Image(systemName: "arrow.counterclockwise")
                        .font(.caption)
                        .foregroundStyle(value.wrappedValue == defaultValue ? Color.secondary.opacity(0.35) : GrainDeckColors.accent(.dark))
                }
                .disabled(value.wrappedValue == defaultValue)
                Text("\(value.wrappedValue >= 0 && range.lowerBound < 0 ? "+" : "")\(value.wrappedValue)")
                    .font(.caption.monospacedDigit().bold())
                    .foregroundStyle(.white)
                    .frame(minWidth: 40, alignment: .trailing)
            }
            Slider(
                value: Binding(
                    get: { Double(value.wrappedValue) },
                    set: { value.wrappedValue = Int(($0 / Double(step)).rounded()) * step }
                ),
                in: Double(range.lowerBound)...Double(range.upperBound),
                step: Double(step),
                onEditingChanged: { editing in
                    if editing { onBeforeEdit() }
                }
            )
            .tint(GrainDeckColors.accent(.dark))
        }
    }

    private func doubleSliderRow(title: String, value: Binding<Double>, range: ClosedRange<Double>, step: Double, defaultValue: Double) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack {
                Text(title).font(.caption.weight(.medium)).foregroundStyle(.white)
                Spacer()
                Button {
                    onBeforeEdit()
                    value.wrappedValue = defaultValue
                } label: {
                    Image(systemName: "arrow.counterclockwise")
                        .font(.caption)
                        .foregroundStyle(abs(value.wrappedValue - defaultValue) < 0.01 ? Color.secondary.opacity(0.35) : GrainDeckColors.accent(.dark))
                }
                .disabled(abs(value.wrappedValue - defaultValue) < 0.01)
                Text(String(format: "%+.1f", value.wrappedValue))
                    .font(.caption.monospacedDigit().bold())
                    .foregroundStyle(.white)
                    .frame(minWidth: 40, alignment: .trailing)
            }
            Slider(
                value: value,
                in: range,
                step: step,
                onEditingChanged: { editing in
                    if editing { onBeforeEdit() }
                }
            )
            .tint(GrainDeckColors.accent(.dark))
        }
    }
}
