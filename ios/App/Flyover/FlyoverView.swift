import FreeStrideCore
import Observation
import SwiftUI

/// Where the flyover is. The map advances it with every frame.
@MainActor
@Observable
final class FlyoverPlayer: Identifiable {
    let path: FlyoverPath
    /// 0...1
    private(set) var progress = 0.0
    private(set) var isPlaying = false
    /// True once the map around the start is loaded.
    var isReady = false
    var speed = 1.0
    /// Circles around the whole route instead of following it.
    var isOrbiting = false
    /// The flyover waits while the user holds the slider.
    var isScrubbing = false

    init(path: FlyoverPath) {
        self.path = path
    }

    /// Starts again after the end.
    func play() {
        if progress >= 1 { progress = 0 }
        isPlaying = true
    }

    func pause() {
        isPlaying = false
    }

    func seek(to progress: Double) {
        self.progress = min(max(progress, 0), 1)
    }

    func advance(seconds: Double) {
        guard isPlaying, !isScrubbing else { return }
        seek(to: progress + seconds * speed / FlyoverPath.duration)
        if progress >= 1 { isPlaying = false }
    }
}

/// Replays a workout with a moving 3D camera. Always dark, because the map is.
/// shortcut: hills are flat, because MapLibre Native has no 3D terrain. For hills, show Android's `flyover.html`
/// in a web view.
struct FlyoverView: View {
    @Bindable var player: FlyoverPlayer
    let title: String
    let useMiles: Bool

    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reducesMotion
    @State private var isTerrain = false
    @State private var showsBuildings = true

    var body: some View {
        ZStack {
            FlyoverMapView(player: player, layer: isTerrain ? .terrain : .satellite, showsBuildings: showsBuildings)
                .ignoresSafeArea()
                .accessibilityHidden(true)
            if !player.isReady {
                ProgressView().controlSize(.large)
            }
            VStack(spacing: 12) {
                header
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 8) { toggles }
                    VStack(alignment: .leading, spacing: 8) { toggles }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                Spacer(minLength: 0)
                VStack(alignment: .trailing, spacing: 4) {
                    if isTerrain {
                        MapAttribution(text: MapLayer.terrain.attribution)
                    }
                    MapAttribution(text: "attribution_flyover")
                }
                .frame(maxWidth: .infinity, alignment: .trailing)
                FlyoverControls(player: player, useMiles: useMiles)
            }
            .padding()
        }
        .background(Theme.current.brand.obsidian.color)
        .environment(\.colorScheme, .dark)
        // Larger text would leave no room for the map
        .dynamicTypeSize(...DynamicTypeSize.accessibility1)
        .statusBarHidden()
        .onChange(of: player.isReady) {
            if !reducesMotion { player.play() }
        }
        .task {
            // Without a network the map never gets ready, but the route can still be shown
            guard (try? await Task.sleep(for: .seconds(6))) != nil else { return }
            player.isReady = true
        }
    }

    private var header: some View {
        HStack(spacing: 12) {
            Button { dismiss() } label: {
                MapButtonIcon(name: "xmark")
            }
            .accessibilityLabel("action_back")
            VStack(alignment: .leading) {
                Text(verbatim: title).font(.headline).lineLimit(1)
                Text("flyover_title").font(.caption).foregroundStyle(Theme.current.brand.voltLime.color)
            }
            .padding(.horizontal, 16)
            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
            .background(.regularMaterial, in: .capsule)
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(.isHeader)
        }
    }

    @ViewBuilder
    private var toggles: some View {
        Toggle("flyover_terrain", isOn: $isTerrain).toggleStyle(PillToggleStyle())
        Toggle("flyover_orbit", isOn: $player.isOrbiting).toggleStyle(PillToggleStyle())
        Toggle("flyover_buildings", isOn: $showsBuildings).toggleStyle(PillToggleStyle())
    }
}

/// Apart from the rest, because it changes with every frame.
private struct FlyoverControls: View {
    @Bindable var player: FlyoverPlayer
    let useMiles: Bool

    var body: some View {
        let sample = player.path.sample(at: player.progress)
        VStack(spacing: 12) {
            HStack(alignment: .top, spacing: 8) {
                Metric(
                    title: "label_distance",
                    value: WorkoutFormat.distance(meters: sample.distanceMeters, useMiles: useMiles), font: .headline
                )
                Metric(
                    title: "label_elevation",
                    value: WorkoutFormat.elevation(meters: sample.altitude, useMiles: useMiles), font: .headline
                )
                Metric(
                    title: "Speed", value: WorkoutFormat.speed(metersPerSecond: sample.speedMps, useMiles: useMiles),
                    font: .headline
                )
            }
            Slider(value: progress, in: 0...1) {
                Text("Playback Position")
            } onEditingChanged: { isEditing in
                player.isScrubbing = isEditing
            }
            .tint(Theme.current.brand.voltLime.color)
            HStack(spacing: 12) {
                Button {
                    if player.isPlaying { player.pause() } else { player.play() }
                } label: {
                    Label(playTitle, systemImage: player.isPlaying ? "pause.fill" : "play.fill")
                        .lineLimit(1)
                        .minimumScaleFactor(0.6)
                }
                .buttonStyle(ProminentButtonStyle())
                Picker("Playback Speed", selection: $player.speed) {
                    Text(verbatim: "1×").tag(1.0)
                    Text(verbatim: "2×").tag(2.0)
                    Text(verbatim: "4×").tag(4.0)
                }
                .pickerStyle(.segmented)
            }
        }
        .padding()
        .background(.regularMaterial, in: .rect(cornerRadius: Theme.current.radii.large))
    }

    private var progress: Binding<Double> {
        Binding(get: { player.progress }, set: { player.seek(to: $0) })
    }

    private var playTitle: LocalizedStringKey {
        player.isPlaying ? "flyover_pause" : "flyover_play"
    }
}

private struct PillToggleStyle: ToggleStyle {
    func makeBody(configuration: Configuration) -> some View {
        Button { configuration.isOn.toggle() } label: {
            configuration.label
                .font(.subheadline.weight(.semibold))
                .lineLimit(1)
                .padding(.horizontal, 14)
                .frame(minHeight: 44)
                .foregroundStyle(configuration.isOn ? Theme.current.brand.obsidian.color : Color.white)
                .background(
                    configuration.isOn
                        ? AnyShapeStyle(Theme.current.brand.voltLime.color) : AnyShapeStyle(.regularMaterial),
                    in: .capsule
                )
                .contentShape(.capsule)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(configuration.isOn ? .isSelected : [])
    }
}
