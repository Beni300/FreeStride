import Charts
import FreeStrideCore
import SwiftUI

/// Totals and records of the saved workouts.
struct StatsView: View {
    let library: WorkoutLibrary
    let useMiles: Bool

    @Environment(\.locale) private var locale
    @Environment(\.accent) private var accent
    @State private var sport: SportType?
    @State private var showsMonths = false

    var body: some View {
        Group {
            if let activities = library.activities {
                if activities.isEmpty {
                    ContentUnavailableView(
                        "feed_empty_title", systemImage: "chart.bar", description: Text("feed_empty_body")
                    )
                } else {
                    list(of: activities)
                }
            } else {
                LoadingView(library: library)
            }
        }
        .navigationTitle("nav_stats")
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                SportFilterMenu(sport: $sport)
            }
        }
    }

    private func list(of activities: [Activity]) -> some View {
        let shown = activities.filter { sport == nil || $0.sport == sport }
        let periods = PeriodTotals.last(6, showsMonths ? .month : .weekOfYear, of: shown)
        return List {
            Section("label_all_time_totals") {
                totals(WorkoutTotals(shown))
            }
            Section {
                Picker("Period", selection: $showsMonths) {
                    Text("Weeks").tag(false)
                    Text("Months").tag(true)
                }
                .pickerStyle(.segmented)
                chart(of: periods)
                ForEach(periods.reversed()) { period in
                    row(for: period)
                }
            }
            Section("label_personal_records") {
                ForEach(records(all: activities, filtered: shown)) { record in
                    LabeledContent {
                        Text(verbatim: record.value).font(.headline.monospacedDigit())
                    } label: {
                        Text(record.title)
                        Text(verbatim: record.workout)
                    }
                }
            }
        }
    }

    private func totals(_ totals: WorkoutTotals) -> some View {
        VStack(spacing: 16) {
            MetricRow {
                Metric(title: "label_total_distance", value: distance(totals.distanceMeters))
                Metric(title: "label_total_time", value: WorkoutFormat.duration(millis: totals.durationMillis))
            }
            MetricRow {
                Metric(title: "label_workouts", value: totals.count.formatted())
                Metric(
                    title: "label_elev_gain",
                    value: WorkoutFormat.elevation(meters: totals.elevationGainMeters, useMiles: useMiles)
                )
            }
        }
        .padding(.vertical, 8)
    }

    /// The rows below it have the same values, so VoiceOver skips it.
    private func chart(of periods: [PeriodTotals]) -> some View {
        let unit = useMiles ? "mi" : "km"
        let metersPerUnit = useMiles ? 1609.344 : 1000.0
        return Chart(periods) { period in
            BarMark(
                x: .value("Period", shortName(of: period)),
                y: .value("label_distance", period.totals.distanceMeters / metersPerUnit),
                width: .ratio(0.5)
            )
            .foregroundStyle(accent.primary)
            .cornerRadius(4)
        }
        .chartYAxisLabel(unit)
        .frame(height: 180)
        .padding(.vertical, 8)
        // The names below the bars would run into each other
        .dynamicTypeSize(...DynamicTypeSize.xLarge)
        .accessibilityHidden(true)
    }

    private func row(for period: PeriodTotals) -> some View {
        LabeledContent {
            VStack(alignment: .trailing) {
                Text(verbatim: distance(period.totals.distanceMeters)).font(.headline)
                Text(verbatim: WorkoutFormat.duration(millis: period.totals.durationMillis)).font(.subheadline)
            }
            .monospacedDigit()
        } label: {
            Text(verbatim: name(of: period))
            Text(verbatim: String.localizedStringWithFormat(
                NSLocalizedString("workouts_count", comment: ""), period.totals.count
            ))
        }
        .accessibilityElement(children: .combine)
    }

    private func shortName(of period: PeriodTotals) -> String {
        let style = Date.FormatStyle(locale: locale).month(.abbreviated)
        return period.interval.start.formatted(showsMonths ? style : style.day())
    }

    private func name(of period: PeriodTotals) -> String {
        if showsMonths {
            return period.interval.start.formatted(Date.FormatStyle(locale: locale).month(.wide).year())
        }
        // The period ends at midnight, which already is the next week
        let lastDay = period.interval.end.addingTimeInterval(-1)
        return (period.interval.start..<lastDay)
            .formatted(Date.IntervalFormatStyle(locale: locale).month(.abbreviated).day())
    }

    private func distance(_ meters: Double) -> String {
        WorkoutFormat.distance(meters: meters, useMiles: useMiles)
    }

    private struct RecordRow: Identifiable {
        let id: Int
        let title: LocalizedStringKey
        let value: String
        let workout: String
    }

    /// Without those that no workout has reached yet.
    private func records(all: [Activity], filtered: [Activity]) -> [RecordRow] {
        let records = PersonalRecords(all: all, filtered: filtered)
        func time(_ seconds: Double) -> String { WorkoutFormat.duration(millis: Int64(seconds * 1000)) }
        func height(_ meters: Double) -> String { WorkoutFormat.elevation(meters: meters, useMiles: useMiles) }
        let rows: [(LocalizedStringKey, PersonalRecords.Record?, (Double) -> String)] = [
            ("pr_longest_run", records.longestRunMeters, { distance($0) }),
            ("pr_longest_ride", records.longestRideMeters, { distance($0) }),
            ("pr_fastest_pace", records.fastestPaceSecondsPerKm, { pace in
                WorkoutFormat.pace(secondsPerKm: pace, useMiles: useMiles)
            }),
            ("pr_biggest_climb", records.biggestClimbMeters, { height($0) }),
            ("pr_fastest_1k", records.fastest1kSeconds, { time($0) }),
            ("pr_fastest_5k", records.fastest5kSeconds, { time($0) }),
            ("pr_fastest_10k", records.fastest10kSeconds, { time($0) }),
            ("pr_max_ski_vert", records.biggestSkiVerticalMeters, { height($0) }),
            ("pr_max_downhill_speed", records.maxDownhillSpeedMps, { speed in
                WorkoutFormat.speed(metersPerSecond: speed, useMiles: useMiles)
            }),
        ]
        return rows.enumerated().compactMap { index, row in
            guard let record = row.1, record.value > 0 else { return nil }
            return RecordRow(id: index, title: row.0, value: row.2(record.value), workout: record.title)
        }
    }
}
