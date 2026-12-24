import Foundation

public enum WorkoutFormat {
    public static let metersPerKilometer = 1000.0
    public static let metersPerMile = 1609.344
    public static let feetPerMeter = 3.28084

    public static func metersPerUnit(useMiles: Bool) -> Double {
        useMiles ? metersPerMile : metersPerKilometer
    }

    public static func distanceUnit(useMiles: Bool) -> String { useMiles ? "mi" : "km" }
    public static func paceUnit(useMiles: Bool) -> String { useMiles ? "/mi" : "/km" }
    public static func elevationUnit(useMiles: Bool) -> String { useMiles ? "ft" : "m" }
    public static func speedUnit(useMiles: Bool) -> String { useMiles ? "mph" : "km/h" }

    public static func distance(
        meters: Double, useMiles: Bool, includeUnit: Bool = true, locale: Locale = .autoupdatingCurrent
    ) -> String {
        let value = number(max(0, meters) / metersPerUnit(useMiles: useMiles), decimals: 2, locale: locale)
        return includeUnit ? "\(value) \(distanceUnit(useMiles: useMiles))" : value
    }

    /// Without a unit, for charts and tiles.
    public static func compactDistance(
        meters: Double, useMiles: Bool, locale: Locale = .autoupdatingCurrent
    ) -> String {
        let value = max(0, meters) / metersPerUnit(useMiles: useMiles)
        return number(value, decimals: value >= 100 ? 0 : 1, locale: locale)
    }

    /// `5:07` minutes are written `05:07`; hours appear only when there are any.
    public static func duration(millis: Int64) -> String {
        let total = max(0, millis / 1000)
        let (hours, minutes, seconds) = (total / 3600, total % 3600 / 60, total % 60)
        return hours > 0
            ? String(format: "%lld:%02lld:%02lld", hours, minutes, seconds)
            : String(format: "%02lld:%02lld", minutes, seconds)
    }

    public static func pace(secondsPerKm: Double, useMiles: Bool, includeUnit: Bool = true) -> String {
        var text = "--:--"
        if secondsPerKm > 0, secondsPerKm <= 3600 {
            let perUnit = secondsPerKm * metersPerUnit(useMiles: useMiles) / metersPerKilometer
            let seconds = Int64((perUnit + 0.5).rounded(.down))
            text = String(format: "%lld:%02lld", seconds / 60, seconds % 60)
        }
        return includeUnit ? "\(text) \(paceUnit(useMiles: useMiles))" : text
    }

    public static func elevation(
        meters: Double, useMiles: Bool, locale: Locale = .autoupdatingCurrent
    ) -> String {
        let value = useMiles ? meters * feetPerMeter : meters
        let rounded = number((value + 0.5).rounded(.down), decimals: 0, locale: locale)
        return "\(rounded) \(elevationUnit(useMiles: useMiles))"
    }

    /// Km/h or mph for one meter per second.
    public static func speedPerMps(useMiles: Bool) -> Double { useMiles ? 2.236936 : 3.6 }

    public static func speed(
        metersPerSecond: Double, useMiles: Bool, locale: Locale = .autoupdatingCurrent
    ) -> String {
        speed(metersPerSecond * speedPerMps(useMiles: useMiles), useMiles: useMiles, locale: locale)
    }

    /// `value` is already in km/h or mph.
    public static func speed(
        _ value: Double, useMiles: Bool, locale: Locale = .autoupdatingCurrent
    ) -> String {
        "\(number(max(0, value), decimals: 1, locale: locale)) \(speedUnit(useMiles: useMiles))"
    }

    /// English on every device, as on Android.
    public static func defaultTitle(sport: SportType, hour: Int) -> String {
        let period = switch hour {
        case 4...11: "Morning"
        case 12...16: "Afternoon"
        case 17...20: "Evening"
        default: "Night"
        }
        return "\(period) \(sport.displayName)"
    }

    public static func safeFileName(_ title: String) -> String {
        let words = title.lowercased().unicodeScalars.split { scalar in
            !("a"..."z").contains(scalar) && !("0"..."9").contains(scalar)
        }
        return words.isEmpty ? "freestride_activity" : words.map { String($0) }.joined(separator: "_")
    }

    private static func number(_ value: Double, decimals: Int, locale: Locale) -> String {
        value.formatted(.number.precision(.fractionLength(decimals)).locale(locale))
    }
}
