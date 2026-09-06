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

    func testAccessGroupDefaultsToNilAndDoesNotAffectPlainUsage() throws {
        // No accessGroup given: behaves exactly like before (kSecAttrAccessGroup
        // absent from the query). This is the shape used by every other test
        // in this file and must keep working once the parameter exists.
        let plainStore = KeychainCredentialStore(service: "com.smarthome.app.tests.accessgroup")
        defer { plainStore.clear() }
        let credentials = Credentials(serverURL: URL(string: "https://smarthome.example.com")!, username: "api", password: "secret")

        try plainStore.save(credentials)

        XCTAssertEqual(plainStore.load(), credentials)
    }

    func testAccessGroupParameterDoesNotCrashWhenProvided() {
        // A real access group requires a `keychain-access-groups` entitlement
        // this `swift test` binary doesn't have, so save() is expected to fail
        // with errSecMissingEntitlement here. load() must still degrade
        // gracefully (return nil) rather than crash.
        let groupStore = KeychainCredentialStore(service: "com.smarthome.app.tests.accessgroup2", accessGroup: "com.smarthome.shared")

        XCTAssertNil(groupStore.load())
    }
}
