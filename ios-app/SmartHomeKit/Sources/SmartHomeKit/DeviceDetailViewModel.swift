import Foundation
import Observation

@MainActor
@Observable
public final class DeviceDetailViewModel {
    public let device: Device
    public private(set) var wifiAssignments: [DeviceWifiAssignment] = []
    public private(set) var isLoading = false

    private let apiClient: APIClient

    public init(device: Device, apiClient: APIClient) {
        self.device = device
        self.apiClient = apiClient
    }

    public func load() async {
        isLoading = true
        defer { isLoading = false }
        // Spec "Fehler-/Leerzustände": ein Gerät ohne WLAN-Zuordnung blendet den
        // Abschnitt aus, statt einen Fehler zu zeigen — daher wird ein Fehlschlag
        // hier bewusst verschluckt statt weitergereicht.
        wifiAssignments = (try? await apiClient.deviceWifi(vendorDeviceId: device.vendorDeviceId)) ?? []
    }
}
