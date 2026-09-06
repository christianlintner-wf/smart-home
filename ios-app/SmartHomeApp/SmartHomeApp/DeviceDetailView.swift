import SwiftUI
import SmartHomeKit

struct DeviceDetailView: View {
    let device: Device
    @State private var viewModel: DeviceDetailViewModel

    init(device: Device, apiClient: APIClient) {
        self.device = device
        _viewModel = State(initialValue: DeviceDetailViewModel(device: device, apiClient: apiClient))
    }

    var body: some View {
        Form {
            Section("Informationen") {
                LabeledContent("Hersteller", value: device.vendor.rawValue)
                LabeledContent("Typ", value: device.deviceType)
                LabeledContent("Status", value: device.isOnline ? "Online" : "Offline")
            }
            if !viewModel.wifiAssignments.isEmpty {
                Section("WLAN-Zuordnung") {
                    ForEach(viewModel.wifiAssignments, id: \.slot) { assignment in
                        LabeledContent(assignment.slot.rawValue, value: assignment.syncStatus.rawValue)
                    }
                }
            }
        }
        .navigationTitle(device.name)
        .task { await viewModel.load() }
    }
}
