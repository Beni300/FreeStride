import FreeStrideCore
import SwiftUI

/// Saves or discards a paused workout. Closing it leaves the workout paused.
struct SaveWorkoutView: View {
    let workout: LiveWorkout
    let recorder: WorkoutRecorder
    let useMiles: Bool
    /// With the ID of the saved workout.
    let onSaved: @MainActor (UUID) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var title: String
    @State private var sport: SportType
    @State private var hasFailed = false
    @State private var isAskingToDiscard = false

    init(
        workout: LiveWorkout, recorder: WorkoutRecorder, useMiles: Bool,
        onSaved: @escaping @MainActor (UUID) -> Void
    ) {
        self.workout = workout
        self.recorder = recorder
        self.useMiles = useMiles
        self.onSaved = onSaved
        _title = State(initialValue: Self.defaultTitle(for: workout.sport))
        _sport = State(initialValue: workout.sport)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    // The clock of a paused workout stands still, so any time will do
                    let millis = workout.elapsedMillis(now: 0)
                    MetricRow {
                        Metric(
                            title: "label_distance",
                            value: WorkoutFormat.distance(meters: workout.distanceMeters, useMiles: useMiles)
                        )
                        Metric(title: "label_time", value: WorkoutFormat.duration(millis: millis))
                        Metric(
                            title: "label_avg_pace",
                            value: WorkoutFormat.pace(
                                secondsPerKm: workout.averagePaceSecondsPerKm(now: 0), useMiles: useMiles
                            )
                        )
                    }
                }
                Section("label_activity_title") {
                    TextField("label_activity_title", text: $title)
                }
                Section {
                    Picker("label_sport_type", selection: $sport) {
                        ForEach(SportType.allCases, id: \.self) { sport in
                            Label(sport.title, systemImage: sport.icon).tag(sport)
                        }
                    }
                }
                Section {
                    Button("action_discard", role: .destructive) { isAskingToDiscard = true }
                        .confirmationDialog(
                            "Discard this workout? It cannot be restored.", isPresented: $isAskingToDiscard,
                            titleVisibility: .visible
                        ) {
                            Button("action_discard", role: .destructive) {
                                recorder.discard()
                                dismiss()
                            }
                        }
                }
            }
            .navigationTitle("label_save_workout")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("action_cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("action_save", action: save)
                }
            }
            .disabled(recorder.isSaving)
            .alert("error_save_workout", isPresented: $hasFailed) {}
        }
        .interactiveDismissDisabled(recorder.isSaving)
    }

    private func save() {
        let trimmed = self.title.trimmingCharacters(in: .whitespacesAndNewlines)
        let title = trimmed.isEmpty ? Self.defaultTitle(for: sport) : trimmed
        Task {
            do {
                guard let id = try await recorder.save(title: title, sport: sport) else { return }
                onSaved(id)
                dismiss()
            } catch {
                hasFailed = true
            }
        }
    }

    private static func defaultTitle(for sport: SportType) -> String {
        let title = WorkoutFormat.defaultTitle(sport: sport, hour: Calendar.current.component(.hour, from: .now))
        // The English titles are the keys
        return NSLocalizedString(title, comment: "")
    }
}
