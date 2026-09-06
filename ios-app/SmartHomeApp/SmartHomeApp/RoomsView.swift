import SwiftUI
import SmartHomeKit

struct RoomsView: View {
    let apiClient: APIClient
    @State private var viewModel: RoomsViewModel
    var onUnauthorized: () -> Void

    init(apiClient: APIClient, onUnauthorized: @escaping () -> Void = {}) {
        self.apiClient = apiClient
        self.onUnauthorized = onUnauthorized
        _viewModel = State(initialValue: RoomsViewModel(apiClient: apiClient))
    }

    var body: some View {
        List(viewModel.locationsWithZones) { entry in
            Section(entry.location.name) {
                ForEach(entry.zones) { zone in
                    HStack {
                        Text(zone.name)
                        Spacer()
                        if let count = viewModel.zoneDeviceCounts[zone.id] {
                            Text("\(count) Geräte")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                }
            }
        }
        .navigationTitle("Räume")
        .toolbar {
            #if os(macOS)
            ToolbarItem {
                Button {
                    Task { await viewModel.load() }
                } label: {
                    Label("Aktualisieren", systemImage: "arrow.clockwise")
                }
            }
            #endif
        }
        .refreshable { await viewModel.load() }
        .task { await viewModel.load() }
        .onChange(of: viewModel.didReceiveUnauthorized) { _, didReceiveUnauthorized in
            if didReceiveUnauthorized { onUnauthorized() }
        }
        .overlay {
            if let errorMessage = viewModel.errorMessage {
                ContentUnavailableView {
                    Label(errorMessage, systemImage: "house.slash")
                } actions: {
                    Button("Erneut versuchen") { Task { await viewModel.load() } }
                }
            } else if !viewModel.isLoading && viewModel.locationsWithZones.isEmpty {
                ContentUnavailableView("Keine Räume gefunden", systemImage: "house")
            }
        }
    }
}
