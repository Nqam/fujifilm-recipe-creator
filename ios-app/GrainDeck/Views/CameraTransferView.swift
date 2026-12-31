import SwiftUI
import UIKit
import UniformTypeIdentifiers

struct CameraTransferView: View {
    @ObservedObject var session: ImageCapturePtpSession
    @ObservedObject var store: RecipeStore
    @Binding var selectedRecipeForTransfer: FilmRecipe?
    @Binding var customPhoto: UIImage?
    let onCopySlotToEditor: (FilmRecipe) -> Void

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    @State private var selectedSlot: Int = 1
    @State private var customSlotName: String = ""
    @State private var showConfirmWrite = false
    @State private var showRecipePicker = false
    @State private var lastWriteReport: SlotWriteReport?
    @State private var showSetupGuide = false
    @State private var showBackups = false
    @State private var showHistory = false
    @State private var showLogs = false
    @State private var showShutterImporter = false
    @State private var showShutterHelp = false
    @State private var shutterError: String?
    @State private var shutterInfoNote: String?
    @State private var writeErrorAlert: String?
    @State private var copiedBanner = false
    @State private var slotPreviewCategory: RecipeCategory? = nil
    @State private var slotPreviewVariant: Int = 0
    @State private var useCustomSlotPreview: Bool = false

    private var lang: AppLanguage { store.language }

    private var activeRecipe: FilmRecipe {
        selectedRecipeForTransfer ?? store.allRecipes.first ?? SampleRecipes.builtIn[0]
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                LazyVStack(spacing: 12) {
                    connectionStatusCard

                    if !session.slots.isEmpty {
                        slotsSection
                    }

                    writeToSlotCard

                    collapsibleCard(
                        title: L10n.fmt("Резервные копии слотов (%d)", "Slot Backups (%d)", lang: lang, store.slotBackups.count),
                        icon: "externaldrive.badge.timemachine",
                        isExpanded: $showBackups
                    ) {
                        backupsContent
                    }

                    collapsibleCard(
                        title: L10n.fmt("История операций (%d)", "Transfer History (%d)", lang: lang, store.transferHistory.count),
                        icon: "clock.arrow.circlepath",
                        isExpanded: $showHistory
                    ) {
                        historyContent
                    }

                    collapsibleCard(
                        title: L10n.fmt("Диагностический лог (%d)", "Diagnostic Log (%d)", lang: lang, session.logs.count),
                        icon: "terminal",
                        isExpanded: $showLogs
                    ) {
                        diagnosticLogContent
                    }
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .frame(maxWidth: horizontalSizeClass == .regular ? 860 : .infinity)
                .frame(maxWidth: .infinity)
            }
            .background(GrainDeckColors.pageBackground(colorScheme))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar(.hidden, for: .navigationBar)
            .onAppear {
                syncCustomSlotName(from: activeRecipe)
                if !session.isPhysicalCameraConnected && !session.isScanning {
                    session.startScanning()
                }
            }
            .onChange(of: session.isPhysicalCameraConnected) { connected in
                if connected && store.useSimulatedCamera {
                    store.useSimulatedCamera = false
                }
            }
            .onChange(of: selectedRecipeForTransfer) { _ in syncCustomSlotName(from: activeRecipe) }
            .onChange(of: session.maxDetectedSlots) { newMax in
                if selectedSlot > newMax { selectedSlot = max(1, newMax) }
            }
            .sheet(isPresented: $showRecipePicker) {
                SearchableRecipePickerSheet(
                    title: L10n.tr("Выбрать рецепт", "Select Recipe", lang: lang),
                    recipes: store.allRecipes,
                    lang: lang,
                    onSelect: { rec in
                        selectedRecipeForTransfer = rec
                        showRecipePicker = false
                    },
                    onCancel: { showRecipePicker = false }
                )
            }
            .alert(
                L10n.fmt("Подтвердить запись в слот C%d?", "Write to Slot C%d?", lang: lang, selectedSlot),
                isPresented: $showConfirmWrite
            ) {
                Button(L10n.tr("Записать (с авто-бэкапом)", "Write (Auto-Backup)", lang: lang)) {
                    Task {
                        let report = await session.writeRecipe(
                            activeRecipe,
                            customSlotName: customSlotName,
                            toSlot: selectedSlot
                        )
                        lastWriteReport = report
                        if report == nil {
                            writeErrorAlert = session.lastErrorMessage ?? L10n.tr(
                                "Не удалось записать рецепт в камеру. Проверьте подключение и режим USB RAW CONV./BACKUP RESTORE.",
                                "Could not write recipe to camera. Check USB connection and USB RAW CONV./BACKUP RESTORE mode.",
                                lang: lang
                            )
                        }
                    }
                }
                Button(L10n.tr("Отмена", "Cancel", lang: lang), role: .cancel) {}
            } message: {
                Text(L10n.fmt(
                    "Рецепт «%@» (%@) будет записан в слот C%d. Текущие настройки слота автоматически сохранятся в резервную копию.",
                    "Recipe '%@' (%@) will be written to slot C%d. Current slot settings will be backed up automatically.",
                    lang: lang,
                    activeRecipe.name,
                    activeRecipe.simulation.displayName,
                    selectedSlot
                ))
            }
            .alert(
                L10n.tr("Как определяется пробег затвора", "How Shutter Count Works", lang: lang),
                isPresented: $showShutterHelp
            ) {
                Button("OK", role: .cancel) {}
            } message: {
                Text(L10n.tr(
                    "Приложение считывает тег ImageCount (0x1438) из служебных данных Fujifilm MakerNotes внутри оригинального фото.\n\n• Кнопка «С камеры» автоматически проверяет последний снимок на SD-карте, если камера подключена в режиме USB CARD READER.\n• В режиме USB RAW CONV./BACKUP RESTORE (для записи рецептов) камера скрывает фото на SD-карте от iOS — в этом случае нажмите «Из JPEG/RAF» и выберите последнее оригинальное необработанное фото, сделанное на эту камеру.",
                    "GrainDeck reads Fujifilm MakerNotes tag ImageCount (0x1438) from an original photo.\n\n• 'From Camera' automatically reads the latest photo on the SD card when the camera is in USB CARD READER mode.\n• In USB RAW CONV./BACKUP RESTORE mode (used for writing recipe slots), the camera hides SD card files from iOS — tap 'JPEG/RAF' and choose the latest original unedited photo taken on your camera.",
                    lang: lang
                ))
            }
            .fileImporter(
                isPresented: $showShutterImporter,
                allowedContentTypes: [.jpeg, .data],
                allowsMultipleSelection: false
            ) { result in
                shutterError = nil
                switch result {
                case .success(let urls):
                    guard let url = urls.first else { return }
                    if let count = FujiMakerNotesParser.parseImageCount(fromFileURL: url) {
                        store.shutterCount = count
                        store.shutterCountUpdatedAt = Date()
                    } else {
                        shutterError = L10n.tr(
                            "Не найден тег ImageCount (0x1438). Выберите оригинальный JPEG или RAF с камеры Fujifilm.",
                            "ImageCount tag (0x1438) not found. Pick an original JPEG or RAF file from a Fujifilm camera.",
                            lang: lang
                        )
                    }
                case .failure(let err):
                    shutterError = err.localizedDescription
                }
            }
            .alert(
                L10n.tr("Ошибка работы с камерой", "Camera Error", lang: lang),
                isPresented: Binding(
                    get: { writeErrorAlert != nil },
                    set: { if !$0 { writeErrorAlert = nil } }
                )
            ) {
                Button("OK", role: .cancel) { writeErrorAlert = nil }
            } message: {
                Text(writeErrorAlert ?? "")
            }
        }
    }

    // MARK: - 1. Connection Status Card (Android-style)

    private var connectionStatusCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 10) {
                Circle()
                    .fill(session.discoveredCameraName != nil ? Color.green : Color.secondary.opacity(0.5))
                    .frame(width: 11, height: 11)

                VStack(alignment: .leading, spacing: 2) {
                    Text(session.discoveredCameraName ?? L10n.tr("Камера Fujifilm не подключена", "Fujifilm Camera Disconnected", lang: lang))
                        .font(.subheadline.bold())
                    Text(session.discoveredCameraName != nil
                         ? "\(session.detectedProfile.displayName) · FW \(session.deviceFirmware ?? "—") · \(session.usbModeLabel)"
                         : L10n.tr("Подключите камеру по USB-кабелю (Data) или включите Демо-режим", "Connect camera via USB data cable or enable Demo mode", lang: lang))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(2)
                }

                Spacer()

                Button {
                    Task { await session.runSafeReadOnlyProbe() }
                } label: {
                    Image(systemName: "arrow.clockwise")
                        .font(.subheadline)
                }
                .disabled(session.isBusy || session.discoveredCameraName == nil)
            }

            if !session.isPhysicalCameraConnected {
                Button {
                    Task { await session.checkForPhysicalCamera(lang: lang) }
                } label: {
                    HStack(spacing: 6) {
                        if session.isCheckingCamera {
                            ProgressView()
                                .controlSize(.mini)
                        } else {
                            Image(systemName: "cable.connector")
                        }
                        Text(L10n.tr("Проверить камеру", "Check Camera", lang: lang))
                    }
                    .font(.caption.weight(.semibold))
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.small)
                .disabled(session.isBusy || session.isCheckingCamera)
            } else {
                Button {
                    Task { await session.checkForPhysicalCamera(lang: lang) }
                } label: {
                    HStack(spacing: 6) {
                        if session.isCheckingCamera {
                            ProgressView()
                                .controlSize(.mini)
                        } else {
                            Image(systemName: "cable.connector")
                        }
                        Text(L10n.tr("Проверить камеру", "Check Camera", lang: lang))
                    }
                    .font(.caption.weight(.semibold))
                }
                .buttonStyle(.bordered)
                .controlSize(.small)
                .disabled(session.isBusy || session.isCheckingCamera)
            }

            if let notice = session.cameraCheckNotice {
                Label(notice, systemImage: "info.circle")
                    .font(.caption2)
                    .foregroundStyle(.orange)
            }

            if !session.isPhysicalCameraConnected {
                DisclosureGroup(L10n.tr("Настройка меню камеры", "Camera Menu Setup", lang: lang), isExpanded: $showSetupGuide) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("1. \(session.detectedProfile.usbMenuHint)")
                        Text("2. \(L10n.tr("Диск Film Simulation (если есть) → положение C", "Top Film Simulation dial (if present) → C", lang: lang))")
                        Text("3. \(L10n.tr("Соедините iPhone/iPad и камеру USB-кабелем (для iPhone с Lightning используйте Apple Lightning to USB Camera Adapter)", "Connect iPhone/iPad and camera via USB data cable (for Lightning iPhones, use an Apple Lightning to USB Camera Adapter)", lang: lang))")
                    }
                    .font(.caption2)
                    .foregroundStyle(.secondary)
                    .padding(.top, 4)
                }
                .font(.caption)
            } else if session.slots.isEmpty {
                VStack(alignment: .leading, spacing: 6) {
                    Text(session.lastStatusMessage)
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                    Button {
                        Task { await session.runSafeReadOnlyProbe() }
                    } label: {
                        Label(L10n.tr("Прочитать слоты камеры", "Read Camera Slots", lang: lang), systemImage: "arrow.clockwise")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.bordered)
                    .disabled(session.isBusy)
                }
            }

            if !session.isPhysicalCameraConnected {
                Toggle(L10n.tr("Демо-камера (без кабеля)", "Demo Camera Mode (No Cable)", lang: lang), isOn: $store.useSimulatedCamera)
                    .font(.caption)
                    .onChange(of: store.useSimulatedCamera) { newVal in
                        session.demoCameraModelKey = store.demoCameraModelKey
                        session.isSimulatedDemoMode = newVal
                    }

                if store.useSimulatedCamera {
                    HStack {
                        Text(L10n.tr("Модель демо-камеры", "Demo Model", lang: lang))
                            .font(.caption)
                            .foregroundStyle(.secondary)
                        Spacer()
                        Picker(L10n.tr("Модель демо-камеры", "Demo Model", lang: lang), selection: $store.demoCameraModelKey) {
                            ForEach(CameraCatalog.allProfiles) { profile in
                                Text("\(profile.displayName) · C1–C\(profile.defaultMaxSlots)")
                                    .tag(profile.modelKey)
                            }
                        }
                        .labelsHidden()
                        .pickerStyle(.menu)
                    }
                    .onChange(of: store.demoCameraModelKey) { newModel in
                        session.demoCameraModelKey = newModel
                    }
                }
            }

            Divider()

            // Integrated Shutter Count row (matching Android ConnectionStatusCard)
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 6) {
                    Text(L10n.tr("Количество снимков", "Shutter Count", lang: lang))
                        .font(.caption.weight(.semibold))
                    Button {
                        showShutterHelp = true
                    } label: {
                        Image(systemName: "info.circle")
                            .font(.caption)
                            .foregroundStyle(GrainDeckColors.accent(colorScheme))
                    }
                    .buttonStyle(.borderless)
                    .accessibilityLabel(L10n.tr("Справка по счётчику кадров", "Shutter Count Help", lang: lang))

                    Spacer()

                    Text(store.shutterCount.map(String.init) ?? L10n.tr("Нет данных", "No data", lang: lang))
                        .font(.subheadline.monospaced().bold())
                        .foregroundStyle(store.shutterCount != nil ? GrainDeckColors.accent(colorScheme) : .secondary)
                }

                HStack(spacing: 8) {
                    if let date = store.shutterCountUpdatedAt {
                        Text(date.formatted(date: .abbreviated, time: .shortened))
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                    Button(L10n.tr("С камеры", "From Camera", lang: lang)) {
                        shutterError = nil
                        shutterInfoNote = nil
                        Task {
                            let res = await session.readShutterCountFromCamera(lang: lang)
                            if let count = res.count {
                                store.shutterCount = count
                                store.shutterCountUpdatedAt = Date()
                                shutterInfoNote = res.message
                            } else {
                                shutterError = res.message
                            }
                        }
                    }
                    .font(.caption2.weight(.medium))
                    .buttonStyle(.bordered)
                    .disabled(session.isBusy || session.discoveredCameraName == nil)

                    Button(L10n.tr("Из JPEG/RAF", "JPEG/RAF", lang: lang)) {
                        shutterInfoNote = nil
                        showShutterImporter = true
                    }
                    .font(.caption2.weight(.medium))
                    .buttonStyle(.bordered)
                }

                if let shutterInfoNote {
                    Text(shutterInfoNote).font(.caption2).foregroundStyle(.green)
                }
                if let shutterError {
                    Text(shutterError).font(.caption2).foregroundStyle(.orange)
                }
            }

            if let err = session.lastErrorMessage {
                Label(err, systemImage: "exclamationmark.triangle.fill")
                    .font(.caption2.weight(.medium))
                    .foregroundStyle(.red)
                    .padding(8)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(Color.red.opacity(0.10))
                    .clipShape(RoundedRectangle(cornerRadius: 8))
            }
        }
        .padding(14)
        .background(GrainDeckColors.cardSurface(colorScheme))
        .clipShape(RoundedRectangle(cornerRadius: 14))
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1))
    }

    // MARK: - 2. Live Slots C1-C7 (Compact Android-style Horizontal SlotCards)

    private var slotsSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(L10n.fmt("Слоты камеры (C1–C%d)", "Camera Slots (C1–C%d)", lang: lang, session.maxDetectedSlots))
                .font(.subheadline.bold())
                .foregroundStyle(GrainDeckColors.accent(colorScheme))

            if store.detailedSlotsMode {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        if customPhoto != nil {
                            FilterChipButton(
                                title: L10n.tr("Моё фото", "Your Photo", lang: lang),
                                selected: useCustomSlotPreview
                            ) {
                                useCustomSlotPreview = true
                            }
                        }
                        FilterChipButton(
                            title: "\(L10n.tr("Авто", "Auto", lang: lang)) (\((slotPreviewVariant % 4) + 1)/4)",
                            selected: !useCustomSlotPreview && slotPreviewCategory == nil
                        ) {
                            useCustomSlotPreview = false
                            if slotPreviewCategory == nil {
                                slotPreviewVariant = (slotPreviewVariant + 1) % 4
                            } else {
                                slotPreviewCategory = nil
                            }
                        }
                        ForEach(RecipeCategory.allCases) { cat in
                            let isCatSelected = !useCustomSlotPreview && slotPreviewCategory == cat
                            let count = max(cat.galleryFiles.count, 1)
                            FilterChipButton(
                                title: isCatSelected ? "\(cat.title(lang: lang)) (\((slotPreviewVariant % count) + 1)/\(count))" : cat.title(lang: lang),
                                selected: isCatSelected
                            ) {
                                useCustomSlotPreview = false
                                if slotPreviewCategory == cat {
                                    slotPreviewVariant = (slotPreviewVariant + 1) % count
                                } else {
                                    slotPreviewCategory = cat
                                }
                            }
                        }
                    }
                }
            }

            let slotColumns = horizontalSizeClass == .regular
                ? [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)]
                : [GridItem(.flexible())]
            LazyVGrid(columns: slotColumns, spacing: 10) {
                ForEach(session.slots) { slot in
                    let isSelected = selectedSlot == slot.slot
                    let defaultScenes: [RecipeCategory] = [.street, .natureLandscape, .cityArchitecture, .portrait]
                    let activeCat = slotPreviewCategory ?? defaultScenes[(slot.slot - 1) % defaultScenes.count]
                    let files = activeCat.galleryFiles
                    let activeAsset = files[slotPreviewVariant % max(files.count, 1)]
                    HStack(spacing: 12) {
                        if store.detailedSlotsMode {
                            SlotCompactThumb(
                                slot: slot,
                                customPhoto: useCustomSlotPreview ? customPhoto : nil,
                                fallbackAsset: activeAsset,
                                thumbSize: store.previewCardSize.size,
                                isSelected: isSelected
                            )
                        }

                        VStack(alignment: .leading, spacing: 4) {
                            Text(slot.name.isEmpty ? "C\(slot.slot) (Unnamed)" : slot.name)
                                .font(.system(size: 13.5, weight: .bold))
                                .lineLimit(1)

                            Text("\(slot.simulation.shortName) · \(slot.settings.dynamicRange.label) · WB \(slot.settings.whiteBalance.label) (R:\(slot.settings.wbShiftR), B:\(slot.settings.wbShiftB)) · H:\(slot.settings.highlight, specifier: "%.1f") S:\(slot.settings.shadow, specifier: "%.1f")")
                                .font(.system(size: 10, design: .monospaced))
                                .foregroundStyle(.secondary)
                                .lineLimit(2)

                            HStack(spacing: 6) {
                                FilterChipButton(
                                    title: isSelected
                                        ? L10n.fmt("Выбран C%d", "Selected C%d", lang: lang, slot.slot)
                                        : L10n.fmt("Выбрать C%d", "Select C%d", lang: lang, slot.slot),
                                    selected: isSelected
                                ) {
                                    selectedSlot = slot.slot
                                }
                                Button(L10n.tr("В конструктор", "Edit", lang: lang)) {
                                    let rawBase = slot.name.trimmingCharacters(in: .whitespacesAndNewlines)
                                    let baseName = rawBase.isEmpty ? "Camera C\(slot.slot)" : rawBase
                                    let uniqueName = store.uniqueRecipeName(base: baseName)
                                    onCopySlotToEditor(slot.asEditableRecipe(uniqueName: uniqueName, lang: lang))
                                }
                                .font(.caption2.weight(.medium))
                                .buttonStyle(.bordered)
                            }
                        }
                    }
                    .padding(10)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(
                        isSelected
                            ? GrainDeckColors.accent(colorScheme).opacity(0.08)
                            : GrainDeckColors.cardSurface(colorScheme)
                    )
                    .clipShape(RoundedRectangle(cornerRadius: 14))
                    .overlay(
                        RoundedRectangle(cornerRadius: 14)
                            .stroke(
                                isSelected ? GrainDeckColors.accent(colorScheme) : GrainDeckColors.cardBorder(colorScheme),
                                lineWidth: isSelected ? 2 : 1
                            )
                    )
                    .contentShape(Rectangle())
                    .onTapGesture { selectedSlot = slot.slot }
                }
            }
        }
    }

    // MARK: - 3. Write to Slot Card

    private var writeToSlotCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text(L10n.fmt("Запись в слот C%d", "Write to Slot C%d", lang: lang, selectedSlot))
                    .font(.subheadline.bold())
                    .foregroundStyle(GrainDeckColors.accent(colorScheme))
                Spacer()
                Button(L10n.tr("Сменить рецепт", "Change Recipe", lang: lang)) {
                    showRecipePicker = true
                }
                .font(.caption.weight(.medium))
            }

            Text(activeRecipe.name)
                .font(.subheadline.bold())
            Text("\(activeRecipe.simulation.displayName) · \(activeRecipe.settings.dynamicRange.label)")
                .font(.caption)
                .foregroundStyle(.secondary)

            if session.discoveredCameraName != nil {
                let compatWarnings = RecipeCompatibilityAnalyzer.warnings(
                    for: activeRecipe,
                    on: session.detectedProfile,
                    lang: lang
                )
                if !compatWarnings.isEmpty {
                    VStack(alignment: .leading, spacing: 3) {
                        Label(
                            L10n.fmt(
                                "Ограничения для %@:",
                                "Limitations on %@:",
                                lang: lang,
                                session.detectedProfile.displayName
                            ),
                            systemImage: "exclamationmark.triangle.fill"
                        )
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(.orange)
                        Text(compatWarnings.joined(separator: " · "))
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                    .padding(8)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(Color.orange.opacity(0.10))
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                }
            }

            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text(L10n.tr("Название слота (латиница)", "Slot Name (ASCII)", lang: lang))
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                    Spacer()
                    Text("\(customSlotName.count)/\(session.detectedProfile.maxSlotNameLength)")
                        .font(.caption2.monospacedDigit())
                        .foregroundStyle(.secondary)
                }
                TextField("Recipe Name", text: $customSlotName)
                    .textFieldStyle(.roundedBorder)
                    .onChange(of: customSlotName) { newVal in
                        let clean = InputSanitizer.sanitizeSlotName(newVal, maxLength: session.detectedProfile.maxSlotNameLength)
                        if clean != newVal { customSlotName = clean }
                    }
            }

            Button {
                showConfirmWrite = true
            } label: {
                Label(L10n.fmt("Запись в слот C%d", "Write to Slot C%d", lang: lang, selectedSlot), systemImage: "arrow.up.doc.fill")
                    .font(.subheadline.bold())
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 6)
            }
            .buttonStyle(.borderedProminent)
            .disabled(session.isBusy || session.discoveredCameraName == nil)

            if let report = lastWriteReport {
                Label(
                    report.warnings.isEmpty
                        ? L10n.fmt("Слот C%d записан и верифицирован!", "Slot C%d written & verified!", lang: lang, report.slot)
                        : report.warnings.joined(separator: ", "),
                    systemImage: report.warnings.isEmpty ? "checkmark.seal.fill" : "exclamationmark.triangle.fill"
                )
                .font(.caption.weight(.semibold))
                .foregroundStyle(report.warnings.isEmpty ? .green : .orange)
            }
        }
        .padding(14)
        .background(GrainDeckColors.cardSurface(colorScheme))
        .clipShape(RoundedRectangle(cornerRadius: 14))
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1))
    }

    // MARK: - 4. Collapsible Cards

    private func collapsibleCard<Content: View>(
        title: String,
        icon: String,
        isExpanded: Binding<Bool>,
        @ViewBuilder content: () -> Content
    ) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Button {
                withAnimation(.easeInOut(duration: 0.15)) { isExpanded.wrappedValue.toggle() }
            } label: {
                HStack {
                    Image(systemName: icon)
                        .foregroundStyle(GrainDeckColors.accent(colorScheme))
                    Text(title)
                        .font(.subheadline.bold())
                        .foregroundStyle(.primary)
                    Spacer()
                    Image(systemName: isExpanded.wrappedValue ? "chevron.up" : "chevron.down")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }
            .buttonStyle(.plain)

            if isExpanded.wrappedValue {
                Divider()
                content()
            }
        }
        .padding(12)
        .background(GrainDeckColors.cardSurface(colorScheme))
        .clipShape(RoundedRectangle(cornerRadius: 12))
        .overlay(RoundedRectangle(cornerRadius: 12).stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1))
    }

    @ViewBuilder
    private var backupsContent: some View {
        if store.slotBackups.isEmpty {
            Text(L10n.tr("Бэкапы появятся автоматически при чтении или записи слотов.", "Backups are captured automatically when reading or writing slots.", lang: lang))
                .font(.caption).foregroundStyle(.secondary)
        } else {
            ForEach(store.slotBackups) { b in
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("C\(b.slot): \(b.slotName.isEmpty ? "(Unnamed)" : b.slotName)")
                            .font(.caption.bold())
                        Text("\(b.simulation.shortName) · \(b.savedAt.formatted(date: .abbreviated, time: .shortened))")
                            .font(.caption2).foregroundStyle(.secondary)
                    }
                    Spacer()
                    Button(L10n.tr("Вернуть", "Restore", lang: lang)) {
                        Task {
                            let report = await session.writeRecipe(b.asFilmRecipe(), customSlotName: b.slotName, toSlot: b.slot)
                            lastWriteReport = report
                            if report == nil {
                                writeErrorAlert = session.lastErrorMessage ?? L10n.fmt(
                                    "Не удалось восстановить бэкап в слот C%d.",
                                    "Could not restore backup to slot C%d.",
                                    lang: lang,
                                    b.slot
                                )
                            }
                        }
                    }
                    .font(.caption)
                    .buttonStyle(.bordered)
                    .disabled(session.isBusy || session.discoveredCameraName == nil)
                }
            }
        }
    }

    @ViewBuilder
    private var historyContent: some View {
        if store.transferHistory.isEmpty {
            Text(L10n.tr("Операций пока нет.", "No transfers yet.", lang: lang))
                .font(.caption).foregroundStyle(.secondary)
        } else {
            ForEach(store.transferHistory) { h in
                HStack {
                    Text("C\(h.slot) ← \(h.recipeName) (\(h.simulationName))")
                        .font(.caption)
                    Spacer()
                    Text(h.timestamp.formatted(date: .omitted, time: .shortened))
                        .font(.caption2).foregroundStyle(.secondary)
                }
            }
        }
    }

    private var diagnosticLogContent: some View {
        VStack(alignment: .leading, spacing: 6) {
            Button {
                UIPasteboard.general.string = session.exportDiagnosticLog()
                copiedBanner = true
            } label: {
                Label(copiedBanner ? L10n.tr("Скопировано", "Copied", lang: lang) : L10n.tr("Копировать лог", "Copy Log", lang: lang), systemImage: "doc.on.doc")
                    .font(.caption)
            }
            .buttonStyle(.bordered)

            ScrollView {
                LazyVStack(alignment: .leading, spacing: 3) {
                    ForEach(Array(session.logs.enumerated()), id: \.offset) { _, line in
                        Text(line)
                            .font(.system(.caption2, design: .monospaced))
                            .textSelection(.enabled)
                    }
                }
            }
            .frame(minHeight: 110, maxHeight: 200)
        }
    }

    private func syncCustomSlotName(from recipe: FilmRecipe) {
        let ascii = String(recipe.name.unicodeScalars.filter { $0.value >= 0x20 && $0.value <= 0x7E }.map(Character.init))
        customSlotName = String(ascii.prefix(session.detectedProfile.maxSlotNameLength))
    }
}

private struct SlotCompactThumb: View {
    let slot: CameraSlotState
    let customPhoto: UIImage?
    let fallbackAsset: String
    let thumbSize: CGSize
    let isSelected: Bool
    var splitBeforeAfter: Bool = true

    @Environment(\.colorScheme) private var colorScheme
    @State private var thumb: UIImage?

    var body: some View {
        ZStack {
            Group {
                if let thumb {
                    Image(uiImage: thumb)
                        .resizable()
                        .aspectRatio(contentMode: .fill)
                } else {
                    Rectangle().fill(GrainDeckColors.pillSurface(colorScheme))
                }
            }
            .frame(width: thumbSize.width, height: thumbSize.height)
            .overlay {
                if splitBeforeAfter {
                    Rectangle()
                        .fill(Color.white.opacity(0.85))
                        .frame(width: 1.5)
                        .shadow(color: .black.opacity(0.35), radius: 1)
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: 10))

            VStack {
                HStack {
                    Text("C\(slot.slot)")
                        .font(.system(size: 10, weight: .heavy))
                        .foregroundStyle(isSelected ? Color(hex: 0x100C08) : Color(hex: 0xFFCC80))
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(isSelected ? GrainDeckColors.accent(colorScheme) : Color.black.opacity(0.72))
                        .clipShape(RoundedRectangle(cornerRadius: 6))
                    Spacer()
                }
                Spacer()
                HStack {
                    Spacer()
                    Text(slot.simulation.shortName)
                        .font(.system(size: 8, weight: .bold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 5)
                        .padding(.vertical, 2)
                        .background(Color.black.opacity(0.68))
                        .clipShape(RoundedRectangle(cornerRadius: 5))
                }
            }
        }
        .frame(width: thumbSize.width, height: thumbSize.height)
        .task(id: "\(slot.slot)_\(slot.simulation.rawValue)_\(slot.settings.hashValue)_\(fallbackAsset)_\(splitBeforeAfter)_\(customPhoto.map { ObjectIdentifier($0).hashValue } ?? 0)") {
            let customId = customPhoto.map { ObjectIdentifier($0).hashValue } ?? 0
            let prefix = customPhoto != nil ? "slotcustom_\(customId)" : "slot_\(fallbackAsset)"
            let img = await PreviewImageLoader.shared.renderStyledThumbnailAsync(
                source: customPhoto,
                bundledAsset: customPhoto == nil ? fallbackAsset : nil,
                simulation: slot.simulation,
                settings: slot.settings,
                cacheKeyPrefix: prefix,
                splitBeforeAfter: splitBeforeAfter
            )
            guard !Task.isCancelled, let img else { return }
            thumb = img
        }
    }
}
