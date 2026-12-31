import SwiftUI
import UIKit

struct CameraPocView: View {
    @ObservedObject var session: ImageCapturePtpSession
    @State private var selectedSlot: Int = 4
    @State private var selectedRecipe: FilmRecipe = SampleRecipes.builtIn[0]
    @State private var copiedBanner = false
    @State private var showSupportedCameras = false

    var body: some View {
        NavigationStack {
            List {
                setupSection
                connectionSection
                actionsSection
                if !session.slots.isEmpty {
                    slotsSection
                }
                supportedCamerasSection
                diagnosticLogSection
            }
            .navigationTitle("Camera USB PoC")
            .onChange(of: session.maxDetectedSlots) { newMax in
                if newMax >= 1 {
                    selectedSlot = newMax
                }
            }
        }
    }

    private var setupSection: some View {
        Section("1. Camera Menu Setup") {
            VStack(alignment: .leading, spacing: 6) {
                Label(session.detectedProfile.usbMenuHint, systemImage: "1.circle.fill")
                Label("If your camera has a top Film Simulation / Custom dial, set it to C (or C1–C7)", systemImage: "2.circle.fill")
                Label("Connect iPad / iPhone and camera with a USB-C data cable", systemImage: "3.circle.fill")
            }
            .font(.footnote)
            .foregroundStyle(.secondary)
            .padding(.vertical, 4)
        }
    }

    private var connectionSection: some View {
        Section("2. Connection Status") {
            LabeledContent("Camera", value: session.discoveredCameraName ?? "Not detected")
            if let model = session.deviceModel {
                LabeledContent("Detected Profile", value: "\(session.detectedProfile.displayName) (\(model))")
                LabeledContent("Generation", value: session.detectedProfile.generation.rawValue)
            }
            if let fw = session.deviceFirmware {
                LabeledContent("Firmware", value: fw)
            }
            LabeledContent("Custom Slots", value: "C1–C\(session.maxDetectedSlots)")
            LabeledContent("PTP Commands") {
                Text(session.supportsPtpCommands ? "Supported" : "Unknown / No")
                    .foregroundStyle(session.supportsPtpCommands ? .green : .secondary)
                    .fontWeight(.medium)
            }
            LabeledContent("Session") {
                Text(session.isSessionOpen ? "Open" : "Closed")
                    .foregroundStyle(session.isSessionOpen ? .green : .secondary)
            }
            LabeledContent("USB Mode (0xD16E)", value: session.usbModeLabel)
            Text(session.lastStatusMessage)
                .font(.footnote)
                .foregroundStyle(.secondary)
        }
    }

    private var actionsSection: some View {
        Section("3. USB PTP Verification") {
            Button {
                session.startScanning()
            } label: {
                Label(session.isScanning ? "Rescan USB-C Devices" : "Scan for USB-C Camera", systemImage: "cable.connector")
            }
            .disabled(session.isBusy)

            Button {
                Task { await session.runSafeReadOnlyProbe() }
            } label: {
                Label("Read Slots C1–C\(session.maxDetectedSlots) (Safe Read-Only)", systemImage: "arrow.down.doc")
            }
            .disabled(session.isBusy || session.discoveredCameraName == nil)

            Picker("Target Slot", selection: $selectedSlot) {
                ForEach(1...max(session.maxDetectedSlots, 4), id: \.self) { slot in
                    Text("C\(slot)").tag(slot)
                }
            }

            Picker("Sample Recipe", selection: $selectedRecipe) {
                ForEach(SampleRecipes.builtIn) { recipe in
                    Text(recipe.name).tag(recipe)
                }
            }

            Button {
                Task { _ = await session.writeRecipe(selectedRecipe, toSlot: selectedSlot) }
            } label: {
                Label("Test Write to C\(selectedSlot) (Auto-Backup)", systemImage: "arrow.up.doc")
            }
            .disabled(session.isBusy || session.discoveredCameraName == nil)

            Button {
                Task { await session.restoreBackup(forSlot: selectedSlot) }
            } label: {
                Label("Restore C\(selectedSlot) Backup", systemImage: "arrow.uturn.backward")
            }
            .disabled(session.isBusy || session.slotBackups[selectedSlot] == nil)
        }
    }

    private var slotsSection: some View {
        Section("4. Live Camera Slots (C1–C\(session.maxDetectedSlots))") {
            ForEach(session.slots) { slot in
                VStack(alignment: .leading, spacing: 4) {
                    HStack {
                        Text(slot.slotLabel)
                            .font(.headline)
                            .foregroundStyle(Color.accentColor)
                        Text(slot.name.isEmpty ? "(Unnamed)" : slot.name)
                            .font(.headline)
                        Spacer()
                        Text(slot.simulation.displayName)
                            .font(.caption)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(Color.secondary.opacity(0.15))
                            .clipShape(Capsule())
                    }
                    Text("DR: \(slot.settings.dynamicRange.label) · WB: \(slot.settings.whiteBalance.label) (R:\(slot.settings.wbShiftR), B:\(slot.settings.wbShiftB)) · H:\(slot.settings.highlight, specifier: "%.1f") S:\(slot.settings.shadow, specifier: "%.1f") · Color:\(slot.settings.color) · Grain:\(slot.settings.grainEffect.label)")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                .padding(.vertical, 2)
            }
        }
    }

    private var supportedCamerasSection: some View {
        Section("Supported Cameras (28+ Models)") {
            DisclosureGroup("View Fujifilm X / GFX Compatibility", isExpanded: $showSupportedCameras) {
                ForEach(CameraCatalog.allProfiles) { profile in
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(profile.displayName)
                                .font(.subheadline)
                            Text(profile.generation.rawValue)
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                        }
                        Spacer()
                        Text("C1–C\(profile.defaultMaxSlots)")
                            .font(.caption)
                            .foregroundStyle(Color.accentColor)
                    }
                }
            }
        }
    }

    private var diagnosticLogSection: some View {
        Section("5. Diagnostic Log") {
            Button {
                UIPasteboard.general.string = session.exportDiagnosticLog()
                copiedBanner = true
            } label: {
                Label(copiedBanner ? "Copied Diagnostic Log" : "Copy Diagnostic Log", systemImage: "doc.on.doc")
            }

            if session.logs.isEmpty {
                Text("No log entries yet.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            } else {
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 4) {
                        ForEach(Array(session.logs.enumerated()), id: \.offset) { _, line in
                            Text(line)
                                .font(.system(.caption2, design: .monospaced))
                                .textSelection(.enabled)
                        }
                    }
                }
                .frame(minHeight: 160, maxHeight: 280)
            }
        }
    }
}
