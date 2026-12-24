import CoreLocation
import FreeStrideCore
import MapLibre
import SwiftUI

/// The map with the route. No other file knows the map library.
// TODO(ios-port): mark the start and the finish, with the workout detail.
struct RouteMapView: UIViewRepresentable {
    let layer: MapLayer
    let points: [TrackPoint]
    /// Only while the map is on the screen, because it keeps the GPS on.
    let showsLocation: Bool
    /// Becomes false when the user moves the map.
    @Binding var isFollowing: Bool

    func makeCoordinator() -> Coordinator {
        Coordinator(isFollowing: $isFollowing)
    }

    func makeUIView(context: Context) -> MLNMapView {
        let style = layer.style(isDark: context.environment.colorScheme == .dark)
        context.coordinator.style = style
        let map = MLNMapView(frame: .zero, styleJSON: style)
        map.delegate = context.coordinator
        map.minimumZoomLevel = 3
        map.maximumZoomLevel = 19
        // Until the first reading. Without a last known place it is Paris, as on Android.
        let start = CLLocationManager().location?.coordinate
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
        return map
    }

    func updateUIView(_ map: MLNMapView, context: Context) {
        let style = layer.style(isDark: context.environment.colorScheme == .dark)
        if context.coordinator.style != style {
            context.coordinator.style = style
            map.styleJSON = style
        }
        if context.coordinator.points != points {
            context.coordinator.points = points
            context.coordinator.drawRoute(on: map)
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
        private let isFollowing: Binding<Bool>

        init(isFollowing: Binding<Bool>) {
            self.isFollowing = isFollowing
        }

        /// Does nothing until the style is loaded, which then draws the route itself.
        func drawRoute(on map: MLNMapView) {
            let lines = TrackLines(points)
            for (name, group) in [("runs", lines.runs), ("lifts", lines.lifts)] {
                let source = map.style?.source(withIdentifier: name) as? MLNShapeSource
                source?.shape = MLNMultiPolyline(polylines: group.map { line in
                    let places = line.map { CLLocationCoordinate2D(latitude: $0.latitude, longitude: $0.longitude) }
                    return MLNPolyline(coordinates: places, count: UInt(places.count))
                })
            }
        }

        /// MapLibre calls its delegate on the main thread. Every new style starts without a route.
        nonisolated func mapView(_ mapView: MLNMapView, didFinishLoading style: MLNStyle) {
            MainActor.assumeIsolated { drawRoute(on: mapView) }
        }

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

    /// A style of the MapLibre style specification, as JSON.
    func style(isDark: Bool) -> String {
        let colors = Theme.current.map
        func hex(_ token: Theme.ColorToken) -> String { String(format: "#%06X", token.light) }
        let urls = tiles.urls.map { "\"\($0)\"" }.joined(separator: ", ")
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
            "tiles": { "type": "raster", "tiles": [\(urls)], "tileSize": 256, "maxzoom": \(tiles.maxZoom) },
            "runs": { "type": "geojson", "data": { "type": "FeatureCollection", "features": [] } },
            "lifts": { "type": "geojson", "data": { "type": "FeatureCollection", "features": [] } }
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
              "id": "lifts", "type": "line", "source": "lifts",
              "layout": { "line-cap": "round" },
              "paint": { "line-color": "#64748B", "line-width": 3, "line-dasharray": [2, 2] }
            },
            {
              "id": "run-edges", "type": "line", "source": "runs",
              "layout": { "line-cap": "round", "line-join": "round" },
              "paint": { "line-color": "\(hex(colors.liveDot))", "line-width": 8 }
            },
            {
              "id": "runs", "type": "line", "source": "runs",
              "layout": { "line-cap": "round", "line-join": "round" },
              "paint": { "line-color": "\(hex(colors.routeCore))", "line-width": 3 }
            }
          ]
        }
        """
    }
}
