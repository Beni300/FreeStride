import CoreGraphics
import Foundation
import ImageIO

public struct HttpReply: Sendable {
    public let code: Int
    public let body: Data

    public init(code: Int, body: Data) {
        self.code = code
        self.body = body
    }
}

/// Sends a GET, or a JSON POST when there is a body.
public typealias HttpFetch = @Sendable (_ url: String, _ body: Data?) async throws -> HttpReply
/// The pixels of a 256 x 256 tile as 0xRRGGBB, row by row.
public typealias TileFetch = @Sendable (_ url: String) async throws -> [UInt32]

public enum Http {
    /// Keeps no cookies and nothing on disk.
    private static let session = URLSession(configuration: .ephemeral)

    @Sendable
    public static func fetch(url: String, body: Data?) async throws -> HttpReply {
        guard let address = URL(string: url) else { throw URLError(.badURL) }
        var request = URLRequest(url: address, timeoutInterval: 8)
        request.setValue("FreeStride/1.0 (iOS; local-first GPS fitness tracker)", forHTTPHeaderField: "User-Agent")
        if url.hasPrefix(RouteServices.routerURL) {
            request.setValue("FreeStride", forHTTPHeaderField: "X-Client-Id") // asked for by its operators
        }
        if let body {
            request.httpMethod = "POST"
            request.httpBody = body
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        let (data, response) = try await session.data(for: request)
        guard let response = response as? HTTPURLResponse else { throw URLError(.badServerResponse) }
        return HttpReply(code: response.statusCode, body: data)
    }

    @Sendable
    public static func fetchTile(url: String) async throws -> [UInt32] {
        let reply = try await fetch(url: url, body: nil)
        guard reply.code == 200, let pixels = pixels(ofPNG: reply.body) else { throw URLError(.cannotDecodeContentData) }
        return pixels
    }

    /// The colours are heights, so they must not be converted: one step of red is 256 m. Drawing in the colour
    /// space of the picture itself leaves them as they are.
    static func pixels(ofPNG data: Data) -> [UInt32]? {
        let side = TilePixel.side
        guard let source = CGImageSourceCreateWithData(data as CFData, nil),
              let image = CGImageSourceCreateImageAtIndex(source, 0, nil),
              image.width == side, image.height == side,
              let space = image.colorSpace, space.model == .rgb
        else { return nil }
        var bytes = [UInt8](repeating: 0, count: side * side * 4)
        let isDrawn = bytes.withUnsafeMutableBytes { buffer -> Bool in
            guard let context = CGContext(
                data: buffer.baseAddress, width: side, height: side, bitsPerComponent: 8, bytesPerRow: side * 4,
                space: space, bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue
            ) else { return false }
            context.interpolationQuality = .none
            context.draw(image, in: CGRect(x: 0, y: 0, width: side, height: side))
            return true
        }
        guard isDrawn else { return nil }
        return stride(from: 0, to: bytes.count, by: 4).map { index in
            UInt32(bytes[index]) << 16 | UInt32(bytes[index + 1]) << 8 | UInt32(bytes[index + 2])
        }
    }
}

/// Position in a web-map tile; `tile` is "zoom/x/y".
struct TilePixel: Equatable {
    static let side = 256

    let tile: String
    let x: Int
    let y: Int

    init(tile: String, x: Int, y: Int) {
        self.tile = tile
        self.x = x
        self.y = y
    }

    init(_ place: Coordinate, zoom: Int) {
        let size = (1 << zoom) * Self.side
        func pixel(_ share: Double) -> Int { min(max(Int(share * Double(size)), 0), size - 1) }
        let latitude = Geodesy.radians(min(max(place.latitude, -85), 85))
        let height: Double = log(tan(latitude) + 1 / cos(latitude)) / .pi
        let x = pixel((place.longitude + 180) / 360)
        let y = pixel((1 - height) / 2)
        self.init(tile: "\(zoom)/\(x / Self.side)/\(y / Self.side)", x: x % Self.side, y: y % Self.side)
    }
}

/// Keeps the entries used last.
struct LruCache<Key: Hashable, Value> {
    private let capacity: Int
    private var values: [Key: Value] = [:]
    private var order: [Key] = [] // used last at the end

    init(_ capacity: Int) {
        self.capacity = capacity
    }

    subscript(key: Key) -> Value? {
        mutating get {
            guard let value = values[key] else { return nil }
            touch(key)
            return value
        }
        set {
            values[key] = newValue
            touch(key)
            if order.count > capacity { values[order.removeFirst()] = nil }
        }
    }

    private mutating func touch(_ key: Key) {
        if let index = order.firstIndex(of: key) { order.remove(at: index) }
        order.append(key)
    }
}
