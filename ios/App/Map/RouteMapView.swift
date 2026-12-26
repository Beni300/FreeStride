import CoreLocation
import FreeStrideCore
import MapLibre
import SwiftUI

/// The map with the route. Only this file and `FlyoverMapView` know the map library.
struct RouteMapView: UIViewRepresentable {
    let layer: MapLayer
    let points: [TrackPoint]
    /// Only while the map is on the screen, because it keeps the GPS on.
    let showsLocation: Bool
    /// Becomes false when the user moves the map.
    @Binding var isFollowing: Bool
    /// For a saved workout: marks the start and the finish, and shows the whole route after every new value.
    var overview: Int?
    /// A planned route, drawn below the recorded one and unlike it.
    var guide: [RouteLeg] = []
    /// Only in the planner.
    var editing: MapEditing?

    func makeCoordinator() -> Coordinator {
        Coordinator(isFollowing: $isFollowing)
    }

    func makeUIView(context: Context) -> MLNMapView {
        let style = layer.style(
            isDark: context.environment.colorScheme == .dark, accent: context.environment.accent
        )
        context.coordinator.style = style
        context.coordinator.luminance = context.environment.mapLuminance
        let map = SizedMapView(frame: .zero, styleJSON: style)
        map.delegate = context.coordinator
        map.minimumZoomLevel = 3
        map.maximumZoomLevel = 19
        // Until the first reading. Without a last known place it is Paris, as on Android.
        let start = points.first.map { CLLocationCoordinate2D($0.coordinate) }
            ?? CLLocationManager().location?.coordinate
            ?? CLLocationCoordinate2D(latitude: 48.8566, longitude: 2.3522)
        map.setCenter(start, zoomLevel: 16, animated: false)
        // LocationAccessView asks
        map.shouldRequestAuthorizationToUseLocationServices = false
        // The colour of the location dot
        map.tintColor = Theme.current.map.liveDot.uiColor
        // The screens show the attribution as text and have their buttons at the top right
        map.logoView.isHidden = true
        map.attributionButton.isHidden = true
        map.compassViewPosition = .topLeft
        map.onLayout = { [weak map, coordinator = context.coordinator] in
            guard let map else { return }
            coordinator.showOverview(on: map, animated: false)
            coordinator.editor?.fitIfNeeded(coordinator.guide)
        }
        if let editing { context.coordinator.editor = MapEditor(editing, on: map) }
        // A style of its own is usually loaded before the map has its delegate
        if map.style != nil { context.coordinator.drawAll(on: map) }
        return map
    }

    func updateUIView(_ map: MLNMapView, context: Context) {
        let style = layer.style(
            isDark: context.environment.colorScheme == .dark, accent: context.environment.accent
        )
        if context.coordinator.style != style {
            context.coordinator.style = style
            map.styleJSON = style
        }
        let hasNewOverview = context.coordinator.overview != overview
        context.coordinator.overview = overview
        if context.coordinator.points != points || context.coordinator.guide != guide {
            context.coordinator.points = points
            context.coordinator.guide = guide
            context.coordinator.drawRoute(on: map)
        }
        if let editing, let editor = context.coordinator.editor {
            editor.update(editing)
            editor.fitIfNeeded(guide)
        }
        if hasNewOverview {
            context.coordinator.showOverview(on: map, animated: !context.environment.accessibilityReduceMotion)
        }
        map.showsUserLocation = showsLocation
        if showsLocation, isFollowing, map.userTrackingMode == .none {
            let isAnimated = !context.environment.accessibilityReduceMotion
            map.setUserTrackingMode(.follow, animated: isAnimated, completionHandler: nil)
        }
    }

    @MainActor
    final class Coordinator: NSObject, MLNMapViewDelegate {
        var style = ""
        var points: [TrackPoint] = []
        var guide: [RouteLeg] = []
        var overview: Int?
        var editor: MapEditor?
        weak var luminance: MapLuminance?
        private var look: Task<Void, Never>?
        private var shownOverview: Int?
        private let isFollowing: Binding<Bool>

        init(isFollowing: Binding<Bool>) {
            self.isFollowing = isFollowing
        }

        /// Does nothing until the style is loaded, which then draws the route itself.
        func drawRoute(on map: MLNMapView) {
            guard let style = map.style else { return }
            let lines = TrackLines(points)
            style.draw(lines.runs, in: "runs")
            style.draw(lines.lifts, in: "lifts")
            // Nothing is drawn for gaps, nor for legs that still wait for their path
            style.draw(RoutePlanning.runs(of: guide, where: \.isPath), in: "guide")
            style.draw(RoutePlanning.runs(of: guide, where: \.isStraight), in: "straight")
            // The planner marks the ends with its waypoints
            var ends = editor == nil ? RoutePlanning.join(guide) : []
            if overview != nil { ends = points.map(\.coordinate) }
            style.draw(ends.first, in: "start")
            style.draw(ends.first == ends.last ? nil : ends.last, in: "finish")
        }

        /// Waits until the map has a size.
        func showOverview(on map: MLNMapView, animated: Bool) {
            guard overview != shownOverview, !map.bounds.isEmpty,
                  let bounds = MLNCoordinateBounds(points.map(\.coordinate))
            else { return }
            shownOverview = overview
            // Leaves room for the buttons and the attribution
            let padding = UIEdgeInsets(top: 40, left: 40, bottom: 44, right: 64)
            map.setVisibleCoordinateBounds(bounds, edgePadding: padding, animated: animated, completionHandler: nil)
        }

        /// MapLibre calls its delegate on the main thread. Every new style starts without a route.
        nonisolated func mapView(_ mapView: MLNMapView, didFinishLoading style: MLNStyle) {
            MainActor.assumeIsolated { drawAll(on: mapView) }
        }

        func drawAll(on map: MLNMapView) {
            map.style?.setImage(Self.arrow, forName: "arrow")
            drawRoute(on: map)
            editor?.drawMarks()
        }

        nonisolated func mapViewDidBecomeIdle(_ mapView: MLNMapView) {
            MainActor.assumeIsolated { luminance?.update(from: mapView) }
        }

        /// The map may never be idle while it follows a runner.
        nonisolated func mapViewDidFinishRenderingFrame(_ mapView: MLNMapView, fullyRendered: Bool) {
            MainActor.assumeIsolated { lookSoon(at: mapView) }
        }

        /// At most once a second, and always after the last frame.
        private func lookSoon(at map: MLNMapView) {
            guard luminance != nil, look == nil else { return }
            look = Task { [weak self, weak map] in
                try? await Task.sleep(for: .seconds(1))
                self?.look = nil
                if let map { self?.luminance?.update(from: map) }
            }
        }

        nonisolated func mapView(_ mapView: MLNMapView, regionDidChangeAnimated animated: Bool) {
            MainActor.assumeIsolated {
                editor?.editing.onCenter(Coordinate(mapView.centerCoordinate))
            }
        }

        nonisolated func mapView(_ mapView: MLNMapView, didUpdate userLocation: MLNUserLocation?) {
            guard let place = userLocation?.location?.coordinate else { return }
            let location = Coordinate(place)
            MainActor.assumeIsolated { editor?.editing.onLocation(location) }
        }

        /// Points along the line, which shows the direction of a route.
        private static let arrow: UIImage = {
            let size = CGSize(width: 14, height: 14)
            return UIGraphicsImageRenderer(size: size).image { _ in
                let path = UIBezierPath()
                path.move(to: CGPoint(x: 12, y: 7))
                path.addLine(to: CGPoint(x: 3, y: 2))
                path.addLine(to: CGPoint(x: 3, y: 12))
                path.close()
                path.lineWidth = 2.5
                path.lineJoinStyle = .round
                UIColor.white.setStroke()
                path.stroke()
                Theme.current.brand.obsidian.uiColor.setFill()
                path.fill()
            }
        }()

        nonisolated func mapView(_ mapView: MLNMapView, didChange mode: MLNUserTrackingMode, animated: Bool) {
            let follows = mode != .none
            MainActor.assumeIsolated {
                // Hiding the location ends following too, but then it has to continue when the map is back
                if mapView.showsUserLocation, isFollowing.wrappedValue != follows {
                    isFollowing.wrappedValue = follows
                }
            }
        }
    }
}

/// Tells when its size is known, which showing the whole route needs.
private final class SizedMapView: MLNMapView {
    var onLayout: () -> Void = {}

    override func layoutSubviews() {
        super.layoutSubviews()
        onLayout()
    }
}

extension CLLocationCoordinate2D {
    init(_ coordinate: Coordinate) {
        self.init(latitude: coordinate.latitude, longitude: coordinate.longitude)
    }
}

extension Coordinate {
    init(_ place: CLLocationCoordinate2D) {
        self.init(latitude: place.latitude, longitude: place.longitude)
    }
}

extension MLNCoordinateBounds {
    /// Around all places, and never closer than a few streets. Nil without any.
    init?(_ places: [Coordinate]) {
        guard let first = places.first else { return nil }
        var (south, north) = (first.latitude - 0.001, first.latitude + 0.001)
        var (west, east) = (first.longitude - 0.001, first.longitude + 0.001)
        for place in places {
            south = min(south, place.latitude)
            north = max(north, place.latitude)
            west = min(west, place.longitude)
            east = max(east, place.longitude)
        }
        self.init(
            sw: CLLocationCoordinate2D(latitude: south, longitude: west),
            ne: CLLocationCoordinate2D(latitude: north, longitude: east)
        )
    }
}

extension MLNStyle {
    func draw(_ lines: [[Coordinate]], in source: String) {
        // MapLibre throws an exception for a line without points
        let shape = MLNMultiPolyline(polylines: lines.filter { !$0.isEmpty }.map { line in
            let places = line.map { CLLocationCoordinate2D($0) }
            return MLNPolyline(coordinates: places, count: UInt(places.count))
        })
        (self.source(withIdentifier: source) as? MLNShapeSource)?.shape = shape
    }

    /// Nil removes it.
    func draw(_ place: Coordinate?, in source: String) {
        let shape = place.map { place in
            let shape = MLNPointFeature()
            shape.coordinate = CLLocationCoordinate2D(place)
            return shape
        }
        (self.source(withIdentifier: source) as? MLNShapeSource)?.shape = shape
    }
}

extension MapLayer {
    var title: LocalizedStringKey {
        switch self {
        case .standard: "map_layer_simple"
        case .terrain: "map_layer_terrain"
        case .satellite: "map_layer_satellite"
        }
    }

    var icon: String {
        switch self {
        case .standard: "map"
        case .terrain: "mountain.2"
        case .satellite: "globe"
        }
    }

    /// The tile servers require it to be visible on the map.
    var attribution: LocalizedStringKey {
        switch self {
        case .standard: "attribution_osm"
        case .terrain: "attribution_opentopo"
        case .satellite: "attribution_esri"
        }
    }

    private var tiles: (urls: [String], maxZoom: Int) {
        switch self {
        case .standard:
            (["https://tile.openstreetmap.org/{z}/{x}/{y}.png"], 19)
        case .terrain:
            (["a", "b", "c"].map { "https://\($0).tile.opentopomap.org/{z}/{x}/{y}.png" }, 17)
        case .satellite:
            (["https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}"], 18)
        }
    }

    /// The tiles as a source of the MapLibre style specification, as JSON.
    var tileSource: String {
        let urls = tiles.urls.map { "\"\($0)\"" }.joined(separator: ", ")
        return """
        { "type": "raster", "tiles": [\(urls)], "tileSize": 256, "maxzoom": \(tiles.maxZoom) }
        """
    }

    /// A style of the MapLibre style specification, as JSON.
    func style(isDark: Bool, accent: AccentPalette) -> String {
        let colors = Theme.current.map
        let obsidian = Theme.current.brand.obsidian
        func hex(_ token: Theme.ColorToken) -> String { String(format: "#%06X", token.light) }
        let sources = [
            "straight", "guide", "runs", "lifts", "start", "finish", "waypoints", "pin", "cursor", "drawing",
        ].map { #""\#($0)": { "type": "geojson", "data": { "type": "FeatureCollection", "features": [] } }"# }
            .joined(separator: ",\n")
        // Turns the light tiles dark: inverted, with the hues turned back and a blue tint. The values come closest
        // to the colour filter of Android. Satellite pictures stay as they are.
        let isFiltered = isDark && self != .satellite
        let filter = """
        "raster-brightness-min": 1, "raster-brightness-max": 0, "raster-hue-rotate": 180, "raster-saturation": -0.35
        """
        return """
        {
          "version": 8,
          "sources": {
            "tiles": \(tileSource),
            \(sources)
          },
          "layers": [
            {
              "id": "background", "type": "background",
              "paint": { "background-color": "\(isDark ? "#0D1117" : "#E3E8EE")" }
            },
            { "id": "tiles", "type": "raster", "source": "tiles", "paint": { \(isFiltered ? filter : "") } },
            {
              "id": "tint", "type": "background",
              "paint": { "background-color": "#0080FF", "background-opacity": \(isFiltered ? 0.11 : 0) }
            },
            {
              "id": "straight-string", "type": "line", "source": "straight",
              "layout": { "line-cap": "round", "line-join": "round" },
              "paint": { "line-color": "\(hex(obsidian))", "line-opacity": 0.72, "line-width": 6 }
            },
            {
              "id": "straight-dots", "type": "line", "source": "straight",
              "layout": { "line-cap": "round" },
              "paint": { "line-color": "\(accent.vivid.hex)", "line-width": 4, "line-dasharray": [0, 2.2] }
            },
            {
              "id": "guide-edges", "type": "line", "source": "guide",
              "layout": { "line-cap": "round", "line-join": "round" },
              "paint": { "line-color": "\(hex(obsidian))", "line-opacity": 0.55, "line-width": 7 }
            },
            {
              "id": "guide", "type": "line", "source": "guide",
              "layout": { "line-cap": "round", "line-join": "round" },
              "paint": { "line-color": "#FFFFFF", "line-opacity": 0.92, "line-width": 5 }
            },
            {
              "id": "guide-dashes", "type": "line", "source": "guide",
              "paint": { "line-color": "\(accent.onLight.hex)", "line-width": 2.5, "line-dasharray": [2.4, 2.4] }
            },
            {
              "id": "guide-arrows", "type": "symbol", "source": "guide",
              "layout": {
                "symbol-placement": "line", "symbol-spacing": 90, "icon-image": "arrow",
                "icon-allow-overlap": true, "icon-ignore-placement": true
              }
            },
            {
              "id": "lifts", "type": "line", "source": "lifts",
              "layout": { "line-cap": "round" },
              "paint": { "line-color": "#64748B", "line-width": 3, "line-dasharray": [2, 2] }
            },
            {
              "id": "run-edges", "type": "line", "source": "runs",
              "layout": { "line-cap": "round", "line-join": "round" },
              "paint": { "line-color": "\(hex(obsidian))", "line-opacity": 0.72, "line-width": 7 }
            },
            {
              "id": "runs", "type": "line", "source": "runs",
              "layout": { "line-cap": "round", "line-join": "round" },
              "paint": { "line-color": "\(accent.vivid.hex)", "line-width": 4 }
            },
            {
              "id": "finish", "type": "circle", "source": "finish",
              "paint": {
                "circle-radius": 7, "circle-color": "\(hex(colors.finish))",
                "circle-stroke-width": 2.5, "circle-stroke-color": "#FFFFFF"
              }
            },
            {
              "id": "start", "type": "circle", "source": "start",
              "paint": {
                "circle-radius": 7, "circle-color": "\(hex(colors.start))",
                "circle-stroke-width": 2.5, "circle-stroke-color": "#FFFFFF"
              }
            },
            {
              "id": "drawing", "type": "line", "source": "drawing",
              "layout": { "line-cap": "round", "line-join": "round" },
              "paint": { "line-color": "\(accent.onLight.hex)", "line-width": 4 }
            },
            {
              "id": "waypoints", "type": "circle", "source": "waypoints",
              "paint": {
                "circle-radius": ["case", ["to-boolean", ["get", "large"]], 13, 8.5],
                "circle-color": [
                  "match", ["get", "role"], "start", "\(hex(colors.start))", "finish", "\(hex(colors.finish))",
                  "\(accent.onLight.hex)"
                ],
                "circle-stroke-width": 2.5, "circle-stroke-color": "#FFFFFF"
              }
            },
            {
              "id": "pin", "type": "circle", "source": "pin",
              "paint": {
                "circle-radius": 11, "circle-color": "\(accent.vivid.hex)",
                "circle-stroke-width": 3, "circle-stroke-color": "#FFFFFF"
              }
            },
            {
              "id": "cursor", "type": "circle", "source": "cursor",
              "paint": {
                "circle-radius": 8, "circle-color": "\(hex(obsidian))",
                "circle-stroke-width": 3, "circle-stroke-color": "#FFFFFF"
              }
            }
          ]
        }
        """
    }
}
