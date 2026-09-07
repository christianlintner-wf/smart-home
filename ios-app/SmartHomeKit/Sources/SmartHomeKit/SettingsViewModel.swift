import Foundation
import Observation

public struct LocationWifiNetworks: Identifiable, Equatable, Sendable {
    public let location: Location
    public let networks: [WifiNetwork]
    public var id: Int { location.id }

    public init(location: Location, networks: [WifiNetwork]) {
        self.location = location
        self.networks = networks
    }
}

@MainActor
@Observable
public final class SettingsViewModel {
    public private(set) var wifiNetworksByLocation: [LocationWifiNetworks] = []
    public private(set) var lastUpdated: Date?
    public private(set) var isLoading = false
    public var errorMessage: String?
    public var didReceiveUnauthorized = false

    private let apiClient: APIClient
    private let credentialStore: CredentialStore

    public init(apiClient: APIClient, credentialStore: CredentialStore) {
        self.apiClient = apiClient
        self.credentialStore = credentialStore
    }

    public var connectedUsername: String? { credentialStore.load()?.username }
    public var serverHost: String? { credentialStore.load()?.serverURL.host }

    public func refresh() async {
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }
        do {
            let locations = try await apiClient.locations()
            var result: [LocationWifiNetworks] = []
            for location in locations {
                let networks = try await apiClient.wifiNetworks(locationId: location.id)
                result.append(LocationWifiNetworks(location: location, networks: networks))
            }
            wifiNetworksByLocation = result
            lastUpdated = Date()
        } catch APIError.unauthorized {
            didReceiveUnauthorized = true
        } catch {
            errorMessage = "WLAN-Netzwerke konnten nicht geladen werden."
        }
    }
}
