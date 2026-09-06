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
}
