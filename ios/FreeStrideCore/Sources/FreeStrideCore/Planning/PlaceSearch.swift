import Foundation

/// `detail` tells places of the same name apart, such as "Lyon, France".
public struct Place: Hashable, Sendable {
    public let name: String
    public let detail: String
    public let coordinate: Coordinate

    public init(name: String, detail: String, coordinate: Coordinate) {
        self.name = name
        self.detail = detail
        self.coordinate = coordinate
    }
}

/// Keyless place and address search (Photon by komoot, on OpenStreetMap data).
public actor PlaceSearch {
    struct NoAnswer: Error {}

    private let fetch: HttpFetch
    private var cache = LruCache<String, [Place]>(50)

    public init(fetch: @escaping HttpFetch = Http.fetch) {
        self.fetch = fetch
    }

    /// Places matching the query, those near `near` first. Throws when the service cannot be reached.
    public func places(matching query: String, near: Coordinate?, language: String) async throws -> [Place] {
        let url = Self.url(query, near: near, language: language)
        if let known = cache[url] { return known }
        let reply = try await fetch(url, nil)
        guard reply.code == 200 else { throw NoAnswer() }
        let places = try Self.places(in: reply.body)
        cache[url] = places
        return places
    }

    static func url(_ query: String, near: Coordinate?, language: String) -> String {
        // Others are refused; "default" gives local names
        let known = ["en", "de", "fr"].contains(language) ? language : "default"
        // About 1 km is enough to rank by, and says less about where someone is
        let bias = near.map { String(format: "&lat=%.2f&lon=%.2f", $0.latitude, $0.longitude) } ?? ""
        let plain = CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_.* ")
        let text = query.trimmingCharacters(in: .whitespacesAndNewlines)
            .addingPercentEncoding(withAllowedCharacters: plain)?
            .replacingOccurrences(of: " ", with: "+") ?? ""
        return "https://photon.komoot.io/api/?q=\(text)&limit=10&lang=\(known)\(bias)"
    }

    private struct Reply: Decodable {
        struct Feature: Decodable {
            struct Geometry: Decodable { let coordinates: [Double] }

            struct Properties: Decodable {
                let name, street, housenumber, city, county, state, country: String?
            }

            let geometry: Geometry
            let properties: Properties
        }

        let features: [Feature]
    }

    static func places(in body: Data) throws -> [Place] {
        var places: [Place] = []
        for feature in try JSONDecoder().decode(Reply.self, from: body).features {
            let (at, info) = (feature.geometry.coordinates, feature.properties)
            let address = [info.street, info.housenumber].compactMap(\.self).joined(separator: " ")
            guard at.count >= 2, let name = [info.name ?? "", address].first(where: { !$0.isEmpty }) else { continue }
            var areas: [String] = []
            for area in [info.city, info.county, info.state, info.country].compactMap(\.self)
            where !area.isEmpty && area != name && !areas.contains(area) {
                areas.append(area)
            }
            // The closest and the widest one
            let detail = areas.count > 2 ? [areas[0], areas[areas.count - 1]] : areas
            let place = Place(
                name: name, detail: detail.joined(separator: ", "),
                coordinate: Coordinate(latitude: at[1], longitude: at[0])
            )
            if !places.contains(where: { $0.name == place.name && $0.detail == place.detail }) { places.append(place) }
        }
        return places
    }
}
