import SwiftUI

/// The map with its buttons.
// TODO(ios-port): the live figures, the sports and the buttons that record, in the next batch.
struct RecordView: View {
    @Bindable var preferences: Preferences
    @State private var isFollowing = true
    @State private var isVisible = false

    var body: some View {
        ZStack {
            RouteMapView(layer: preferences.mapLayer, showsLocation: isVisible, isFollowing: $isFollowing)
                .ignoresSafeArea()
            VStack {
                HStack {
                    Spacer()
                    VStack(spacing: 12) {
                        layerMenu
                        followButton
                    }
                }
                Spacer()
                HStack {
                    attribution
                    Spacer()
                }
            }
            .padding()
        }
        .toolbar(.hidden, for: .navigationBar)
        // The view stays alive while another tab is shown
        .onAppear { isVisible = true }
        .onDisappear { isVisible = false }
    }

    // The sentences without a key are only in English so far (porting plan, open question 16)
    private var layerMenu: some View {
        Menu {
            Picker("Map Type", selection: $preferences.mapLayer) {
                ForEach(MapLayer.allCases, id: \.self) { layer in
                    Label(layer.title, systemImage: layer.icon).tag(layer)
                }
            }
        } label: {
            MapButtonIcon(name: "square.3.stack.3d")
        }
        .accessibilityLabel("Map Type")
        .accessibilityValue(Text(preferences.mapLayer.title))
        .accessibilityShowsLargeContentViewer { Label("Map Type", systemImage: "square.3.stack.3d") }
    }

    private var followButton: some View {
        Button { isFollowing = true } label: {
            MapButtonIcon(name: isFollowing ? "location.fill" : "location")
        }
        .accessibilityLabel("Show My Location")
        .accessibilityShowsLargeContentViewer { Label("Show My Location", systemImage: "location") }
    }

    private var attribution: some View {
        Text(preferences.mapLayer.attribution)
            .font(.caption2)
            .padding(.horizontal, 8)
            .padding(.vertical, 4)
            .background(.regularMaterial, in: .rect(cornerRadius: Theme.current.radii.small))
            // Names and signs in Latin script, in every language
            .environment(\.layoutDirection, .leftToRight)
    }
}

/// Does not grow with the text size, so that the map stays visible. Holding it shows it large instead.
private struct MapButtonIcon: View {
    let name: String

    var body: some View {
        Image(systemName: name)
            .font(.system(size: 20))
            .foregroundStyle(Color.primary)
            .frame(width: 44, height: 44)
            .background(.regularMaterial, in: .circle)
            .contentShape(.circle)
    }
}
