import SwiftUI

@main
struct FilmCraftApp: App {
    @StateObject private var ptpSession = ImageCapturePtpSession()

    var body: some Scene {
        WindowGroup {
            TabView {
                CameraPocView(session: ptpSession)
                    .tabItem {
                        Label("Camera USB", systemImage: "camera.on.rectangle")
                    }

                RecipeCatalogView()
                    .tabItem {
                        Label("Recipes", systemImage: "film.stack")
                    }

                LegalAboutView()
                    .tabItem {
                        Label("About", systemImage: "info.circle")
                    }
            }
        }
    }
}
