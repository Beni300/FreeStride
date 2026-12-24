import Foundation

/// Times in GPX files, exact to the millisecond. A `Date` alone would lose milliseconds to rounding, and
/// backups are recognised by their exact times.
struct GpxTime {
    private let formatter: ISO8601DateFormatter = {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = .withInternetDateTime
        return formatter
    }()

    /// Without a fraction when it is zero, like Android.
    func string(millis: Int64) -> String {
        let fraction = (millis % 1000 + 1000) % 1000
        let seconds = (millis - fraction) / 1000
        let text = formatter.string(from: Date(timeIntervalSince1970: Double(seconds)))
        return fraction == 0 ? text : String(text.dropLast()) + String(format: ".%03lldZ", fraction)
    }

    /// Accepts any number of decimals and any time zone, but not a missing one.
    func millis(_ text: String) -> Int64? {
        var whole = text
        var fraction: Int64 = 0
        if let dot = text.firstIndex(of: ".") {
            let digits = text[text.index(after: dot)...].prefix { ("0"..."9").contains($0) }
            whole = String(text[..<dot]) + String(text[digits.endIndex...])
            fraction = Int64((String(digits) + "000").prefix(3)) ?? 0
        }
        guard let date = formatter.date(from: whole) else { return nil }
        return Int64(date.timeIntervalSince1970.rounded()) * 1000 + fraction
    }
}
