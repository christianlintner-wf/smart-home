import Foundation

public enum DeviceVendor: String, Codable, CaseIterable, Hashable, Sendable {
    case shelly = "SHELLY"
    case goe = "GOE"
}

public struct Device: Codable, Identifiable, Equatable, Hashable, Sendable {
    public var id: String { vendorDeviceId }
    public let vendorDeviceId: String
    public let vendor: DeviceVendor
    public let name: String
    public let locationId: Int?
    public let zoneId: Int?
    public let deviceType: String
    public let isOnline: Bool
    public let lastSyncedAt: Date?

    public init(vendorDeviceId: String, vendor: DeviceVendor, name: String, locationId: Int?, zoneId: Int?, deviceType: String, isOnline: Bool, lastSyncedAt: Date?) {
        self.vendorDeviceId = vendorDeviceId
        self.vendor = vendor
        self.name = name
        self.locationId = locationId
        self.zoneId = zoneId
        self.deviceType = deviceType
        self.isOnline = isOnline
        self.lastSyncedAt = lastSyncedAt
    }
}

public struct Location: Codable, Identifiable, Equatable, Sendable {
    public let id: Int
    public let name: String

    public init(id: Int, name: String) {
        self.id = id
        self.name = name
    }
}

public struct Zone: Codable, Identifiable, Equatable, Sendable {
    public let id: Int
    public let locationId: Int
    public let externalRoomId: String?
    public let name: String

    public init(id: Int, locationId: Int, externalRoomId: String?, name: String) {
        self.id = id
        self.locationId = locationId
        self.externalRoomId = externalRoomId
        self.name = name
    }
}

public struct WifiNetwork: Codable, Identifiable, Equatable, Sendable {
    public let id: Int
    public let locationId: Int
    public let ssid: String
    public let password: String
    public let isDefault: Bool

    public init(id: Int, locationId: Int, ssid: String, password: String, isDefault: Bool) {
        self.id = id
        self.locationId = locationId
        self.ssid = ssid
        self.password = password
        self.isDefault = isDefault
    }
}

public enum WifiSlot: String, Codable, CaseIterable, Hashable, Sendable {
    case primary = "PRIMARY"
    case backup = "BACKUP"
}

public enum WifiSyncStatus: String, Codable, CaseIterable, Hashable, Sendable {
    case inSync = "IN_SYNC"
    case pending = "PENDING"
    case mismatch = "MISMATCH"
    case failed = "FAILED"
}

public struct DeviceWifiAssignment: Codable, Equatable, Sendable {
    public let vendorDeviceId: String
    public let slot: WifiSlot
    public let wifiNetworkId: Int?
    public let enabled: Bool
    public let syncStatus: WifiSyncStatus
    public let lastSyncedAt: Date?

    public init(vendorDeviceId: String, slot: WifiSlot, wifiNetworkId: Int?, enabled: Bool, syncStatus: WifiSyncStatus, lastSyncedAt: Date?) {
        self.vendorDeviceId = vendorDeviceId
        self.slot = slot
        self.wifiNetworkId = wifiNetworkId
        self.enabled = enabled
        self.syncStatus = syncStatus
        self.lastSyncedAt = lastSyncedAt
    }
}
