import FreeStrideCore
import MapLibre
import SwiftUI
import UIKit.UIGestureRecognizerSubclass

/// What the planner shows on the map, and what it wants to know from it.
struct MapEditing {
    struct Marks: Equatable {
        var waypoints: [Coordinate] = []
        /// The index of a waypoint.
        var selected: Int?
        /// A place that was searched for. The camera goes there.
        var pin: Coordinate?
        /// The spot under the finger on the elevation profile.
        var cursor: Coordinate?
    }

    var marks = Marks()
    /// Goes up each time the whole route should be shown.
    var fit = 0
    /// Hidden behind the panels at the top and the bottom.
    var covered = (top: CGFloat(0), bottom: CGFloat(0))
    /// One finger draws and two move the map.
    var isDrawing = false

    var onTap: @MainActor (Coordinate) -> Void
    var onWaypointTap: @MainActor (Int) -> Void
    var onWaypointMoved: @MainActor (Int, Coordinate) -> Void
    var onDrawn: @MainActor ([Coordinate]) -> Void
    var onCenter: @MainActor (Coordinate) -> Void
    var onLocation: @MainActor (Coordinate) -> Void
}

/// Tap, hold-and-drag and drawing on the map of the planner.
@MainActor
final class MapEditor: NSObject, UIGestureRecognizerDelegate {
    private static let touchRadius: CGFloat = 26

    private(set) var editing: MapEditing
    private weak var map: MLNMapView?
    private var shownFit = 0
    /// The waypoint under the finger, and where it is now.
    private var dragged: (index: Int, place: Coordinate)?

    private let tap = UITapGestureRecognizer()
    private let press = UILongPressGestureRecognizer()
    private let stroke = StrokeRecognizer()
    /// Those of the map that move it with one finger.
    private var pans: [UIPanGestureRecognizer] = []

    init(_ editing: MapEditing, on map: MLNMapView) {
        self.editing = editing
        self.map = map
        super.init()
        for recognizer in map.gestureRecognizers ?? [] {
            if let pan = recognizer as? UIPanGestureRecognizer, pan.minimumNumberOfTouches == 1 { pans.append(pan) }
            // A double tap zooms, and must not add points as well
            if let double = recognizer as? UITapGestureRecognizer, double.numberOfTapsRequired == 2 {
                tap.require(toFail: double)
            }
        }
        press.minimumPressDuration = 0.3
        tap.addTarget(self, action: #selector(didTap))
        press.addTarget(self, action: #selector(didPress))
        stroke.addTarget(self, action: #selector(didStroke))
        for recognizer in [tap, press, stroke] {
            recognizer.delegate = self
            map.addGestureRecognizer(recognizer)
        }
        allowGestures()
    }

    func update(_ new: MapEditing) {
        let old = editing
        editing = new
        if old.isDrawing != new.isDrawing { allowGestures() }
        if old.marks != new.marks { drawMarks() }
        if let pin = new.marks.pin, pin != old.marks.pin { show(pin) }
    }

    private func allowGestures() {
        tap.isEnabled = !editing.isDrawing
        press.isEnabled = !editing.isDrawing
        stroke.isEnabled = editing.isDrawing
        for pan in pans { pan.minimumNumberOfTouches = editing.isDrawing ? 2 : 1 }
    }

    // MARK: Camera

    private func show(_ place: Coordinate) {
        // Not while SwiftUI updates its views, because it can end following
        Task { [weak map] in
            guard let map else { return }
            map.userTrackingMode = .none
            map.setCenter(
                CLLocationCoordinate2D(place), zoomLevel: max(map.zoomLevel, 15),
                animated: !UIAccessibility.isReduceMotionEnabled
            )
        }
    }

    /// Waits until the map has a size, and until the panels have theirs.
    func fitIfNeeded(_ guide: [RouteLeg]) {
        guard shownFit != editing.fit, let map, !map.bounds.isEmpty else { return }
        // Also the points that no path leads to
        let route = RoutePlanning.join(guide) + editing.marks.waypoints
        guard route.count >= 2 else { return }
        shownFit = editing.fit
        Task { [weak self, weak map] in
            try? await Task.sleep(for: .milliseconds(50))
            if let map { self?.fit(route, on: map) }
        }
    }

    private func fit(_ route: [Coordinate], on map: MLNMapView) {
        guard let bounds = MLNCoordinateBounds(route) else { return }
        var (top, bottom) = editing.covered
        let free = map.bounds.height - 160
        if top + bottom > free { (top, bottom) = (free / 4, free / 2) }
        map.userTrackingMode = .none
        map.setVisibleCoordinateBounds(
            bounds, edgePadding: UIEdgeInsets(top: top + 24, left: 32, bottom: bottom + 24, right: 32),
            animated: !UIAccessibility.isReduceMotionEnabled, completionHandler: nil
        )
    }

    // MARK: Drawing on the map

    func drawMarks() {
        guard let style = map?.style else { return }
        let marks = editing.marks
        var shapes: [MLNPointFeature] = []
        // A loop or an out-and-back passes the same point twice, which needs only one mark
        var seen: Set<Coordinate> = []
        for (index, waypoint) in marks.waypoints.enumerated() where seen.insert(waypoint).inserted {
            let isDragged = dragged.map { marks.waypoints.indices.contains($0.index) && marks.waypoints[$0.index] == waypoint }
            let shape = MLNPointFeature()
            shape.coordinate = CLLocationCoordinate2D(isDragged == true ? dragged?.place ?? waypoint : waypoint)
            let role = index == 0 ? "start" : index == marks.waypoints.count - 1 ? "finish" : "stop"
            let isLarge = isDragged == true || marks.selected.map { marks.waypoints[min($0, marks.waypoints.count - 1)] == waypoint } == true
            shape.attributes = ["role": role, "large": isLarge]
            shapes.append(shape)
        }
        // The start lies on top of the others
        (style.source(withIdentifier: "waypoints") as? MLNShapeSource)?.shape =
            MLNShapeCollectionFeature(shapes: shapes.reversed())
        style.draw(marks.pin, in: "pin")
        style.draw(marks.cursor, in: "cursor")
    }

    // MARK: Gestures

    func gestureRecognizer(
        _ gestureRecognizer: UIGestureRecognizer,
        shouldRecognizeSimultaneouslyWith otherGestureRecognizer: UIGestureRecognizer
    ) -> Bool {
        // Holding a point must not move the map too
        gestureRecognizer !== press
    }

    func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
        gestureRecognizer !== press || waypoint(at: touch.location(in: map)) != nil
    }

    private func coordinate(at point: CGPoint) -> Coordinate? {
        map.map { Coordinate($0.convert(point, toCoordinateFrom: $0)) }
    }

    /// The closest one within reach of a fingertip.
    private func waypoint(at point: CGPoint) -> Int? {
        guard let map else { return nil }
        let distances = editing.marks.waypoints.map { waypoint -> CGFloat in
            let place = map.convert(CLLocationCoordinate2D(waypoint), toPointTo: map)
            return hypot(place.x - point.x, place.y - point.y)
        }
        guard let nearest = distances.indices.min(by: { distances[$0] < distances[$1] }),
              distances[nearest] <= Self.touchRadius
        else { return nil }
        return nearest
    }

    @objc private func didTap() {
        let point = tap.location(in: map)
        if let index = waypoint(at: point) {
            editing.onWaypointTap(index)
        } else if let place = coordinate(at: point) {
            editing.onTap(place)
        }
    }

    @objc private func didPress() {
        let point = press.location(in: map)
        switch press.state {
        case .began:
            guard let index = waypoint(at: point) else { return }
            dragged = (index, editing.marks.waypoints[index])
            UIImpactFeedbackGenerator(style: .medium).impactOccurred()
        case .changed:
            if let place = coordinate(at: point) { dragged?.place = place }
        case .ended:
            guard let (index, _) = dragged, let place = coordinate(at: point) else { break }
            let hasMoved = editing.marks.waypoints.indices.contains(index) && editing.marks.waypoints[index] != place
            dragged = nil
            if hasMoved {
                // Draws the new place, once the planner has it
                editing.onWaypointMoved(index, place)
                return
            }
        default:
            dragged = nil
        }
        drawMarks()
    }

    @objc private func didStroke() {
        guard let map else { return }
        let line = stroke.places.compactMap(coordinate(at:))
        switch stroke.state {
        case .began, .changed:
            map.style?.draw([line], in: "drawing")
        case .ended:
            map.style?.draw([[Coordinate]](), in: "drawing")
            // Android drops points that are less than about 2 px off the line
            let tolerance = map.metersPerPoint(atLatitude: map.centerCoordinate.latitude)
            var open = line
            if open.count > 2, open.first == open.last { open.removeLast() }
            let drawn = Freehand.thinned(open, toleranceMeters: tolerance)
            if Set(drawn).count >= 2 { editing.onDrawn(drawn) }
        default:
            map.style?.draw([[Coordinate]](), in: "drawing")
        }
    }
}

/// One finger draws a line. A second one drops it and leaves the touches to the map.
private final class StrokeRecognizer: UIGestureRecognizer {
    private(set) var places: [CGPoint] = []
    private var finger: UITouch?

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
        guard finger == nil, touches.count == 1, let touch = touches.first else {
            state = state == .possible ? .failed : .cancelled
            return
        }
        finger = touch
        places = [touch.location(in: view)]
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent) {
        guard let finger, touches.contains(finger) else { return }
        places += (event.coalescedTouches(for: finger) ?? [finger]).map { $0.location(in: view) }
        if state != .possible {
            state = .changed
        } else if Freehand.isStroke(places) {
            state = .began
        }
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent) {
        state = state == .possible ? .failed : .ended
    }

    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent) {
        state = state == .possible ? .failed : .cancelled
    }

    override func reset() {
        super.reset()
        finger = nil
        places = []
    }
}
