import XCTest
@testable import SmartHomeKit

@MainActor
final class SettingsViewModelTests: XCTestCase {
    func testRefreshPopulatesWifiNetworksAndTimestamp() async {
        let fake = FakeAPIClient()
        let home = Location(id: 1, name: "Zuhause")
        let network = WifiNetwork(id: 5, locationId: 1, ssid: "Heimnetz-5G", password: "secret", isDefault: true)
        fake.locationsHandler = { [home] }
        fake.wifiNetworksHandler = { _ in [network] }
        let store = InMemoryCredentialStore(initial: Credentials(serverURL: URL(string: "https://smarthome.example.com")!, username: "api", password: "secret"))

        let viewModel = SettingsViewModel(apiClient: fake, credentialStore: store)
        await viewModel.refresh()

        XCTAssertEqual(viewModel.wifiNetworksByLocation, [LocationWifiNetworks(location: home, networks: [network])])
        XCTAssertNotNil(viewModel.lastUpdated)
        XCTAssertEqual(viewModel.connectedUsername, "api")
        XCTAssertEqual(viewModel.serverHost, "smarthome.example.com")
    }

    func testRefreshSetsErrorMessageOnFailure() async {
        let fake = FakeAPIClient()
        fake.locationsHandler = { throw APIError.transport }
        let store = InMemoryCredentialStore()

        let viewModel = SettingsViewModel(apiClient: fake, credentialStore: store)
        await viewModel.refresh()

        XCTAssertEqual(viewModel.errorMessage, "WLAN-Netzwerke konnten nicht geladen werden.")
        XCTAssertNil(viewModel.lastUpdated)
    }

    func testRefreshSetsDidReceiveUnauthorizedOnUnauthorizedError() async {
        let fake = FakeAPIClient()
        fake.locationsHandler = { throw APIError.unauthorized }
        let store = InMemoryCredentialStore()

        let viewModel = SettingsViewModel(apiClient: fake, credentialStore: store)
        await viewModel.refresh()

        XCTAssertTrue(viewModel.didReceiveUnauthorized)
        XCTAssertNil(viewModel.errorMessage)
    }
}
