import SwiftUI

struct RecipeCatalogView: View {
    var body: some View {
        NavigationStack {
            List(SampleRecipes.builtIn) { recipe in
                NavigationLink {
                    RecipeDetailSheetView(recipe: recipe)
                } label: {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(recipe.name)
                            .font(.headline)
                        Text(recipe.simulation.displayName)
                            .font(.subheadline)
                            .foregroundStyle(Color.accentColor)
                        Text(recipe.description)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .lineLimit(2)
                    }
                    .padding(.vertical, 4)
                }
            }
            .navigationTitle("Recipes")
        }
    }
}

private struct RecipeDetailSheetView: View {
    let recipe: FilmRecipe

    var body: some View {
        List {
            Section("Profile") {
                LabeledContent("Film Simulation", value: recipe.simulation.displayName)
                LabeledContent("Dynamic Range", value: recipe.settings.dynamicRange.label)
                LabeledContent("D-Range Priority", value: recipe.settings.dRangePriority.label)
                LabeledContent("White Balance", value: recipe.settings.whiteBalance.label)
                LabeledContent("WB Shift", value: "R \(recipe.settings.wbShiftR >= 0 ? "+" : "")\(recipe.settings.wbShiftR), B \(recipe.settings.wbShiftB >= 0 ? "+" : "")\(recipe.settings.wbShiftB)")
            }

            Section("Tone & Color") {
                LabeledContent("Highlight Tone", value: String(format: "%.1f", recipe.settings.highlight))
                LabeledContent("Shadow Tone", value: String(format: "%.1f", recipe.settings.shadow))
                LabeledContent("Color", value: "\(recipe.settings.color)")
                LabeledContent("Sharpness", value: "\(recipe.settings.sharpness)")
                LabeledContent("High ISO NR", value: "\(recipe.settings.highIsoNR)")
                LabeledContent("Clarity", value: "\(recipe.settings.clarity)")
            }

            Section("Texture & Chrome") {
                LabeledContent("Grain Effect", value: recipe.settings.grainEffect.label)
                LabeledContent("Color Chrome Effect", value: recipe.settings.colorChromeEffect.label)
                LabeledContent("Color Chrome FX Blue", value: recipe.settings.colorChromeFxBlue.label)
            }
        }
        .navigationTitle(recipe.name)
    }
}
