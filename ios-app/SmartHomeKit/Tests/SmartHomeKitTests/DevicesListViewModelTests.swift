import XCTest
@testable import SmartHomeKit

@MainActor
final class DevicesListViewModelTests: XCTestCase {
    private let device = Device(vendorDeviceId: "abc", vendor: .shelly, name: "Steckdose", locationId: 1, zoneId: 1, deviceType: "outlet", isOnline: true, lastSyncedAt: nil)

    func testLoadPopulatesDevicesOnSuccess() async {
        let fake = FakeAPIClient()
        fake.devicesHandler = { _, _, _ in [self.device] }

        let viewModel = DevicesListViewModel(apiClient: fake)
        await viewModel.load()

        XCTAssertEqual(viewModel.devices, [device])
        XCTAssertNil(viewModel.errorMessage)
        XCTAssertFalse(viewModel.isLoading)
    }

    func testLoadSetsErrorMessageOnFailure() async {
        let fake = FakeAPIClient()
        fake.devicesHandler = { _, _, _ in throw APIError.transport }

        let viewModel = DevicesListViewModel(apiClient: fake)
        await viewModel.load()

        XCTAssertEqual(viewModel.devices, [])
        XCTAssertEqual(viewModel.errorMessage, "Geräte konnten nicht geladen werden.")
    }

    func testLoadSetsDidReceiveUnauthorizedOnUnauthorizedError() async {
        let fake = FakeAPIClient()
        fake.devicesHandler = { _, _, _ in throw APIError.unauthorized }

        let viewModel = DevicesListViewModel(apiClient: fake)
        await viewModel.load()

        XCTAssertTrue(viewModel.didReceiveUnauthorized)
        XCTAssertNil(viewModel.errorMessage)
    }

    func testFilteredDevicesFiltersByVendor() async {
        let goeDevice = Device(vendorDeviceId: "goe1", vendor: .goe, name: "Wallbox", locationId: 1, zoneId: nil, deviceType: "wallbox", isOnline: true, lastSyncedAt: nil)
        let fake = FakeAPIClient()
        fake.devicesHandler = { _, _, _ in [self.device, goeDevice] }

        let viewModel = DevicesListViewModel(apiClient: fake)
        await viewModel.load()
        viewModel.vendorFilter = .goe

        XCTAssertEqual(viewModel.filteredDevices, [goeDevice])
    }
}
