import Foundation

/// A route from a GPX file. `altitudes` matches `points`; nil where the file gives none.
public struct GpxRoute: Equatable, Sendable {
    public var name: String?
    public var type: String?
    public var points: [Coordinate] = []
    public var altitudes: [Double?] = []
}

/// GPX for planned routes, the same as on Android. Unlike `GpxReader` it also reads `<rte>`, keeps the file's point
/// order (routes have no times to sort by) and keeps unknown altitudes unknown.
public enum RouteGpx {
    /// The first track or route in the file with at least two valid points, or nil.
    public static func read(_ data: Data) -> GpxRoute? {
        let delegate = RouteParserDelegate()
        let parser = XMLParser(data: data)
        parser.delegate = delegate
        return parser.parse() ? delegate.result : nil
    }

    public static func write(name: String, type: String, points: [Coordinate], altitudes: [Double]?) -> String {
        var lines = [
            #"<?xml version="1.0" encoding="UTF-8"?>"#,
            #"<gpx version="1.1" creator="FreeStride" xmlns="http://www.topografix.com/GPX/1/1">"#,
            "  <trk>",
            "    <name>\(GpxWriter.escaped(name))</name>",
            "    <type>\(GpxWriter.escaped(type))</type>",
            "    <trkseg>",
        ]
        for (index, point) in points.enumerated() {
            let elevation = altitudes.map { String(format: "<ele>%.1f</ele>", $0[index]) } ?? ""
            let position = String(format: #"<trkpt lat="%.6f" lon="%.6f">"#, point.latitude, point.longitude)
            lines.append("      \(position)\(elevation)</trkpt>")
        }
        lines += ["    </trkseg>", "  </trk>", "</gpx>", ""]
        return lines.joined(separator: "\n")
    }
}

private final class RouteParserDelegate: NSObject, XMLParserDelegate {
    private(set) var result: GpxRoute?
    private var route = GpxRoute()
    private var path: [String] = []
    private var text = ""
    private var isPointValid = false

    private func localName(_ name: String) -> String {
        name.split(separator: ":").last.map { $0.lowercased() } ?? ""
    }

    func parser(
        _ parser: XMLParser, didStartElement elementName: String, namespaceURI: String?,
        qualifiedName qName: String?, attributes attributeDict: [String: String]
    ) {
        let tag = localName(elementName)
        path.append(tag)
        text = ""
        switch tag {
        case "trk", "rte":
            route = GpxRoute()
        case "trkpt", "rtept":
            isPointValid = false
            guard let latitude = attributeDict["lat"].flatMap({ Double($0) }),
                  let longitude = attributeDict["lon"].flatMap({ Double($0) })
            else { return }
            let point = Coordinate(latitude: latitude, longitude: longitude)
            guard point.isValid else { return }
            isPointValid = true
            route.points.append(point)
            route.altitudes.append(nil)
        default:
            break
        }
    }

    func parser(_ parser: XMLParser, foundCharacters string: String) {
        text += string
    }

    func parser(_ parser: XMLParser, foundCDATA CDATABlock: Data) {
        text += String(decoding: CDATABlock, as: UTF8.self)
    }

    func parser(
        _ parser: XMLParser, didEndElement elementName: String, namespaceURI: String?, qualifiedName qName: String?
    ) {
        path.removeLast()
        let value = text.trimmingCharacters(in: .whitespacesAndNewlines)
        text = ""
        let tag = localName(elementName)
        switch (path.last, tag) {
        case ("trk", "name"), ("rte", "name"):
            route.name = value.isEmpty ? nil : value
        case ("trk", "type"), ("rte", "type"):
            route.type = value.isEmpty ? nil : value
        case ("trkpt", "ele"), ("rtept", "ele"):
            if isPointValid, let altitude = Double(value), altitude.isFinite {
                route.altitudes[route.altitudes.count - 1] = altitude
            }
        default:
            break
        }
        if tag == "trk" || tag == "rte", result == nil, route.points.count >= 2 { result = route }
    }
}
