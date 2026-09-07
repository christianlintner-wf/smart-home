@testable import SmartHomeKit

final class FakeAPIClient: APIClient, @unchecked Sendable {
    var devicesHandler: (@Sendable (Int?, Int?, DeviceVendor?) async throws -> [Device])?
    var locationsHandler: (@Sendable () async throws -> [Location])?
    var zonesHandler: (@Sendable (Int) async throws -> [Zone])?
    var deviceWifiHandler: (@Sendable (String) async throws -> [DeviceWifiAssignment])?
    var wifiNetworksHandler: (@Sendable (Int) async throws -> [WifiNetwork])?

    func devices(locationId: Int?, zoneId: Int?, vendor: DeviceVendor?) async throws -> [Device] {
        try await devicesHandler?(locationId, zoneId, vendor) ?? []
    }

    func locations() async throws -> [Location] {
        try await locationsHandler?() ?? []
    }

    func zones(locationId: Int) async throws -> [Zone] {
        try await zonesHandler?(locationId) ?? []
    }

    func deviceWifi(vendorDeviceId: String) async throws -> [DeviceWifiAssignment] {
        try await deviceWifiHandler?(vendorDeviceId) ?? []
    }

    func wifiNetworks(locationId: Int) async throws -> [WifiNetwork] {
        try await wifiNetworksHandler?(locationId) ?? []
    }
}
