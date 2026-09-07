import Foundation
import Observation

@MainActor
@Observable
public final class DeviceDetailViewModel {
    public let device: Device
    public private(set) var wifiAssignments: [DeviceWifiAssignment] = []
    public private(set) var isLoading = false
    /// Resolved zone/location names and WLAN networks for display (Spec:
    /// Gerätedetail zeigt Raum, Standort und WLAN-Netzwerkname statt nur
    /// Ids). Best-effort: stays nil/empty if the device has no
    /// location/zone id, or if the lookup call fails.
    public private(set) var zoneName: String?
    public private(set) var locationName: String?
    public private(set) var wifiNetworksById: [Int: WifiNetwork] = [:]
    public var didReceiveUnauthorized = false

    private let apiClient: APIClient

    public init(device: Device, apiClient: APIClient) {
        self.device = device
        self.apiClient = apiClient
    }

    public func load() async {
        isLoading = true
        defer { isLoading = false }
        // Spec "Fehler-/Leerzustände": ein Gerät ohne WLAN-Zuordnung blendet den
        // Abschnitt aus, statt einen Fehler zu zeigen — daher wird ein Fehlschlag
        // hier bewusst verschluckt statt weitergereicht, außer bei 401 (dort soll
        // wie auf den anderen Screens die Re-Login-Flow ausgelöst werden).
        do {
            wifiAssignments = try await apiClient.deviceWifi(vendorDeviceId: device.vendorDeviceId)
        } catch APIError.unauthorized {
            didReceiveUnauthorized = true
            return
        } catch {
            wifiAssignments = []
        }

        guard let locationId = device.locationId else { return }

        do {
            let locations = try await apiClient.locations()
            locationName = locations.first(where: { $0.id == locationId })?.name
        } catch APIError.unauthorized {
            didReceiveUnauthorized = true
            return
        } catch {}

        if let zoneId = device.zoneId {
            do {
                let zones = try await apiClient.zones(locationId: locationId)
                zoneName = zones.first(where: { $0.id == zoneId })?.name
            } catch APIError.unauthorized {
                didReceiveUnauthorized = true
                return
            } catch {}
        }

        do {
            let networks = try await apiClient.wifiNetworks(locationId: locationId)
            wifiNetworksById = Dictionary(uniqueKeysWithValues: networks.map { ($0.id, $0) })
        } catch APIError.unauthorized {
            didReceiveUnauthorized = true
        } catch {}
    }
}
