import XCTest
@testable import SmartHomeKit

@MainActor
final class RoomsViewModelTests: XCTestCase {
    func testLoadGroupsZonesByLocation() async {
        let fake = FakeAPIClient()
        let home = Location(id: 1, name: "Zuhause")
        let livingRoom = Zone(id: 10, locationId: 1, externalRoomId: nil, name: "Wohnzimmer")
        fake.locationsHandler = { [home] }
        fake.zonesHandler = { locationId in
            XCTAssertEqual(locationId, 1)
            return [livingRoom]
        }

        let viewModel = RoomsViewModel(apiClient: fake)
        await viewModel.load()

        XCTAssertEqual(viewModel.locationsWithZones, [LocationWithZones(location: home, zones: [livingRoom])])
        XCTAssertNil(viewModel.errorMessage)
    }

    func testLoadSetsErrorMessageOnFailure() async {
        let fake = FakeAPIClient()
        fake.locationsHandler = { throw APIError.transport }

        let viewModel = RoomsViewModel(apiClient: fake)
        await viewModel.load()

        XCTAssertEqual(viewModel.locationsWithZones, [])
        XCTAssertEqual(viewModel.errorMessage, "Räume konnten nicht geladen werden.")
    }

    func testLoadPopulatesZoneDeviceCounts() async {
        let fake = FakeAPIClient()
        let home = Location(id: 1, name: "Zuhause")
        let livingRoom = Zone(id: 10, locationId: 1, externalRoomId: nil, name: "Wohnzimmer")
        let device = Device(vendorDeviceId: "abc", vendor: .shelly, name: "Steckdose", locationId: 1, zoneId: 10, deviceType: "outlet", isOnline: true, lastSyncedAt: nil)
        fake.locationsHandler = { [home] }
        fake.zonesHandler = { _ in [livingRoom] }
        fake.devicesHandler = { _, zoneId, _ in
            XCTAssertEqual(zoneId, 10)
            return [device]
        }

        let viewModel = RoomsViewModel(apiClient: fake)
        await viewModel.load()

        XCTAssertEqual(viewModel.zoneDeviceCounts[10], 1)
    }

    func testLoadSetsDidReceiveUnauthorizedOnUnauthorizedError() async {
        let fake = FakeAPIClient()
        fake.locationsHandler = { throw APIError.unauthorized }

        let viewModel = RoomsViewModel(apiClient: fake)
        await viewModel.load()

        XCTAssertTrue(viewModel.didReceiveUnauthorized)
        XCTAssertNil(viewModel.errorMessage)
    }
}
