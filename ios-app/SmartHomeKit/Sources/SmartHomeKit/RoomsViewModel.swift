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
    /// Number of devices per zone id. Populated on a best-effort basis
    /// alongside `load()` (Spec: Räume-Liste zeigt Geräteanzahl je Zone).
    /// A zone missing from this dictionary should be treated as unknown
    /// count, not zero.
    public private(set) var zoneDeviceCounts: [Int: Int] = [:]
    public private(set) var isLoading = false
    public var errorMessage: String?
    public var didReceiveUnauthorized = false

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
            var counts: [Int: Int] = [:]
            for location in locations {
                let zones = try await apiClient.zones(locationId: location.id)
                result.append(LocationWithZones(location: location, zones: zones))
                for zone in zones {
                    do {
                        let devices = try await apiClient.devices(locationId: nil, zoneId: zone.id, vendor: nil)
                        counts[zone.id] = devices.count
                    } catch APIError.unauthorized {
                        throw APIError.unauthorized
                    } catch {
                        // best-effort: a single zone's count fetch failing
                        // shouldn't block the rest of the screen
                    }
                }
            }
            locationsWithZones = result
            zoneDeviceCounts = counts
        } catch APIError.unauthorized {
            didReceiveUnauthorized = true
        } catch {
            errorMessage = "Räume konnten nicht geladen werden."
        }
    }
}
