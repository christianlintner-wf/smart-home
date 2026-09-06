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
}
