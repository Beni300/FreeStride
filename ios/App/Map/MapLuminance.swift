import Observation
import UIKit

/// How bright the map is in every part of the screen, so that controls on clear glass can choose their ink.
/// Looked up whenever the map comes to rest, not with every frame.
@MainActor
@Observable
final class MapLuminance {
    private static let columns = 24

    private var cells: [Double] = [] // row by row, 0 to 1
    private var rows = 0
    private var frame = CGRect.zero

    func update(from map: UIView) {
        guard map.window != nil, map.bounds.width > 0, map.bounds.height > 0 else { return }
        let columns = Self.columns
        let rows = max(1, Int(Double(columns) * map.bounds.height / map.bounds.width))
        var bytes = [UInt8](repeating: 0, count: columns * rows * 4)
        let isDrawn = bytes.withUnsafeMutableBytes { buffer -> Bool in
            guard let space = CGColorSpace(name: CGColorSpace.sRGB), let context = CGContext(
                data: buffer.baseAddress, width: columns, height: rows, bitsPerComponent: 8, bytesPerRow: columns * 4,
                space: space, bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue
            ) else { return false }
            // UIKit draws from the top
            context.translateBy(x: 0, y: CGFloat(rows))
            context.scaleBy(x: 1, y: -1)
            UIGraphicsPushContext(context)
            defer { UIGraphicsPopContext() }
            return map.drawHierarchy(in: CGRect(x: 0, y: 0, width: columns, height: rows), afterScreenUpdates: false)
        }
        guard isDrawn else { return }
        cells = stride(from: 0, to: bytes.count, by: 4).map { index in
            Self.luminance(red: bytes[index], green: bytes[index + 1], blue: bytes[index + 2])
        }
        self.rows = rows
        frame = map.convert(map.bounds, to: nil)
    }

    /// Nil while unknown. `area` is in the coordinates of the window.
    func average(in area: CGRect) -> Double? {
        let area = area.intersection(frame)
        guard !cells.isEmpty, !area.isEmpty else { return nil }
        func cell(_ position: CGFloat, _ count: Int) -> Int { min(max(Int(position * CGFloat(count)), 0), count - 1) }
        let left = cell((area.minX - frame.minX) / frame.width, Self.columns)
        let right = cell((area.maxX - frame.minX) / frame.width, Self.columns)
        let top = cell((area.minY - frame.minY) / frame.height, rows)
        let bottom = cell((area.maxY - frame.minY) / frame.height, rows)
        var sum = 0.0
        for row in top...bottom {
            for column in left...right { sum += cells[row * Self.columns + column] }
        }
        return sum / Double((bottom - top + 1) * (right - left + 1))
    }

    /// Whether dark ink reads better. Changes late, so that the ink does not flicker on a medium map.
    nonisolated static func isLight(_ luminance: Double, before: Bool?) -> Bool {
        switch before {
        case true?: luminance > 0.18
        case false?: luminance > 0.28
        case nil: luminance > 0.23
        }
    }

    /// Relative luminance as in WCAG.
    private static func luminance(red: UInt8, green: UInt8, blue: UInt8) -> Double {
        func linear(_ value: UInt8) -> Double {
            let share = Double(value) / 255
            return share <= 0.04045 ? share / 12.92 : pow((share + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * linear(red) + 0.7152 * linear(green) + 0.0722 * linear(blue)
    }
}
