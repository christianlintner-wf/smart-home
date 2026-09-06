import SwiftUI
import SmartHomeKit

struct DevicesListView: View {
    let apiClient: APIClient
    @State private var viewModel: DevicesListViewModel

    init(apiClient: APIClient) {
        self.apiClient = apiClient
        _viewModel = State(initialValue: DevicesListViewModel(apiClient: apiClient))
    }

    var body: some View {
        List(viewModel.filteredDevices) { device in
            NavigationLink(value: device) {
                VStack(alignment: .leading) {
                    Text(device.name)
                    Text(device.isOnline ? "Online" : "Offline")
                        .font(.caption)
                        .foregroundStyle(device.isOnline ? .green : .secondary)
                }
            }
        }
        .navigationDestination(for: Device.self) { device in
            DeviceDetailView(device: device, apiClient: apiClient)
        }
        .navigationTitle("Geräte")
        .toolbar {
            Picker("Hersteller", selection: $viewModel.vendorFilter) {
                Text("Alle").tag(DeviceVendor?.none)
                ForEach(DeviceVendor.allCases, id: \.self) { vendor in
                    Text(vendor.rawValue.capitalized).tag(DeviceVendor?.some(vendor))
                }
            }
            .pickerStyle(.segmented)
        }
        .refreshable { await viewModel.load() }
        .task { await viewModel.load() }
        .overlay {
            if let errorMessage = viewModel.errorMessage {
                ContentUnavailableView(errorMessage, systemImage: "wifi.slash")
            }
        }
    }
}
