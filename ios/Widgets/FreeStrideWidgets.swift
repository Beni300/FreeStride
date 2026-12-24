import SwiftUI
import WidgetKit

@main
struct FreeStrideWidgets: WidgetBundle {
    var body: some Widget {
        QuickStartWidget()
    }
}

// TODO(ios-port): weekly totals and streak (FreeStrideGlanceWidget.kt) need the App Group snapshot.
/// Opens the Record tab.
struct QuickStartWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "QuickStart", provider: QuickStartProvider()) { _ in
            Label {
                Text(verbatim: "FreeStride")
            } icon: {
                Image(systemName: "figure.run")
            }
            .widgetURL(URL(string: "freestride://record"))
            .containerBackground(.background, for: .widget)
        }
        .configurationDisplayName(Text(verbatim: "FreeStride"))
        .supportedFamilies([.systemSmall])
    }
}

struct QuickStartEntry: TimelineEntry {
    let date: Date
}

struct QuickStartProvider: TimelineProvider {
    func placeholder(in context: Context) -> QuickStartEntry {
        QuickStartEntry(date: .now)
    }

    func getSnapshot(in context: Context, completion: @escaping (QuickStartEntry) -> Void) {
        completion(QuickStartEntry(date: .now))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<QuickStartEntry>) -> Void) {
        completion(Timeline(entries: [QuickStartEntry(date: .now)], policy: .never))
    }
}
