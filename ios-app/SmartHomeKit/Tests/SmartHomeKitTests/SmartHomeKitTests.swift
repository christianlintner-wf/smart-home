import XCTest
@testable import SmartHomeKit

final class SmartHomeKitTests: XCTestCase {
    func testVersionIsNotEmpty() {
        XCTAssertFalse(SmartHomeKit.version.isEmpty)
    }
}
