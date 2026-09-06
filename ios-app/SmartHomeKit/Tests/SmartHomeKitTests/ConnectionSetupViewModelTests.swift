import XCTest
@testable import SmartHomeKit

private final class FailingCredentialStore: CredentialStore, @unchecked Sendable {
    func load() -> Credentials? { nil }
    func save(_ credentials: Credentials) throws { throw KeychainError.unhandled(status: -1) }
    func clear() {}
}

@MainActor
final class ConnectionSetupViewModelTests: XCTestCase {
    func testVerifyAndSaveSavesCredentialsOnSuccess() async {
        let fake = FakeAPIClient()
        fake.locationsHandler = { [] }
        let store = InMemoryCredentialStore()
        let viewModel = ConnectionSetupViewModel(apiClientFactory: { _ in fake }, credentialStore: store)
        viewModel.serverURLText = "https://smarthome.example.com"
        viewModel.username = "api"
        viewModel.password = "secret"

        let result = await viewModel.verifyAndSave()

        XCTAssertTrue(result)
        XCTAssertNil(viewModel.errorMessage)
        XCTAssertEqual(store.load()?.username, "api")
    }

    func testVerifyAndSaveSetsErrorMessageOnUnauthorized() async {
        let fake = FakeAPIClient()
        fake.locationsHandler = { throw APIError.unauthorized }
        let store = InMemoryCredentialStore()
        let viewModel = ConnectionSetupViewModel(apiClientFactory: { _ in fake }, credentialStore: store)
        viewModel.serverURLText = "https://smarthome.example.com"
        viewModel.username = "api"
        viewModel.password = "wrong"

        let result = await viewModel.verifyAndSave()

        XCTAssertFalse(result)
        XCTAssertEqual(viewModel.errorMessage, "Benutzername oder Passwort ist falsch.")
        XCTAssertNil(store.load())
    }

    func testVerifyAndSaveSetsDistinctErrorMessageWhenKeychainSaveFails() async {
        let fake = FakeAPIClient()
        fake.locationsHandler = { [] }
        let store = FailingCredentialStore()
        let viewModel = ConnectionSetupViewModel(apiClientFactory: { _ in fake }, credentialStore: store)
        viewModel.serverURLText = "https://smarthome.example.com"
        viewModel.username = "api"
        viewModel.password = "secret"

        let result = await viewModel.verifyAndSave()

        XCTAssertFalse(result)
        XCTAssertEqual(viewModel.errorMessage, "Zugangsdaten konnten nicht gespeichert werden.")
    }

    func testVerifyAndSaveRejectsEmptyFields() async {
        let store = InMemoryCredentialStore()
        let viewModel = ConnectionSetupViewModel(apiClientFactory: { _ in FakeAPIClient() }, credentialStore: store)

        let result = await viewModel.verifyAndSave()

        XCTAssertFalse(result)
        XCTAssertEqual(viewModel.errorMessage, "Bitte Server-URL, Benutzername und Passwort ausfüllen.")
    }
}
