import XCTest
@testable import SmartHomeKit

@MainActor
final class DeviceDetailViewModelTests: XCTestCase {
    private let device = Device(vendorDeviceId: "abc", vendor: .shelly, name: "Steckdose", locationId: 1, zoneId: 1, deviceType: "outlet", isOnline: true, lastSyncedAt: nil)

    func testLoadPopulatesWifiAssignments() async {
        let fake = FakeAPIClient()
        let assignment = DeviceWifiAssignment(vendorDeviceId: "abc", slot: .primary, wifiNetworkId: 1, enabled: true, syncStatus: .inSync, lastSyncedAt: nil)
        fake.deviceWifiHandler = { vendorDeviceId in
            XCTAssertEqual(vendorDeviceId, "abc")
            return [assignment]
        }

        let viewModel = DeviceDetailViewModel(device: device, apiClient: fake)
        await viewModel.load()

        XCTAssertEqual(viewModel.wifiAssignments, [assignment])
    }

    func testLoadHidesSectionInsteadOfSurfacingErrorOnFailure() async {
        let fake = FakeAPIClient()
        fake.deviceWifiHandler = { _ in throw APIError.http(status: 404) }

        let viewModel = DeviceDetailViewModel(device: device, apiClient: fake)
        await viewModel.load()

        XCTAssertEqual(viewModel.wifiAssignments, [])
    }

    func testLoadResolvesZoneLocationAndWifiNetworkNames() async {
        let fake = FakeAPIClient()
        let location = Location(id: 1, name: "Zuhause")
        let zone = Zone(id: 1, locationId: 1, externalRoomId: nil, name: "Wohnzimmer")
        let network = WifiNetwork(id: 5, locationId: 1, ssid: "Heimnetz-5G", password: "secret", isDefault: true)
        fake.locationsHandler = { [location] }
        fake.zonesHandler = { locationId in
            XCTAssertEqual(locationId, 1)
            return [zone]
        }
        fake.wifiNetworksHandler = { _ in [network] }

        let viewModel = DeviceDetailViewModel(device: device, apiClient: fake)
        await viewModel.load()

        XCTAssertEqual(viewModel.locationName, "Zuhause")
        XCTAssertEqual(viewModel.zoneName, "Wohnzimmer")
        XCTAssertEqual(viewModel.wifiNetworksById[5]?.ssid, "Heimnetz-5G")
    }

    func testLoadLeavesResolvedNamesNilWhenDeviceHasNoLocation() async {
        let unassignedDevice = Device(vendorDeviceId: "xyz", vendor: .goe, name: "Wallbox", locationId: nil, zoneId: nil, deviceType: "wallbox", isOnline: true, lastSyncedAt: nil)
        let fake = FakeAPIClient()

        let viewModel = DeviceDetailViewModel(device: unassignedDevice, apiClient: fake)
        await viewModel.load()

        XCTAssertNil(viewModel.locationName)
        XCTAssertNil(viewModel.zoneName)
        XCTAssertTrue(viewModel.wifiNetworksById.isEmpty)
    }
}
