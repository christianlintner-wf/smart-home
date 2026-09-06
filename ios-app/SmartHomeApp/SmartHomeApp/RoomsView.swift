import SwiftUI
import SmartHomeKit

struct RoomsView: View {
    let apiClient: APIClient
    @State private var viewModel: RoomsViewModel

    init(apiClient: APIClient) {
        self.apiClient = apiClient
        _viewModel = State(initialValue: RoomsViewModel(apiClient: apiClient))
    }

    var body: some View {
        List(viewModel.locationsWithZones) { entry in
            Section(entry.location.name) {
                ForEach(entry.zones) { zone in
                    Text(zone.name)
                }
            }
        }
        .navigationTitle("Räume")
        .refreshable { await viewModel.load() }
        .task { await viewModel.load() }
        .overlay {
            if let errorMessage = viewModel.errorMessage {
                ContentUnavailableView(errorMessage, systemImage: "house.slash")
            }
        }
    }
}
