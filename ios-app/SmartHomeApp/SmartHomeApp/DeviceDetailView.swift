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
                LabeledContent("Raum", value: viewModel.zoneName ?? device.zoneId.map(String.init) ?? "–")
                LabeledContent("Standort", value: viewModel.locationName ?? device.locationId.map(String.init) ?? "–")
                LabeledContent("Letzte Synchronisierung", value: device.lastSyncedAt.map { $0.formatted(date: .abbreviated, time: .shortened) } ?? "–")
            }
            if !viewModel.wifiAssignments.isEmpty {
                Section("WLAN-Zuordnung") {
                    ForEach(viewModel.wifiAssignments, id: \.slot) { assignment in
                        LabeledContent(assignment.slot.rawValue, value: wifiValue(for: assignment))
                    }
                }
            }
        }
        .navigationTitle(device.name)
        .task { await viewModel.load() }
    }

    private func wifiValue(for assignment: DeviceWifiAssignment) -> String {
        // Resolve the assigned WLAN network's name when it's already loaded;
        // otherwise fall back to the raw sync status (Finding 7 — no
        // additional network call is made here beyond what
        // DeviceDetailViewModel already fetches).
        if let wifiNetworkId = assignment.wifiNetworkId,
           let network = viewModel.wifiNetworksById[wifiNetworkId] {
            return "\(network.ssid) · \(assignment.syncStatus.rawValue)"
        }
        return assignment.syncStatus.rawValue
    }
}
