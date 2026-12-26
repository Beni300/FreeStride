import SwiftUI

struct MapLayerMenu: View {
    @Binding var layer: MapLayer

    var body: some View {
        Menu {
            Picker("Map Type", selection: $layer) {
                ForEach(MapLayer.allCases, id: \.self) { layer in
                    Label(layer.title, systemImage: layer.icon).tag(layer)
                }
            }
        } label: {
            MapButtonIcon(name: "square.3.stack.3d")
        }
        .accessibilityLabel("Map Type")
        .accessibilityValue(Text(layer.title))
        .accessibilityShowsLargeContentViewer { Label("Map Type", systemImage: "square.3.stack.3d") }
    }
}

/// Does not grow with the text size, so that the map stays visible. Holding it shows it large instead.
struct MapButtonIcon: View {
    let name: String
    var isSelected = false

    var body: some View {
        Image(systemName: name)
            .font(.system(size: 20))
            .foregroundStyle(Color.primary)
            .frame(width: 44, height: 44)
            .glass(.circle, isSelected ? .selected : .control)
            .contentShape(.circle)
    }
}

struct MapAttribution: View {
    let text: LocalizedStringKey

    var body: some View {
        Text(text)
            .font(.caption2)
            .padding(.horizontal, 8)
            .padding(.vertical, 4)
            .glass(.rect(cornerRadius: Theme.current.radii.small))
            // Names and signs in Latin script, in every language
            .environment(\.layoutDirection, .leftToRight)
            // Larger text would cover the route
            .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
    }
}
