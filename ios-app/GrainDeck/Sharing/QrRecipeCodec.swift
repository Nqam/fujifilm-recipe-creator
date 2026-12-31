import AVFoundation
import CoreImage
import Foundation
import PhotosUI
import SwiftUI
import UIKit

enum QrRecipeCodec {
    private static let shareBase = "https://nqam.github.io/fujifilm-recipe-creator/?r="

    static func encodeToShareUrl(_ recipe: FilmRecipe) -> String {
        let s = recipe.settings
        let compact: [String: Any] = [
            "v": 1,
            "n": String(recipe.name.prefix(60)),
            "c": recipe.category,
            "s": recipe.simulation.rawValue,
            "d": String(recipe.description.prefix(180)),
            "p": [
                "dynamic_range": s.dynamicRange.rawValue,
                "d_range_priority": s.dRangePriority.rawValue,
                "white_balance": s.whiteBalance.rawValue,
                "wb_color_temp": s.wbColorTemp,
                "wb_shift_r": s.wbShiftR,
                "wb_shift_b": s.wbShiftB,
                "highlight": s.highlight,
                "shadow": s.shadow,
                "color": s.color,
                "sharpness": s.sharpness,
                "high_iso_nr": s.highIsoNR,
                "clarity": s.clarity,
                "grain_effect": s.grainEffect.rawValue,
                "color_chrome_effect": s.colorChromeEffect.rawValue,
                "color_chrome_fx_blue": s.colorChromeFxBlue.rawValue,
                "mono_wc": s.monoWC,
                "mono_mg": s.monoMG,
            ],
        ]
        guard let jsonData = try? JSONSerialization.data(withJSONObject: compact, options: []) else {
            return shareBase
        }
        let b64 = jsonData.base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
        return "\(shareBase)\(b64)"
    }

    static func decodeRecipe(_ raw: String) -> FilmRecipe? {
        guard let trimmed = InputSanitizer.validateUntrustedPayload(raw, maxBytes: 16_384) else {
            return nil
        }

        let jsonStr: String
        if trimmed.hasPrefix("http://") || trimmed.hasPrefix("https://"),
           let comp = URLComponents(string: trimmed),
           let rParam = comp.queryItems?.first(where: { $0.name == "r" })?.value,
           let decoded = decodeBase64Url(rParam) {
            jsonStr = decoded
        } else if trimmed.hasPrefix("FR1:"),
                  let decoded = decodeBase64Url(String(trimmed.dropFirst(4))) {
            jsonStr = decoded
        } else if trimmed.hasPrefix("{") {
            jsonStr = trimmed
        } else {
            return nil
        }

        guard let data = jsonStr.data(using: .utf8),
              let obj = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else {
            return nil
        }
        return parseCompactOrFull(obj)
    }

    static func generateQrImage(from content: String, size: CGFloat = 512) -> UIImage? {
        guard let data = content.data(using: .utf8),
              let filter = CIFilter(name: "CIQRCodeGenerator") else {
            return nil
        }
        filter.setValue(data, forKey: "inputMessage")
        filter.setValue("M", forKey: "inputCorrectionLevel")
        guard let output = filter.outputImage else { return nil }

        let scale = size / max(output.extent.width, 1)
        let scaled = output.transformed(by: CGAffineTransform(scaleX: scale, y: scale))
        let context = CIContext()
        guard let cg = context.createCGImage(scaled, from: scaled.extent) else { return nil }
        return UIImage(cgImage: cg)
    }

    static func decodeQrFromImage(_ image: UIImage) -> String? {
        guard let ciImage = CIImage(image: image) else { return nil }
        let detector = CIDetector(
            ofType: CIDetectorTypeQRCode,
            context: nil,
            options: [CIDetectorAccuracy: CIDetectorAccuracyHigh]
        )
        let features = detector?.features(in: ciImage) as? [CIQRCodeFeature]
        return features?.first?.messageString
    }

    private static func decodeBase64Url(_ str: String) -> String? {
        var b64 = str
            .replacingOccurrences(of: "-", with: "+")
            .replacingOccurrences(of: "_", with: "/")
        let rem = b64.count % 4
        if rem > 0 { b64 += String(repeating: "=", count: 4 - rem) }
        guard let data = Data(base64Encoded: b64) else { return nil }
        return String(data: data, encoding: .utf8)
    }

    private static func parseCompactOrFull(_ obj: [String: Any]) -> FilmRecipe? {
        guard let name = (obj["n"] as? String) ?? (obj["name"] as? String),
              let rawSim = (obj["s"] as? String) ?? (obj["simulation"] as? String),
              let pObj = (obj["p"] as? [String: Any]) ?? (obj["settings"] as? [String: Any]) else {
            return nil
        }
        let rawCat = (obj["c"] as? String) ?? (obj["category"] as? String) ?? "universal"
        let cat = RecipeCategory.from(id: rawCat)
        let cleanName = InputSanitizer.sanitizeText(name, maxLength: 64, allowNewlines: false)
            .trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanName.isEmpty else { return nil }
        let desc = InputSanitizer.sanitizeText((obj["d"] as? String) ?? (obj["description"] as? String) ?? "", maxLength: 300)
        let sim = FilmSimulation.from(idOrName: rawSim)

        let settings = RecipeSettings(
            dynamicRange: DynamicRange(rawValue: (pObj["dynamic_range"] as? String) ?? "DR100") ?? .dr100,
            dRangePriority: DRangePriority(rawValue: (pObj["d_range_priority"] as? String) ?? "OFF") ?? .off,
            whiteBalance: WhiteBalanceMode(rawValue: (pObj["white_balance"] as? String) ?? "DAYLIGHT") ?? .daylight,
            wbColorTemp: (pObj["wb_color_temp"] as? Int) ?? 5500,
            wbShiftR: (pObj["wb_shift_r"] as? Int) ?? 0,
            wbShiftB: (pObj["wb_shift_b"] as? Int) ?? 0,
            highlight: (pObj["highlight"] as? Double) ?? Double((pObj["highlight"] as? Int) ?? 0),
            shadow: (pObj["shadow"] as? Double) ?? Double((pObj["shadow"] as? Int) ?? 0),
            color: (pObj["color"] as? Int) ?? 0,
            sharpness: (pObj["sharpness"] as? Int) ?? 0,
            highIsoNR: (pObj["high_iso_nr"] as? Int) ?? 0,
            clarity: (pObj["clarity"] as? Int) ?? 0,
            grainEffect: GrainEffect(rawValue: (pObj["grain_effect"] as? String) ?? "OFF") ?? .off,
            colorChromeEffect: ColorChromeLevel(rawValue: (pObj["color_chrome_effect"] as? String) ?? "OFF") ?? .off,
            colorChromeFxBlue: ColorChromeLevel(rawValue: (pObj["color_chrome_fx_blue"] as? String) ?? "OFF") ?? .off,
            monoWC: (pObj["mono_wc"] as? Int) ?? 0,
            monoMG: (pObj["mono_mg"] as? Int) ?? 0
        ).normalized(for: sim)

        return FilmRecipe(
            id: "qr-\(UUID().uuidString.prefix(8).lowercased())",
            name: cleanName,
            description: desc,
            category: cat.rawValue,
            simulation: sim,
            settings: settings,
            previewAsset: cat.defaultPreviewFile,
            isUserCreated: true
        )
    }
}

struct QrExportSheetView: View {
    let recipe: FilmRecipe
    let lang: AppLanguage
    @Environment(\.dismiss) private var dismiss
    @State private var copied = false

    private var shareUrl: String { QrRecipeCodec.encodeToShareUrl(recipe) }

    var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                Text(L10n.tr(
                    "Отсканируйте QR-код на другом устройстве или в веб-версии.",
                    "Scan this QR code on another device or in the web app.",
                    lang: lang
                ))
                .font(.footnote)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)

                if let qr = QrRecipeCodec.generateQrImage(from: shareUrl, size: 512) {
                    Image(uiImage: qr)
                        .interpolation(.none)
                        .resizable()
                        .scaledToFit()
                        .frame(width: 240, height: 240)
                        .padding(12)
                        .background(Color.white)
                        .clipShape(RoundedRectangle(cornerRadius: 16))
                }

                Text(recipe.name)
                    .font(.headline)

                Button {
                    UIPasteboard.general.string = shareUrl
                    UINotificationFeedbackGenerator().notificationOccurred(.success)
                    copied = true
                } label: {
                    Label(
                        copied ? L10n.tr("Ссылка скопирована", "Link Copied", lang: lang)
                               : L10n.tr("Копировать ссылку", "Copy Share Link", lang: lang),
                        systemImage: copied ? "checkmark" : "doc.on.doc"
                    )
                    .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .padding(.horizontal)

                Spacer()
            }
            .padding()
            .navigationTitle(L10n.tr("QR-код рецепта", "Recipe QR Code", lang: lang))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(L10n.tr("Готово", "Done", lang: lang)) { dismiss() }
                }
            }
        }
    }
}

struct QrCameraScannerView: UIViewControllerRepresentable {
    let onCode: (String) -> Void
    let onError: (String) -> Void

    func makeUIViewController(context: Context) -> ScannerVC {
        let vc = ScannerVC()
        vc.onCode = onCode
        vc.onError = onError
        return vc
    }

    func updateUIViewController(_ uiViewController: ScannerVC, context: Context) {}

    final class ScannerVC: UIViewController, AVCaptureMetadataOutputObjectsDelegate {
        var onCode: ((String) -> Void)?
        var onError: ((String) -> Void)?
        private var session: AVCaptureSession?
        private var previewLayer: AVCaptureVideoPreviewLayer?
        private var handled = false

        override func viewDidLoad() {
            super.viewDidLoad()
            view.backgroundColor = .black

            guard let device = AVCaptureDevice.default(for: .video),
                  let input = try? AVCaptureDeviceInput(device: device) else {
                onError?("Camera unavailable")
                return
            }

            let session = AVCaptureSession()
            guard session.canAddInput(input) else {
                onError?("Cannot add camera input")
                return
            }
            session.addInput(input)

            let output = AVCaptureMetadataOutput()
            guard session.canAddOutput(output) else {
                onError?("Cannot add metadata output")
                return
            }
            session.addOutput(output)
            output.setMetadataObjectsDelegate(self, queue: .main)
            output.metadataObjectTypes = [.qr]

            let preview = AVCaptureVideoPreviewLayer(session: session)
            preview.videoGravity = .resizeAspectFill
            preview.frame = view.bounds
            view.layer.addSublayer(preview)
            self.previewLayer = preview
            self.session = session

            DispatchQueue.global(qos: .userInitiated).async {
                session.startRunning()
            }
        }

        override func viewDidLayoutSubviews() {
            super.viewDidLayoutSubviews()
            previewLayer?.frame = view.bounds
        }

        override func viewWillDisappear(_ animated: Bool) {
            super.viewWillDisappear(animated)
            session?.stopRunning()
        }

        func metadataOutput(
            _ output: AVCaptureMetadataOutput,
            didOutput metadataObjects: [AVMetadataObject],
            from connection: AVCaptureConnection
        ) {
            guard !handled,
                  let obj = metadataObjects.first as? AVMetadataMachineReadableCodeObject,
                  let str = obj.stringValue else { return }
            handled = true
            session?.stopRunning()
            onCode?(str)
        }
    }
}

struct QrImportSheetView: View {
    let lang: AppLanguage
    let onImport: (FilmRecipe) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var textInput = ""
    @State private var errorMsg: String?
    @State private var showCameraScanner = false
    @State private var pickerItem: PhotosPickerItem?

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Button {
                        errorMsg = nil
                        showCameraScanner = true
                    } label: {
                        Label(L10n.tr("Сканировать камерой", "Scan with Camera", lang: lang), systemImage: "qrcode.viewfinder")
                    }

                    PhotosPicker(selection: $pickerItem, matching: .images) {
                        Label(L10n.tr("Выбрать фото QR из галереи", "Pick QR Photo from Library", lang: lang), systemImage: "photo")
                    }
                }

                Section(L10n.tr("Или вставьте ссылку / JSON", "Or Paste Link / JSON", lang: lang)) {
                    TextEditor(text: $textInput)
                        .frame(minHeight: 100)
                        .font(.system(.caption, design: .monospaced))
                        .onChange(of: textInput) { val in
                            let clean = InputSanitizer.sanitizeText(val, maxLength: 8192, allowNewlines: true)
                            if clean != val { textInput = clean }
                        }

                    if let errorMsg {
                        Text(errorMsg)
                            .font(.caption)
                            .foregroundStyle(.red)
                    }

                    Button(L10n.tr("Импортировать", "Import", lang: lang)) {
                        if let recipe = QrRecipeCodec.decodeRecipe(textInput) {
                            onImport(recipe)
                            dismiss()
                        } else {
                            errorMsg = L10n.tr("Некорректная ссылка или JSON рецепта.", "Invalid share link or recipe JSON.", lang: lang)
                        }
                    }
                    .disabled(textInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
            .navigationTitle(L10n.tr("Импорт из QR-кода", "Import QR Recipe", lang: lang))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L10n.tr("Отмена", "Cancel", lang: lang)) { dismiss() }
                }
            }
            .sheet(isPresented: $showCameraScanner) {
                NavigationStack {
                    QrCameraScannerView(
                        onCode: { raw in
                            showCameraScanner = false
                            if let recipe = QrRecipeCodec.decodeRecipe(raw) {
                                onImport(recipe)
                                dismiss()
                            } else {
                                errorMsg = L10n.tr("QR-код не содержит корректный рецепт.", "QR code does not contain a valid recipe.", lang: lang)
                            }
                        },
                        onError: { _ in
                            showCameraScanner = false
                            errorMsg = L10n.tr("Камера недоступна — выберите фото QR из галереи или вставьте ссылку.", "Camera unavailable — pick a QR photo or paste a link.", lang: lang)
                        }
                    )
                    .navigationTitle(L10n.tr("Сканер QR", "QR Scanner", lang: lang))
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button(L10n.tr("Закрыть", "Close", lang: lang)) { showCameraScanner = false }
                        }
                    }
                }
            }
            .onChange(of: pickerItem) { newItem in
                guard let newItem else { return }
                pickerItem = nil
                Task {
                    guard let data = try? await newItem.loadTransferable(type: Data.self) else {
                        await MainActor.run {
                            errorMsg = L10n.tr("Не удалось загрузить изображение из галереи.", "Could not load image from library.", lang: lang)
                        }
                        return
                    }
                    let recipe: FilmRecipe? = await withCheckedContinuation { continuation in
                        DispatchQueue.global(qos: .userInitiated).async {
                            let img = PreviewImageLoader.shared.downsampleImage(data: data, maxDimension: 1400)
                                ?? UIImage(data: data)
                            let decoded = img.flatMap { QrRecipeCodec.decodeQrFromImage($0) }
                            let rec = decoded.flatMap { QrRecipeCodec.decodeRecipe($0) }
                            continuation.resume(returning: rec)
                        }
                    }
                    await MainActor.run {
                        if let recipe {
                            onImport(recipe)
                            dismiss()
                        } else {
                            errorMsg = L10n.tr("Не удалось распознать рецепт на изображении.", "Could not decode recipe from image.", lang: lang)
                        }
                    }
                }
            }
        }
    }
}

// MARK: - Unified Share Sheet (QR Code + JSON Dictionary)

private struct ShareActivityPayload: Identifiable {
    let id = UUID()
    let items: [Any]
}

struct RecipeShareSheetView: View {
    let recipe: FilmRecipe
    let jsonText: String
    let lang: AppLanguage
    @Environment(\.dismiss) private var dismiss

    enum ShareMode: Int, CaseIterable {
        case qr = 0
        case json = 1
    }

    @State private var mode: ShareMode = .qr
    @State private var copiedFeedback = false
    @State private var cachedQrCard: UIImage?
    @State private var sharePayload: ShareActivityPayload?

    private var shareUrl: String {
        QrRecipeCodec.encodeToShareUrl(recipe)
    }

    private var qrCardImage: UIImage? {
        guard let rawQr = QrRecipeCodec.generateQrImage(from: shareUrl, size: 640) else { return nil }
        let width: CGFloat = 760
        let height: CGFloat = 860
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: width, height: height))
        return renderer.image { ctx in
            UIColor.white.setFill()
            ctx.fill(CGRect(x: 0, y: 0, width: width, height: height))

            rawQr.draw(in: CGRect(x: 60, y: 50, width: 640, height: 640))

            let titleStyle = NSMutableParagraphStyle()
            titleStyle.alignment = .center
            let titleAttrs: [NSAttributedString.Key: Any] = [
                .font: UIFont.systemFont(ofSize: 30, weight: .bold),
                .foregroundColor: UIColor.black,
                .paragraphStyle: titleStyle
            ]
            (recipe.name as NSString).draw(
                in: CGRect(x: 40, y: 712, width: width - 80, height: 70),
                withAttributes: titleAttrs
            )

            let subAttrs: [NSAttributedString.Key: Any] = [
                .font: UIFont.systemFont(ofSize: 20, weight: .medium),
                .foregroundColor: UIColor.darkGray,
                .paragraphStyle: titleStyle
            ]
            ("\(recipe.simulation.displayName) · GrainDeck" as NSString).draw(
                in: CGRect(x: 40, y: 782, width: width - 80, height: 40),
                withAttributes: subAttrs
            )
        }
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                Picker("", selection: $mode) {
                    Text(L10n.tr("QR-код", "QR Code", lang: lang)).tag(ShareMode.qr)
                    Text("JSON").tag(ShareMode.json)
                }
                .pickerStyle(.segmented)
                .padding(.horizontal)

                if mode == .qr {
                    ScrollView {
                        VStack(spacing: 14) {
                            if let img = cachedQrCard ?? qrCardImage {
                                Image(uiImage: img)
                                    .resizable()
                                    .interpolation(.none)
                                    .scaledToFit()
                                    .frame(maxWidth: 260)
                                    .clipShape(RoundedRectangle(cornerRadius: 14))
                                    .shadow(color: .black.opacity(0.15), radius: 8, y: 4)
                            }
                            Text(recipe.name)
                                .font(.headline)
                                .multilineTextAlignment(.center)
                            Text(recipe.simulation.displayName)
                                .font(.caption)
                                .foregroundStyle(.secondary)

                            VStack(spacing: 10) {
                                Button {
                                    if let img = cachedQrCard ?? qrCardImage {
                                        cachedQrCard = img
                                        sharePayload = ShareActivityPayload(items: [img])
                                    }
                                } label: {
                                    Label(L10n.tr("Поделиться картинкой QR", "Share QR Image", lang: lang), systemImage: "square.and.arrow.up")
                                        .frame(maxWidth: .infinity)
                                }
                                .buttonStyle(.borderedProminent)

                                Button {
                                    UIPasteboard.general.string = shareUrl
                                    UINotificationFeedbackGenerator().notificationOccurred(.success)
                                    copiedFeedback = true
                                } label: {
                                    Label(
                                        copiedFeedback
                                            ? L10n.tr("Ссылка скопирована", "Link Copied", lang: lang)
                                            : L10n.tr("Копировать ссылку рецепта", "Copy Recipe Link", lang: lang),
                                        systemImage: copiedFeedback ? "checkmark" : "doc.on.doc"
                                    )
                                    .frame(maxWidth: .infinity)
                                }
                                .buttonStyle(.bordered)
                            }
                            .padding(.top, 4)
                        }
                        .padding()
                    }
                } else {
                    VStack(spacing: 12) {
                        ScrollView {
                            Text(jsonText)
                                .font(.system(.caption, design: .monospaced))
                                .textSelection(.enabled)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(12)
                                .background(Color.secondary.opacity(0.1))
                                .clipShape(RoundedRectangle(cornerRadius: 10))
                        }

                        HStack(spacing: 10) {
                            Button {
                                UIPasteboard.general.string = jsonText
                                UINotificationFeedbackGenerator().notificationOccurred(.success)
                                copiedFeedback = true
                            } label: {
                                Label(
                                    copiedFeedback
                                        ? L10n.tr("Скопировано", "Copied", lang: lang)
                                        : L10n.tr("Копировать JSON", "Copy JSON", lang: lang),
                                    systemImage: copiedFeedback ? "checkmark" : "doc.on.doc"
                                )
                                .frame(maxWidth: .infinity)
                            }
                            .buttonStyle(.borderedProminent)

                            Button {
                                sharePayload = ShareActivityPayload(items: [jsonText])
                            } label: {
                                Label(L10n.tr("Поделиться", "Share", lang: lang), systemImage: "square.and.arrow.up")
                                    .frame(maxWidth: .infinity)
                            }
                            .buttonStyle(.bordered)
                        }
                    }
                    .padding(.horizontal)
                    .padding(.bottom)
                }
            }
            .navigationTitle(L10n.tr("Поделиться рецептом", "Share Recipe", lang: lang))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(L10n.tr("Готово", "Done", lang: lang)) { dismiss() }
                }
            }
            .onAppear {
                if cachedQrCard == nil {
                    cachedQrCard = qrCardImage
                }
            }
            .onChange(of: mode) { _ in copiedFeedback = false }
            .sheet(item: $sharePayload) { payload in
                ActivityShareSheet(items: payload.items)
            }
        }
    }
}

private struct ActivityShareSheet: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}
