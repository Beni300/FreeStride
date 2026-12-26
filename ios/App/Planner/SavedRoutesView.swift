import CoreTransferable
import FreeStrideCore
import SwiftUI
import UniformTypeIdentifiers

/// Opens, follows, shares and deletes saved routes, and imports others.
struct SavedRoutesView: View {
    let planner: RoutePlanner
    let useMiles: Bool
    let follow: @MainActor (PlannedRoute) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var isImporting = false
    @State private var exported: PlannedRoute?
    @State private var deleted: PlannedRoute?

    var body: some View {
        NavigationStack {
            Group {
                if planner.routes.isEmpty {
                    ContentUnavailableView("routes_empty", systemImage: "bookmark")
                } else {
                    List(planner.routes) { route in
                        row(of: route)
                    }
                }
            }
            .navigationTitle("label_saved_routes")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button { dismiss() } label: { Image(systemName: "xmark") }.accessibilityLabel("action_back")
                }
                ToolbarItem(placement: .primaryAction) {
                    Button("action_import_gpx") { isImporting = true }
                }
            }
            // Many apps do not know the type of GPX files, so the last one lets any file through
            .fileImporter(isPresented: $isImporting, allowedContentTypes: [.gpx, .xml, .data]) { result in
                guard case .success(let url) = result else { return }
                Task {
                    let data = await Self.read(url) ?? Data()
                    let name = NSLocalizedString("action_import_gpx", comment: "")
                    if await planner.importGpx(data, fallbackName: name) { dismiss() }
                }
            }
        }
        .fileExporter(
            isPresented: Binding { exported != nil } set: { if !$0 { exported = nil } },
            item: exported.map { GpxFile(route: $0) }, contentTypes: [.gpx],
            defaultFilename: exported.map { WorkoutFormat.safeFileName($0.name) }
        ) { _ in exported = nil }
        .alert(
            "action_delete", isPresented: Binding { deleted != nil } set: { if !$0 { deleted = nil } },
            presenting: deleted
        ) { route in
            Button("action_delete", role: .destructive) {
                Task { await planner.delete(route) }
            }
            Button("action_cancel", role: .cancel) {}
        } message: { route in
            Text(verbatim: route.name)
        }
        .plannerError(of: planner, isActive: true)
    }

    private func row(of route: PlannedRoute) -> some View {
        HStack(spacing: 12) {
            Button {
                planner.open(route)
                dismiss()
            } label: {
                HStack(spacing: 12) {
                    RouteThumbnail(encodedPolyline: RouteCodec.encodePoints(route.points))
                    VStack(alignment: .leading, spacing: 4) {
                        Text(verbatim: route.name).font(.headline).lineLimit(2)
                        HStack(spacing: 4) {
                            Text(route.sport.title)
                            Text(verbatim: "· \(figures(of: route))")
                        }
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                    }
                    Spacer(minLength: 0)
                }
                .contentShape(.rect)
                .accessibilityElement(children: .combine)
            }
            .buttonStyle(.plain)
            Button { follow(route) } label: {
                Image(systemName: "location.north.fill").foregroundStyle(.tint).frame(width: 36, height: 44)
            }
            .buttonStyle(.borderless)
            .accessibilityLabel("action_follow_route")
            Menu {
                ShareLink(item: GpxFile(route: route), preview: SharePreview(route.name)) {
                    Label("action_share", systemImage: "square.and.arrow.up")
                }
                Button { exported = route } label: {
                    Label("action_export_gpx", systemImage: "square.and.arrow.down")
                }
                Button(role: .destructive) { deleted = route } label: { Label("action_delete", systemImage: "trash") }
            } label: {
                Image(systemName: "ellipsis").frame(width: 36, height: 44)
            }
            .accessibilityLabel("action_more")
        }
        .swipeActions {
            // Without the destructive role, which would hide the row before the question is answered
            Button { deleted = route } label: { Label("action_delete", systemImage: "trash") }.tint(.red)
        }
    }

    private func figures(of route: PlannedRoute) -> String {
        let distance = WorkoutFormat.distance(meters: route.distanceMeters, useMiles: useMiles)
        if route.elevations.isEmpty { return distance }
        return "\(distance) · +\(WorkoutFormat.elevation(meters: route.elevationGainMeters, useMiles: useMiles))"
    }

    /// Not on the main thread: the file can be large, or still in iCloud.
    private nonisolated static func read(_ url: URL) async -> Data? {
        let isScoped = url.startAccessingSecurityScopedResource()
        defer { if isScoped { url.stopAccessingSecurityScopedResource() } }
        return try? Data(contentsOf: url)
    }
}

/// Written only once it is shared or exported.
struct GpxFile: Transferable {
    let route: PlannedRoute

    static var transferRepresentation: some TransferRepresentation {
        // TODO(ios-port): pass the privacy zones, once they can be set
        DataRepresentation(exportedContentType: .gpx) { file in Data(file.route.gpx(zones: []).utf8) }
            .suggestedFileName { "\(WorkoutFormat.safeFileName($0.route.name)).gpx" }
    }
}

extension UTType {
    static let gpx = UTType(importedAs: "com.topografix.gpx")
}
