import XCTest
@testable import SmartHomeKit

final class ModelDecodingTests: XCTestCase {
    private let decoder: JSONDecoder = {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .smartHomeISO8601
        return decoder
    }()

    func testDecodesDeviceFromBackendJSON() throws {
        let json = """
        {"vendorDeviceId":"abc123","vendor":"SHELLY","name":"Steckdose Wohnzimmer","locationId":1,"zoneId":2,"deviceType":"outlet","isOnline":true,"lastSyncedAt":"2026-09-06T14:32:00.123456Z"}
        """.data(using: .utf8)!

        let device = try decoder.decode(Device.self, from: json)

        XCTAssertEqual(device.vendorDeviceId, "abc123")
        XCTAssertEqual(device.vendor, .shelly)
        XCTAssertEqual(device.name, "Steckdose Wohnzimmer")
        XCTAssertEqual(device.locationId, 1)
        XCTAssertEqual(device.zoneId, 2)
        XCTAssertEqual(device.deviceType, "outlet")
        XCTAssertTrue(device.isOnline)
        XCTAssertNotNil(device.lastSyncedAt)
    }

    func testDecodesDeviceWithWholeSecondTimestamp() throws {
        let json = """
        {"vendorDeviceId":"abc123","vendor":"SHELLY","name":"Steckdose Wohnzimmer","locationId":1,"zoneId":2,"deviceType":"outlet","isOnline":true,"lastSyncedAt":"2026-09-06T14:32:00Z"}
        """.data(using: .utf8)!

        let device = try decoder.decode(Device.self, from: json)

        XCTAssertNotNil(device.lastSyncedAt)
    }

    func testDecodesGoeDeviceWithoutZone() throws {
        let json = """
        {"vendorDeviceId":"123456","vendor":"GOE","name":"Wallbox Garage","locationId":2,"zoneId":null,"deviceType":"wallbox","isOnline":true,"lastSyncedAt":null}
        """.data(using: .utf8)!

        let device = try decoder.decode(Device.self, from: json)

        XCTAssertEqual(device.vendor, .goe)
        XCTAssertNil(device.zoneId)
        XCTAssertNil(device.lastSyncedAt)
    }

    func testDecodesLocationAndZone() throws {
        let locationJSON = """
        {"id":1,"name":"Zuhause"}
        """.data(using: .utf8)!
        let zoneJSON = """
        {"id":10,"locationId":1,"externalRoomId":"room-1","name":"Wohnzimmer"}
        """.data(using: .utf8)!

        let location = try decoder.decode(Location.self, from: locationJSON)
        let zone = try decoder.decode(Zone.self, from: zoneJSON)

        XCTAssertEqual(location, Location(id: 1, name: "Zuhause"))
        XCTAssertEqual(zone, Zone(id: 10, locationId: 1, externalRoomId: "room-1", name: "Wohnzimmer"))
    }

    func testDecodesWifiNetworkAndDeviceWifiAssignment() throws {
        let networkJSON = """
        {"id":5,"locationId":1,"ssid":"Heimnetz-5G","password":"secret","isDefault":true}
        """.data(using: .utf8)!
        let assignmentJSON = """
        {"vendorDeviceId":"abc123","slot":"PRIMARY","wifiNetworkId":5,"enabled":true,"syncStatus":"IN_SYNC","lastSyncedAt":"2026-09-06T14:32:00Z"}
        """.data(using: .utf8)!

        let network = try decoder.decode(WifiNetwork.self, from: networkJSON)
        let assignment = try decoder.decode(DeviceWifiAssignment.self, from: assignmentJSON)

        XCTAssertEqual(network, WifiNetwork(id: 5, locationId: 1, ssid: "Heimnetz-5G", password: "secret", isDefault: true))
        XCTAssertEqual(assignment.slot, .primary)
        XCTAssertEqual(assignment.syncStatus, .inSync)
        XCTAssertEqual(assignment.wifiNetworkId, 5)
    }
}
