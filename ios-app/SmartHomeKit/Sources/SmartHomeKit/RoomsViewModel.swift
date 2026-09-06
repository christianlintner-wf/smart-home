import Foundation
import Observation

public struct LocationWithZones: Identifiable, Equatable, Sendable {
    public let location: Location
    public let zones: [Zone]
    public var id: Int { location.id }

    public init(location: Location, zones: [Zone]) {
        self.location = location
        self.zones = zones
    }
}

@MainActor
@Observable
public final class RoomsViewModel {
    public private(set) var locationsWithZones: [LocationWithZones] = []
    public private(set) var isLoading = false
    public var errorMessage: String?

    private let apiClient: APIClient

    public init(apiClient: APIClient) {
        self.apiClient = apiClient
    }

    public func load() async {
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }
        do {
            let locations = try await apiClient.locations()
            var result: [LocationWithZones] = []
            for location in locations {
                let zones = try await apiClient.zones(locationId: location.id)
                result.append(LocationWithZones(location: location, zones: zones))
            }
            locationsWithZones = result
        } catch {
            errorMessage = "Räume konnten nicht geladen werden."
        }
    }
}
