import XCTest
@testable import SmartHomeKit

final class KeychainCredentialStoreTests: XCTestCase {
    private let store = KeychainCredentialStore(service: "com.smarthome.app.tests")

    override func tearDown() {
        store.clear()
        super.tearDown()
    }

    func testLoadReturnsNilWhenNothingStored() {
        store.clear()
        XCTAssertNil(store.load())
    }

    func testSaveThenLoadReturnsSameCredentials() throws {
        let credentials = Credentials(serverURL: URL(string: "https://smarthome.example.com")!, username: "api", password: "secret")

        try store.save(credentials)

        XCTAssertEqual(store.load(), credentials)
    }

    func testSaveOverwritesPreviouslyStoredCredentials() throws {
        try store.save(Credentials(serverURL: URL(string: "https://smarthome.example.com")!, username: "api", password: "old"))
        try store.save(Credentials(serverURL: URL(string: "https://smarthome.example.com")!, username: "api", password: "new"))

        XCTAssertEqual(store.load()?.password, "new")
    }

    func testClearRemovesStoredCredentials() throws {
        try store.save(Credentials(serverURL: URL(string: "https://smarthome.example.com")!, username: "api", password: "secret"))

        store.clear()

        XCTAssertNil(store.load())
    }
}
