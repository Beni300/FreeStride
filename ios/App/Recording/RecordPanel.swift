import FreeStrideCore
import SwiftUI

/// The live figures and the buttons that record.
struct RecordPanel: View {
    let recorder: WorkoutRecorder
    let useMiles: Bool
    /// False after the access to the location was lost.
    let canRecord: Bool
    @Binding var sport: SportType
    let finish: @MainActor () -> Void

    @ScaledMetric(relativeTo: .largeTitle) var distanceSize = 52.0

    var body: some View {
        VStack(spacing: 16) {
            if let workout = recorder.workout {
                // The sentences without a key are only in English so far (porting plan, open question 16)
                if recorder.wasInterrupted {
                    Text("FreeStride was closed during this workout. Resume or finish it.")
                        .font(.subheadline)
                        .multilineTextAlignment(.center)
                }
                figures(of: workout)
                if !canRecord {
                    VStack {
                        Text("permission_location_title").font(.subheadline)
                        Link("Open Settings", destination: .appSettings)
                    }
                }
                buttons(for: workout.status)
            } else {
                Picker("label_sport_type", selection: $sport) {
                    ForEach(SportType.allCases, id: \.self) { sport in
                        Label(sport.title, systemImage: sport.icon).tag(sport)
                    }
                }
                Button { recorder.start(sport: sport) } label: {
                    label("action_start", icon: "play.fill")
                }
                .buttonStyle(ProminentButtonStyle())
                .disabled(!canRecord)
            }
        }
        .padding()
        .frame(maxWidth: .infinity)
        .background(.regularMaterial, in: .rect(cornerRadius: Theme.current.radii.large))
        .sensoryFeedback(.impact, trigger: recorder.workout?.status)
    }

    private func figures(of workout: LiveWorkout) -> some View {
        VStack(spacing: 12) {
            Metric(
                title: "label_distance",
                value: WorkoutFormat.distance(meters: workout.distanceMeters, useMiles: useMiles),
                font: .system(size: distanceSize, weight: .heavy)
            )
            HStack(alignment: .top) {
                // Ticks when a second of the workout is full
                let start = Date.now.addingTimeInterval(-Double(recorder.elapsedMillis) / 1000)
                TimelineView(.periodic(from: start, by: 1)) { _ in
                    Metric(title: "label_time", value: WorkoutFormat.duration(millis: recorder.elapsedMillis))
                }
                if workout.sport.isWinterSport {
                    Metric(title: "label_runs", value: "\(workout.runsCount)")
                    Metric(
                        title: "label_vertical_drop",
                        value: WorkoutFormat.elevation(meters: workout.verticalDropMeters, useMiles: useMiles)
                    )
                } else {
                    Metric(
                        title: "label_current_pace",
                        value: WorkoutFormat.pace(secondsPerKm: workout.paceSecondsPerKm, useMiles: useMiles)
                    )
                }
            }
        }
    }

    private func buttons(for status: TrackingStatus) -> some View {
        HStack(spacing: 12) {
            if status == .paused {
                Button { recorder.resume() } label: { label("action_resume", icon: "play.fill") }
                    .buttonStyle(ProminentButtonStyle())
                    .disabled(!canRecord)
            } else {
                Button { recorder.pause() } label: { label("action_pause", icon: "pause.fill") }
                    .buttonStyle(ProminentButtonStyle())
            }
            Button(action: finish) { label("action_finish", icon: "stop.fill") }
                .buttonStyle(ProminentButtonStyle(isFilled: false))
        }
    }

    private func label(_ title: LocalizedStringKey, icon: String) -> some View {
        Label(title, systemImage: icon)
            .lineLimit(1)
            .minimumScaleFactor(0.6)
            .frame(maxWidth: .infinity)
    }
}

/// One figure with its name.
struct Metric: View {
    let title: LocalizedStringKey
    let value: String
    var font = Font.title2.weight(.bold)

    var body: some View {
        VStack(spacing: 2) {
            Text(verbatim: value)
                .font(font.monospacedDigit())
                .lineLimit(1)
                .minimumScaleFactor(0.5)
            Text(title)
                .font(.caption)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.updatesFrequently)
    }
}
