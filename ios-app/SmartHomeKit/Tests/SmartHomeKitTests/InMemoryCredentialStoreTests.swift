import XCTest
@testable import SmartHomeKit

final class InMemoryCredentialStoreTests: XCTestCase {
    func testStartsEmptyByDefault() {
        let store = InMemoryCredentialStore()
        XCTAssertNil(store.load())
    }

    func testSaveThenLoadReturnsSameCredentials() throws {
        let store = InMemoryCredentialStore()
        let credentials = Credentials(serverURL: URL(string: "https://smarthome.example.com")!, username: "api", password: "secret")

        try store.save(credentials)

        XCTAssertEqual(store.load(), credentials)
    }

    func testClearRemovesStoredCredentials() throws {
        let store = InMemoryCredentialStore()
        try store.save(Credentials(serverURL: URL(string: "https://smarthome.example.com")!, username: "api", password: "secret"))

        store.clear()

        XCTAssertNil(store.load())
    }

    func testInitialCredentialsArePreloaded() {
        let credentials = Credentials(serverURL: URL(string: "https://smarthome.example.com")!, username: "api", password: "secret")
        let store = InMemoryCredentialStore(initial: credentials)

        XCTAssertEqual(store.load(), credentials)
    }
}
