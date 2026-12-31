import SwiftUI

struct LegalAboutView: View {
    var body: some View {
        NavigationStack {
            List {
                Section("About GrainDeck") {
                    LabeledContent("App", value: "GrainDeck — Film Simulation Recipes for Fujifilm X & GFX")
                    LabeledContent("Version", value: "0.1.0 (Stage 1 USB PTP PoC)")
                    LabeledContent("Privacy", value: "100% Offline · Zero Tracking")
                    Text("GrainDeck helps photographers create, preview, and organize custom film simulation recipes for Fujifilm X-Series and GFX cameras, and optionally transfer settings to compatible cameras over USB-C using Apple's ImageCaptureCore framework.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }

                Section("Trademark & Affiliation Disclaimer") {
                    Text("GrainDeck is an independent third-party utility and is not affiliated with, endorsed by, or sponsored by FUJIFILM Corporation. FUJIFILM, X-Series, GFX, X-M5, and film simulation names are registered trademarks of FUJIFILM Corporation.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            }
            .navigationTitle("About & Legal")
        }
    }
}
