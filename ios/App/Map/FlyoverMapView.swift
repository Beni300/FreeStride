import FreeStrideCore
import MapLibre
import SwiftUI

/// The tilted map of the flyover. Moves its camera and the route with every frame of the screen.
struct FlyoverMapView: UIViewRepresentable {
    let player: FlyoverPlayer
    let layer: MapLayer
    let showsBuildings: Bool

    func makeCoordinator() -> Coordinator {
        Coordinator(player: player)
    }

    func makeUIView(context: Context) -> MLNMapView {
        let style = layer.flyoverStyle(accent: context.environment.accent)
        context.coordinator.style = style
        context.coordinator.showsBuildings = showsBuildings
        let map = MLNMapView(frame: .zero, styleJSON: style)
        map.delegate = context.coordinator
        map.isPitchEnabled = false
        map.logoView.isHidden = true
        map.attributionButton.isHidden = true
        map.showsCompassView = false
        context.coordinator.start(on: map)
        return map
    }

    func updateUIView(_ map: MLNMapView, context: Context) {
        let style = layer.flyoverStyle(accent: context.environment.accent)
        if context.coordinator.style != style {
            context.coordinator.style = style
            map.styleJSON = style
        }
        if context.coordinator.showsBuildings != showsBuildings {
            context.coordinator.showsBuildings = showsBuildings
            map.style?.layer(withIdentifier: "buildings")?.isVisible = showsBuildings
        }
    }

    static func dismantleUIView(_ map: MLNMapView, coordinator: Coordinator) {
        coordinator.stop()
    }

    @MainActor
    final class Coordinator: NSObject, MLNMapViewDelegate {
        var style = ""
        var showsBuildings = true

        private let player: FlyoverPlayer
        private weak var map: MLNMapView?
        private var frames: CADisplayLink?
        private var camera: FlyoverCamera
        private var isTilted = false
        private var wasOrbiting = false
        private var orbitBearing = 0.0
        private var lastFrame = 0.0
        private var lastProgress = 0.0
        /// The camera glides on for a moment after the last change. Then the user can move the map.
        private var movesUntil = 0.0
        private var lastDrawing = 0.0
        private var drawnProgress: Double?

        init(player: FlyoverPlayer) {
            self.player = player
            camera = player.path.followingCamera(at: 0)
        }

        func start(on map: MLNMapView) {
            self.map = map
            let frames = CADisplayLink(target: self, selector: #selector(showFrame(_:)))
            frames.add(to: .main, forMode: .common)
            self.frames = frames
        }

        /// Without this the display link would keep the coordinator alive.
        func stop() {
            frames?.invalidate()
            frames = nil
        }

        @objc private func showFrame(_ link: CADisplayLink) {
            let now = link.targetTimestamp
            // The first frame, and those after a delay, must not jump
            let seconds = min(now - lastFrame, 0.08)
            lastFrame = now
            guard let map, !map.bounds.isEmpty else { return }
            if !isTilted {
                isTilted = true
                movesUntil = now + 1.5
                let tilted = map.camera
                tilted.pitch = 52
                map.setCamera(tilted, animated: false)
            }
            player.advance(seconds: seconds)
            if player.isOrbiting != wasOrbiting {
                wasOrbiting = player.isOrbiting
                orbitBearing = camera.bearing
                movesUntil = now + 1.5
            }
            if player.isPlaying || player.progress != lastProgress {
                lastProgress = player.progress
                movesUntil = now + 1.5
            }
            if now < movesUntil {
                moveCamera(of: map, seconds: seconds)
            }
            if player.progress != drawnProgress, !player.isPlaying || now - lastDrawing >= 0.06 {
                lastDrawing = now
                drawProgress(on: map)
            }
        }

        private func moveCamera(of map: MLNMapView, seconds: Double) {
            let target: FlyoverCamera
            if player.isOrbiting {
                if player.isPlaying {
                    orbitBearing = (orbitBearing + 9 * seconds).truncatingRemainder(dividingBy: 360)
                }
                let points = Double(min(map.bounds.width, map.bounds.height))
                target = player.path.orbitingCamera(bearing: orbitBearing, points: points)
            } else {
                target = player.path.followingCamera(at: player.progress)
            }
            camera.move(toward: target, seconds: seconds)
            map.setCenter(
                CLLocationCoordinate2D(camera.center), zoomLevel: camera.zoom, direction: camera.bearing,
                animated: false
            )
        }

        /// Does nothing until the style is loaded.
        private func drawProgress(on map: MLNMapView) {
            guard let style = map.style else { return }
            drawnProgress = player.progress
            let sample = player.path.sample(at: player.progress)
            style.draw([Array(player.path.route[...sample.index]) + [sample.coordinate]], in: "flown")
            style.draw(sample.coordinate, in: "head")
        }

        /// MapLibre calls its delegate on the main thread. Every new style starts without a route.
        nonisolated func mapView(_ mapView: MLNMapView, didFinishLoading style: MLNStyle) {
            MainActor.assumeIsolated {
                mapView.style?.draw([player.path.route], in: "route")
                mapView.style?.layer(withIdentifier: "buildings")?.isVisible = showsBuildings
                drawProgress(on: mapView)
            }
        }

        nonisolated func mapViewDidBecomeIdle(_ mapView: MLNMapView) {
            MainActor.assumeIsolated {
                if !player.isReady { player.isReady = true }
            }
        }
    }
}

extension MapLayer {
    /// The colours and sizes of `flyover.html`.
    func flyoverStyle(accent: AccentPalette) -> String {
        """
        {
          "version": 8,
          "light": { "anchor": "viewport", "color": "#FFF4E0", "intensity": 0.65, "position": [1.5, 135, 45] },
          "sources": {
            "tiles": \(tileSource),
            "buildings": { "type": "vector", "url": "https://tiles.openfreemap.org/planet" },
            "route": { "type": "geojson", "data": { "type": "FeatureCollection", "features": [] } },
            "flown": { "type": "geojson", "data": { "type": "FeatureCollection", "features": [] } },
            "head": { "type": "geojson", "data": { "type": "FeatureCollection", "features": [] } }
          },
          "layers": [
            { "id": "background", "type": "background", "paint": { "background-color": "#101720" } },
            { "id": "tiles", "type": "raster", "source": "tiles", "paint": { "raster-fade-duration": 0 } },
            {
              "id": "buildings", "type": "fill-extrusion", "source": "buildings", "source-layer": "building",
              "minzoom": 14,
              "paint": {
                "fill-extrusion-color": [
                  "interpolate", ["linear"], ["coalesce", ["get", "render_height"], 8],
                  0, "#C7B299", 8, "#B59E88", 16, "#9E8D7C", 30, "#7E848C", 60, "#646D78"
                ],
                "fill-extrusion-height": [
                  "interpolate", ["linear"], ["zoom"], 14, 0, 15.2, ["coalesce", ["get", "render_height"], 10]
                ],
                "fill-extrusion-base": ["coalesce", ["get", "render_min_height"], 0],
                "fill-extrusion-opacity": 0.88
              }
            },
            {
              "id": "route", "type": "line", "source": "route",
              "layout": { "line-cap": "round", "line-join": "round" },
              "paint": { "line-color": "#E8F4FF", "line-opacity": 0.3, "line-width": 4 }
            },
            {
              "id": "flown-glow", "type": "line", "source": "flown",
              "layout": { "line-cap": "round", "line-join": "round" },
              "paint": { "line-color": "#3B9EFF", "line-width": 14, "line-opacity": 0.46, "line-blur": 4 }
            },
            {
              "id": "flown", "type": "line", "source": "flown",
              "layout": { "line-cap": "round", "line-join": "round" },
              "paint": { "line-color": "#E8F4FF", "line-width": 4.5, "line-opacity": 0.96 }
            },
            {
              "id": "head-glow", "type": "circle", "source": "head",
              "paint": { "circle-radius": 13, "circle-color": "\(accent.vivid.hex)", "circle-opacity": 0.35, "circle-blur": 0.6 }
            },
            {
              "id": "head", "type": "circle", "source": "head",
              "paint": {
                "circle-radius": 6, "circle-color": "#FFFFFF", "circle-stroke-width": 2.5,
                "circle-stroke-color": "\(accent.vivid.hex)"
              }
            }
          ]
        }
        """
    }
}
