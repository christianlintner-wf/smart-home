import Foundation
import Observation

@MainActor
@Observable
public final class DevicesListViewModel {
    public private(set) var devices: [Device] = []
    public private(set) var isLoading = false
    public var errorMessage: String?
    public var vendorFilter: DeviceVendor?
    public var didReceiveUnauthorized = false

    private let apiClient: APIClient

    public init(apiClient: APIClient) {
        self.apiClient = apiClient
    }

    public func load() async {
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }
        do {
            devices = try await apiClient.devices(locationId: nil, zoneId: nil, vendor: nil)
        } catch APIError.unauthorized {
            didReceiveUnauthorized = true
        } catch {
            errorMessage = "Geräte konnten nicht geladen werden."
        }
    }

    public var filteredDevices: [Device] {
        guard let vendorFilter else { return devices }
        return devices.filter { $0.vendor == vendorFilter }
    }
}
