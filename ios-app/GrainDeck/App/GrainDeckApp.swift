import SwiftUI
import UIKit

enum MainTab: Hashable {
    case recipes
    case editor
    case myRecipes
    case camera
    case settings
}

final class GrainDeckAppDelegate: NSObject, UIApplicationDelegate {
    static var lockedOrientationMask: UIInterfaceOrientationMask?

    func application(
        _ application: UIApplication,
        supportedInterfaceOrientationsFor window: UIWindow?
    ) -> UIInterfaceOrientationMask {
        if let locked = Self.lockedOrientationMask {
            return locked
        }
        return UIDevice.current.userInterfaceIdiom == .pad ? .all : .allButUpsideDown
    }
}

@MainActor
enum OrientationLockManager {
    static func currentInterfaceOrientationMask() -> UIInterfaceOrientationMask {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let activeScene = scenes.first(where: { $0.activationState == .foregroundActive }) ?? scenes.first
        switch activeScene?.interfaceOrientation {
        case .portrait:
            return .portrait
        case .portraitUpsideDown:
            return UIDevice.current.userInterfaceIdiom == .pad ? .portraitUpsideDown : .portrait
        case .landscapeLeft:
            return .landscapeLeft
        case .landscapeRight:
            return .landscapeRight
        default:
            return .portrait
        }
    }

    static func apply(locked: Bool, savedMaskRaw: UInt) {
        let defaultMask: UIInterfaceOrientationMask = UIDevice.current.userInterfaceIdiom == .pad ? .all : .allButUpsideDown
        let targetMask: UIInterfaceOrientationMask
        if locked {
            if savedMaskRaw != 0 {
                targetMask = UIInterfaceOrientationMask(rawValue: savedMaskRaw)
            } else {
                targetMask = currentInterfaceOrientationMask()
            }
            GrainDeckAppDelegate.lockedOrientationMask = targetMask
        } else {
            GrainDeckAppDelegate.lockedOrientationMask = nil
            targetMask = defaultMask
        }

        for scene in UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }) {
            scene.requestGeometryUpdate(.iOS(interfaceOrientations: targetMask)) { _ in }
            for window in scene.windows {
                window.rootViewController?.setNeedsUpdateOfSupportedInterfaceOrientations()
            }
        }
    }

    static func label(for maskRaw: UInt, lang: AppLanguage) -> String {
        let mask = UIInterfaceOrientationMask(rawValue: maskRaw)
        if mask == .landscapeLeft || mask == .landscapeRight || mask == .landscape {
            return L10n.tr("Альбомная", "Landscape", lang: lang)
        }
        return L10n.tr("Портретная", "Portrait", lang: lang)
    }
}

@main
struct GrainDeckApp: App {
    @UIApplicationDelegateAdaptor(GrainDeckAppDelegate.self) private var appDelegate
    @StateObject private var store = RecipeStore()
    @StateObject private var ptpSession = ImageCapturePtpSession()

    @State private var selectedTab: MainTab = .recipes
    @State private var editorRecipe: FilmRecipe?
    @State private var transferRecipe: FilmRecipe?
    @State private var sharedCustomPhoto: UIImage?
    @State private var showOnboarding = false
    @Environment(\.colorScheme) private var systemColorScheme

    init() {
        PreviewImageLoader.shared.clearCache()
        FujiMetalEngine.shared?.clearTextureCache()
        URLCache.shared.removeAllCachedResponses()

        #if DEBUG
        let args = ProcessInfo.processInfo.arguments
        if let tabArg = args.first(where: { $0.hasPrefix("--start-tab=") }) {
            let val = String(tabArg.dropFirst("--start-tab=".count))
            switch val {
            case "recipes": _selectedTab = State(initialValue: .recipes)
            case "editor": _selectedTab = State(initialValue: .editor)
            case "myRecipes": _selectedTab = State(initialValue: .myRecipes)
            case "camera": _selectedTab = State(initialValue: .camera)
            case "settings": _selectedTab = State(initialValue: .settings)
            default: break
            }
        }
        #endif
    }

    var body: some Scene {
        WindowGroup {
            TabView(selection: $selectedTab) {
                RecipeLibraryView(
                    store: store,
                    onlyUserRecipes: false,
                    customPhoto: $sharedCustomPhoto,
                    onOpenInEditor: { recipe in
                        editorRecipe = recipe
                        selectedTab = .editor
                    },
                    onTransferToCamera: { recipe in
                        transferRecipe = recipe
                        selectedTab = .camera
                    }
                )
                .frostedBottomBarBackdrop()
                .toolbarBackground(.ultraThinMaterial, for: .tabBar)
                .tabItem {
                    Label(L10n.tr("Рецепты", "Recipes", lang: store.language), systemImage: "film.stack")
                }
                .tag(MainTab.recipes)

                RecipeEditorView(
                    store: store,
                    editingRecipe: $editorRecipe,
                    customPhoto: $sharedCustomPhoto,
                    onTransferToCamera: { recipe in
                        transferRecipe = recipe
                        selectedTab = .camera
                    }
                )
                .frostedBottomBarBackdrop()
                .toolbarBackground(.ultraThinMaterial, for: .tabBar)
                .tabItem {
                    Label(L10n.tr("Конструктор", "Constructor", lang: store.language), systemImage: "slider.horizontal.3")
                }
                .tag(MainTab.editor)

                RecipeLibraryView(
                    store: store,
                    onlyUserRecipes: true,
                    customPhoto: $sharedCustomPhoto,
                    onOpenInEditor: { recipe in
                        editorRecipe = recipe
                        selectedTab = .editor
                    },
                    onTransferToCamera: { recipe in
                        transferRecipe = recipe
                        selectedTab = .camera
                    }
                )
                .frostedBottomBarBackdrop()
                .toolbarBackground(.ultraThinMaterial, for: .tabBar)
                .tabItem {
                    Label(L10n.tr("Мои рецепты", "My Recipes", lang: store.language), systemImage: "bookmark.fill")
                }
                .tag(MainTab.myRecipes)

                CameraTransferView(
                    session: ptpSession,
                    store: store,
                    selectedRecipeForTransfer: $transferRecipe,
                    customPhoto: $sharedCustomPhoto,
                    onCopySlotToEditor: { recipe in
                        editorRecipe = recipe
                        selectedTab = .editor
                    }
                )
                .frostedBottomBarBackdrop()
                .toolbarBackground(.ultraThinMaterial, for: .tabBar)
                .tabItem {
                    Label(L10n.tr("Камера", "Camera", lang: store.language), systemImage: "camera.on.rectangle")
                }
                .tag(MainTab.camera)

                SettingsView(
                    store: store,
                    session: ptpSession,
                    onShowOnboarding: { showOnboarding = true }
                )
                .frostedBottomBarBackdrop()
                .toolbarBackground(.ultraThinMaterial, for: .tabBar)
                .tabItem {
                    Label(L10n.tr("Настройки", "Settings", lang: store.language), systemImage: "gearshape")
                }
                .tag(MainTab.settings)
            }
            .preferredColorScheme(store.themeMode.colorScheme)
            .tint(GrainDeckColors.accent(store.themeMode.colorScheme ?? systemColorScheme))
            .environment(\.locale, store.language.locale)
            .onAppear {
                let args = ProcessInfo.processInfo.arguments
                #if DEBUG
                if let tabArg = args.first(where: { $0.hasPrefix("--start-tab=") }) {
                    let val = String(tabArg.dropFirst("--start-tab=".count))
                    switch val {
                    case "recipes": selectedTab = .recipes
                    case "editor": selectedTab = .editor
                    case "myRecipes": selectedTab = .myRecipes
                    case "camera": selectedTab = .camera
                    case "settings": selectedTab = .settings
                    default: break
                    }
                }
                if args.contains("--demo-camera") {
                    store.demoCameraModelKey = "X-T5"
                    store.useSimulatedCamera = true
                } else if args.contains("--demo-camera-xm5") {
                    store.demoCameraModelKey = "X-M5"
                    store.useSimulatedCamera = true
                }
                #endif

                ptpSession.demoCameraModelKey = store.demoCameraModelKey
                ptpSession.isSimulatedDemoMode = store.useSimulatedCamera
                OrientationLockManager.apply(locked: store.isOrientationLocked, savedMaskRaw: store.lockedOrientationMaskRaw)
                ptpSession.onSlotBackupCaptured = { slotState in
                    store.saveSlotBackup(slotState)
                }
                ptpSession.onTransferRecorded = { slot, name, sim, warnings in
                    store.recordTransfer(slot: slot, recipeName: name, simulation: sim, warnings: warnings)
                }
                persistConnectedCameraIfPhysical()
                #if DEBUG
                if args.contains("--show-onboarding") {
                    showOnboarding = true
                    return
                }
                #endif
                if !store.hasSeenOnboarding &&
                    !args.contains("--skip-onboarding") &&
                    !args.contains("--autotest-readonly") &&
                    !args.contains("--autotest-write-c4") {
                    showOnboarding = true
                }
            }
            .sheet(isPresented: $showOnboarding) {
                OnboardingView(lang: store.language) {
                    store.hasSeenOnboarding = true
                    showOnboarding = false
                }
            }
            .onChange(of: ptpSession.isPhysicalCameraConnected) { connected in
                if connected && store.useSimulatedCamera {
                    store.useSimulatedCamera = false
                }
                persistConnectedCameraIfPhysical()
            }
            .onChange(of: ptpSession.deviceModel) { _ in
                persistConnectedCameraIfPhysical()
            }
            .onChange(of: ptpSession.deviceFirmware) { _ in
                persistConnectedCameraIfPhysical()
            }
            #if DEBUG
            .task {
                await runDebugAutotestIfRequested()
            }
            #endif
        }
    }

    private func persistConnectedCameraIfPhysical() {
        guard ptpSession.isPhysicalCameraConnected else { return }
        let rawModel = ptpSession.deviceModel?.trimmingCharacters(in: .whitespacesAndNewlines)
        let profileName = ptpSession.detectedProfile.displayName
        let resolvedModel = (rawModel?.isEmpty == false ? rawModel : nil)
            ?? (profileName != "Generic Fujifilm" ? profileName : ptpSession.discoveredCameraName)
        if let resolvedModel, !resolvedModel.isEmpty {
            store.recordConnectedCamera(model: resolvedModel, firmware: ptpSession.deviceFirmware)
        }
    }

    #if DEBUG
    @MainActor
    private func runDebugAutotestIfRequested() async {
        let args = ProcessInfo.processInfo.arguments
        let runReadOnly = args.contains("--autotest-readonly")
        let runWriteC4 = args.contains("--autotest-write-c4")
        let runFullCamera = args.contains("--autotest-full-camera")
        guard runReadOnly || runWriteC4 || runFullCamera else { return }

        print("[GrainDeck] === AUTOTEST START (readonly=\(runReadOnly), writeC4=\(runWriteC4), fullCamera=\(runFullCamera)) ===")
        fflush(stdout)
        ptpSession.isSimulatedDemoMode = false
        ptpSession.startScanning()

        for _ in 0..<60 {
            if ptpSession.isPhysicalCameraConnected { break }
            try? await Task.sleep(nanoseconds: 250_000_000)
        }

        if !ptpSession.isPhysicalCameraConnected {
            print("[GrainDeck] AUTOTEST: No physical camera discovered after 15s.")
            print(ptpSession.exportDiagnosticLog())
            print("[GrainDeck] === AUTOTEST_DONE ===")
            fflush(stdout)
            return
        }

        for _ in 0..<40 {
            if !ptpSession.isBusy && !ptpSession.slots.isEmpty { break }
            try? await Task.sleep(nanoseconds: 250_000_000)
        }
        if ptpSession.slots.isEmpty && !ptpSession.isBusy {
            await ptpSession.runSafeReadOnlyProbe()
        }

        let shutterRes = await ptpSession.readShutterCountFromCamera(lang: .en)
        print("[GrainDeck] AUTOTEST SHUTTER: count=\(shutterRes.count.map(String.init) ?? "nil") msg='\(shutterRes.message)'")

        for slot in ptpSession.slots {
            let s = slot.settings
            print("[GrainDeck] SLOT \(slot.slotLabel): name='\(slot.name)' sim=\(slot.simulation.displayName) DR=\(s.dynamicRange.label) DRP=\(s.dRangePriority.label) WB=\(s.whiteBalance.label)(\(s.wbColorTemp)K R:\(s.wbShiftR) B:\(s.wbShiftB)) H:\(s.highlight) S:\(s.shadow) Color:\(s.color) Sharp:\(s.sharpness) NR:\(s.highIsoNR) Clarity:\(s.clarity) Grain:\(s.grainEffect.label) CC:\(s.colorChromeEffect.label) CCB:\(s.colorChromeFxBlue.label) MonoWC:\(s.monoWC) MonoMG:\(s.monoMG)")
        }

        if runFullCamera {
            let targetSlot = min(4, max(ptpSession.maxDetectedSlots, 1))
            if let originalSlot = ptpSession.slots.first(where: { $0.slot == targetSlot }) {
                var allPassed = true

                // 1. Write color recipe
                let colorRecipe = store.bundledRecipes.first(where: { !$0.simulation.isMonochrome }) ?? SampleRecipes.builtIn[0]
                print("[GrainDeck] AUTOTEST_1_WRITE: Writing '\(colorRecipe.name)' [\(colorRecipe.simulation.displayName)] to C\(targetSlot)...")
                if let r1 = await ptpSession.writeRecipe(colorRecipe, toSlot: targetSlot),
                   let v1 = r1.verifiedState {
                    let diffs1 = PtpWireCodec.isSemanticallyEqual(expected: colorRecipe, actual: v1, profile: ptpSession.detectedProfile)
                    print("[GrainDeck] AUTOTEST_1_RESULT: name='\(v1.name)' sim=\(v1.simulation.displayName) warnings=\(r1.warnings) diffs=\(diffs1)")
                    if !diffs1.isEmpty { allPassed = false }
                } else {
                    print("[GrainDeck] AUTOTEST_1_FAIL: write returned nil (\(ptpSession.lastErrorMessage ?? "unknown"))")
                    allPassed = false
                }

                // 2. Overwrite with monochrome + toning recipe
                let monoRecipe = FilmRecipe(
                    id: "autotest-mono",
                    name: "Autotest Acros R",
                    description: "Autotest mono overwrite",
                    category: RecipeCategory.blackAndWhite.rawValue,
                    simulation: .acrosR,
                    settings: RecipeSettings(
                        dynamicRange: .dr200,
                        whiteBalance: .auto,
                        wbShiftR: 1,
                        wbShiftB: -1,
                        highlight: 1.5,
                        shadow: 2.0,
                        sharpness: 1,
                        highIsoNR: -2,
                        clarity: 2,
                        grainEffect: .weakSmall,
                        monoWC: 6,
                        monoMG: -4
                    ),
                    previewAsset: "black-and-white-01.jpg",
                    isUserCreated: true
                )
                print("[GrainDeck] AUTOTEST_2_OVERWRITE: Overwriting C\(targetSlot) with '\(monoRecipe.name)' [ACROS_R WC:6 MG:-4]...")
                if let r2 = await ptpSession.writeRecipe(monoRecipe, toSlot: targetSlot),
                   let v2 = r2.verifiedState {
                    let diffs2 = PtpWireCodec.isSemanticallyEqual(expected: monoRecipe, actual: v2, profile: ptpSession.detectedProfile)
                    print("[GrainDeck] AUTOTEST_2_RESULT: name='\(v2.name)' sim=\(v2.simulation.displayName) MonoWC=\(v2.settings.monoWC) MonoMG=\(v2.settings.monoMG) H=\(v2.settings.highlight) S=\(v2.settings.shadow) warnings=\(r2.warnings) diffs=\(diffs2)")
                    if !diffs2.isEmpty || v2.settings.monoWC != 6 || v2.settings.monoMG != -4 { allPassed = false }
                } else {
                    print("[GrainDeck] AUTOTEST_2_FAIL: overwrite returned nil (\(ptpSession.lastErrorMessage ?? "unknown"))")
                    allPassed = false
                }

                // 3. Camera slot as base recipe -> edit -> save -> write back -> cleanup
                if let liveSlot = ptpSession.slots.first(where: { $0.slot == targetSlot }) {
                    let derivedName = store.uniqueRecipeName(base: "C\(targetSlot) Derived")
                    var derived = liveSlot.asEditableRecipe(uniqueName: derivedName, lang: .en)
                    derived.settings.highlight = -1.0
                    derived.settings.clarity = -2
                    let savedDerived = store.saveUserRecipe(derived)
                    let foundInUser = store.userRecipes.contains(where: { $0.id == savedDerived.id })
                    print("[GrainDeck] AUTOTEST_3_CAM_BASE: saved id=\(savedDerived.id) name='\(savedDerived.name)' inUserRecipes=\(foundInUser)")
                    if !foundInUser || savedDerived.id.hasPrefix("backup-") { allPassed = false }

                    if let r3 = await ptpSession.writeRecipe(savedDerived, toSlot: targetSlot),
                       let v3 = r3.verifiedState {
                        print("[GrainDeck] AUTOTEST_3_RESULT: name='\(v3.name)' H=\(v3.settings.highlight) Clarity=\(v3.settings.clarity) warnings=\(r3.warnings)")
                        if abs(v3.settings.highlight - (-1.0)) > 0.1 || v3.settings.clarity != -2 { allPassed = false }
                    } else {
                        print("[GrainDeck] AUTOTEST_3_FAIL: write derived returned nil")
                        allPassed = false
                    }
                    store.deleteRecipes(ids: [savedDerived.id])
                    if let del = store.deletedRecipes.first(where: { $0.recipe.id == savedDerived.id }) {
                        store.permanentlyDeleteRecipe(del)
                    }
                } else {
                    print("[GrainDeck] AUTOTEST_3_FAIL: missing live slot C\(targetSlot)")
                    allPassed = false
                }

                // 4. Rollback / Restore original slot
                print("[GrainDeck] AUTOTEST_4_ROLLBACK: Restoring C\(targetSlot) to '\(originalSlot.name)' [\(originalSlot.simulation.displayName)]...")
                _ = await ptpSession.restoreBackup(forSlot: targetSlot)
                if let restored = ptpSession.slots.first(where: { $0.slot == targetSlot }) {
                    let sameName = restored.name == originalSlot.name
                    let sameSim = restored.simulation == originalSlot.simulation
                    let sameSettings = restored.settings == originalSlot.settings
                    print("[GrainDeck] AUTOTEST_4_RESULT: name='\(restored.name)' sim=\(restored.simulation.displayName) sameName=\(sameName) sameSim=\(sameSim) sameSettings=\(sameSettings)")
                    if !sameName || !sameSim || !sameSettings { allPassed = false }
                } else {
                    print("[GrainDeck] AUTOTEST_4_FAIL: restored slot missing")
                    allPassed = false
                }

                print("[GrainDeck] AUTOTEST_SUMMARY: \(allPassed ? "PASS" : "FAIL")")
            } else {
                print("[GrainDeck] AUTOTEST_SUMMARY: FAIL (no slot C\(targetSlot) read)")
            }
        } else if runWriteC4, let testRecipe = SampleRecipes.builtIn.first {
            let targetSlot = min(4, max(ptpSession.maxDetectedSlots, 1))
            print("[GrainDeck] AUTOTEST: Testing write of '\(testRecipe.name)' to C\(targetSlot)...")
            if let report = await ptpSession.writeRecipe(testRecipe, toSlot: targetSlot) {
                print("[GrainDeck] AUTOTEST: Write report slot=C\(report.slot) warnings=\(report.warnings) verifiedName='\(report.verifiedState?.name ?? "nil")' verifiedSim=\(report.verifiedState?.simulation.displayName ?? "nil")")
            }
            print("[GrainDeck] AUTOTEST: Restoring backup for C\(targetSlot)...")
            await ptpSession.restoreBackup(forSlot: targetSlot)
            if let restored = ptpSession.slots.first(where: { $0.slot == targetSlot }) {
                print("[GrainDeck] AUTOTEST: Restored C\(targetSlot) name='\(restored.name)' sim=\(restored.simulation.displayName)")
            }
        }

        print("[GrainDeck] --- DIAGNOSTIC SUMMARY ---")
        print(ptpSession.exportDiagnosticLog())
        print("[GrainDeck] === AUTOTEST_DONE ===")
        fflush(stdout)
        if args.contains("--autotest-exit") {
            exit(0)
        }
    }
    #endif
}
