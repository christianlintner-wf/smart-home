# iOS/iPadOS/macOS App (Read-Only v1) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a SwiftUI app (iPhone, iPad, Mac) that displays devices, rooms/locations and WLAN assignments from the existing `/api/v1` backend, read-only, with a one-time Keychain-backed setup screen instead of a per-user login.

**Architecture:** A pure-Swift, cross-platform `SmartHomeKit` package (models, `APIClient`, `CredentialStore`, `@Observable` view models) that is unit-tested with `swift test` and has no UI dependency, plus a thin `SmartHomeApp` Xcode project (generated with XcodeGen) containing only SwiftUI views that consume `SmartHomeKit`. Views are adaptive: `NavigationSplitView` (regular width – iPad/Mac) vs. a `TabView` (compact width – iPhone), per the approved wireframes.

**Tech Stack:** Swift 5.10 language mode, SwiftUI, the `Observation` framework (`@Observable`), `URLSession`/`async-await` networking, Keychain Services (`Security` framework), XCTest, XcodeGen for `.xcodeproj` generation.

**Spec:** `docs/superpowers/specs/2026-09-06-ios-app-konzept-design.md`

## Global Constraints

- Read-only only: the app calls exclusively `GET /devices`, `GET /locations`, `GET /locations/{id}/zones`, `GET /devices/{vendorDeviceId}/wifi`, `GET /locations/{id}/wifi-networks` (spec "API-Anbindung"). No write endpoint is ever called.
- No push notifications, no scenes/automations screen, no device control — out of scope for v1 (spec "Nicht-Ziele").
- Auth is a one-time setup screen, not a recurring login: credentials (server URL, username, password) are verified once against `GET /locations` and then stored exclusively in the **Keychain** — never in `UserDefaults`/`Settings.bundle` (spec "Auth-Flow").
- Data refresh is manual: on app launch and via pull-to-refresh (iPhone/iPad) or a toolbar refresh button (Mac) — no polling, no caching between app launches (spec "Datenaktualisierung").
- A device without a WLAN assignment (empty/failed response from `/devices/{id}/wifi`) hides the "WLAN-Zuordnung" section instead of showing an error (spec "Fehler-/Leerzustände").
- Deployment target: iOS 17 / macOS 14 (needed for `NavigationSplitView` and the `@Observable` macro used throughout this plan).

---

## Task 1: Scaffold the `SmartHomeKit` Swift package

**Files:**
- Create: `ios-app/SmartHomeKit/Package.swift`
- Create: `ios-app/SmartHomeKit/Sources/SmartHomeKit/SmartHomeKit.swift`
- Test: `ios-app/SmartHomeKit/Tests/SmartHomeKitTests/SmartHomeKitTests.swift`

**Interfaces:**
- Produces: `SmartHomeKit.version: String` — a trivial smoke-test constant confirming the package builds and its tests run; not used by later tasks.

- [ ] **Step 1: Create the package manifest**

```swift
// ios-app/SmartHomeKit/Package.swift
// swift-tools-version:5.10
import PackageDescription

let package = Package(
    name: "SmartHomeKit",
    platforms: [.iOS(.v17), .macOS(.v14)],
    products: [
        .library(name: "SmartHomeKit", targets: ["SmartHomeKit"]),
    ],
    targets: [
        .target(name: "SmartHomeKit"),
        .testTarget(name: "SmartHomeKitTests", dependencies: ["SmartHomeKit"]),
    ]
)
```

- [ ] **Step 2: Write the failing test**

```swift
// ios-app/SmartHomeKit/Tests/SmartHomeKitTests/SmartHomeKitTests.swift
import XCTest
@testable import SmartHomeKit

final class SmartHomeKitTests: XCTestCase {
    func testVersionIsNotEmpty() {
        XCTAssertFalse(SmartHomeKit.version.isEmpty)
    }
}
```

- [ ] **Step 3: Run test to verify it fails**

Run: `cd ios-app/SmartHomeKit && swift test`
Expected: FAIL — `SmartHomeKit.swift` does not exist yet, compilation error "cannot find 'SmartHomeKit' in scope".

- [ ] **Step 4: Write minimal implementation**

```swift
// ios-app/SmartHomeKit/Sources/SmartHomeKit/SmartHomeKit.swift
public enum SmartHomeKit {
    public static let version = "1.0.0"
}
```

- [ ] **Step 5: Run test to verify it passes**

Run: `cd ios-app/SmartHomeKit && swift test`
Expected: PASS (1 test).

- [ ] **Step 6: Commit**

```bash
git add ios-app/SmartHomeKit
git commit -m "Scaffold SmartHomeKit Swift package"
```

---

## Task 2: Domain models

**Files:**
- Create: `ios-app/SmartHomeKit/Sources/SmartHomeKit/Models.swift`
- Test: `ios-app/SmartHomeKit/Tests/SmartHomeKitTests/ModelDecodingTests.swift`

**Interfaces:**
- Produces: `DeviceVendor` (`.shelly`, `.goe`), `Device` (`vendorDeviceId, vendor, name, locationId: Int?, zoneId: Int?, deviceType, isOnline, lastSyncedAt: Date?`), `Location` (`id: Int, name`), `Zone` (`id: Int, locationId: Int, externalRoomId: String?, name`), `WifiSlot` (`.primary`, `.backup`), `WifiSyncStatus` (`.inSync, .pending, .mismatch, .failed`), `WifiNetwork` (`id: Int, locationId: Int, ssid, password, isDefault: Bool`), `DeviceWifiAssignment` (`vendorDeviceId, slot, wifiNetworkId: Int?, enabled: Bool, syncStatus, lastSyncedAt: Date?`). All `Codable, Equatable, Sendable`; `DeviceVendor`, `WifiSlot` and `WifiSyncStatus` are additionally `Hashable` (Task 12's `Picker` vendor filter and the `ForEach(..., id: \.slot)` in the device detail view need that). Field names match the backend's JSON exactly (see `backend/src/main/java/com/smarthome/domain/*.java`), so no custom `CodingKeys` are needed.

- [ ] **Step 1: Write the failing tests**

```swift
// ios-app/SmartHomeKit/Tests/SmartHomeKitTests/ModelDecodingTests.swift
import XCTest
@testable import SmartHomeKit

final class ModelDecodingTests: XCTestCase {
    private let decoder: JSONDecoder = {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        return decoder
    }()

    func testDecodesDeviceFromBackendJSON() throws {
        let json = """
        {"vendorDeviceId":"abc123","vendor":"SHELLY","name":"Steckdose Wohnzimmer","locationId":1,"zoneId":2,"deviceType":"outlet","isOnline":true,"lastSyncedAt":"2026-09-06T14:32:00Z"}
        """.data(using: .utf8)!

        let device = try decoder.decode(Device.self, from: json)

        XCTAssertEqual(device.vendorDeviceId, "abc123")
        XCTAssertEqual(device.vendor, .shelly)
        XCTAssertEqual(device.name, "Steckdose Wohnzimmer")
        XCTAssertEqual(device.locationId, 1)
        XCTAssertEqual(device.zoneId, 2)
        XCTAssertEqual(device.deviceType, "outlet")
        XCTAssertTrue(device.isOnline)
    }

    func testDecodesGoeDeviceWithoutZone() throws {
        let json = """
        {"vendorDeviceId":"123456","vendor":"GOE","name":"Wallbox Garage","locationId":2,"zoneId":null,"deviceType":"wallbox","isOnline":true,"lastSyncedAt":null}
        """.data(using: .utf8)!

        let device = try decoder.decode(Device.self, from: json)

        XCTAssertEqual(device.vendor, .goe)
        XCTAssertNil(device.zoneId)
        XCTAssertNil(device.lastSyncedAt)
    }

    func testDecodesLocationAndZone() throws {
        let locationJSON = """
        {"id":1,"name":"Zuhause"}
        """.data(using: .utf8)!
        let zoneJSON = """
        {"id":10,"locationId":1,"externalRoomId":"room-1","name":"Wohnzimmer"}
        """.data(using: .utf8)!

        let location = try decoder.decode(Location.self, from: locationJSON)
        let zone = try decoder.decode(Zone.self, from: zoneJSON)

        XCTAssertEqual(location, Location(id: 1, name: "Zuhause"))
        XCTAssertEqual(zone, Zone(id: 10, locationId: 1, externalRoomId: "room-1", name: "Wohnzimmer"))
    }

    func testDecodesWifiNetworkAndDeviceWifiAssignment() throws {
        let networkJSON = """
        {"id":5,"locationId":1,"ssid":"Heimnetz-5G","password":"secret","isDefault":true}
        """.data(using: .utf8)!
        let assignmentJSON = """
        {"vendorDeviceId":"abc123","slot":"PRIMARY","wifiNetworkId":5,"enabled":true,"syncStatus":"IN_SYNC","lastSyncedAt":"2026-09-06T14:32:00Z"}
        """.data(using: .utf8)!

        let network = try decoder.decode(WifiNetwork.self, from: networkJSON)
        let assignment = try decoder.decode(DeviceWifiAssignment.self, from: assignmentJSON)

        XCTAssertEqual(network, WifiNetwork(id: 5, locationId: 1, ssid: "Heimnetz-5G", password: "secret", isDefault: true))
        XCTAssertEqual(assignment.slot, .primary)
        XCTAssertEqual(assignment.syncStatus, .inSync)
        XCTAssertEqual(assignment.wifiNetworkId, 5)
    }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `cd ios-app/SmartHomeKit && swift test --filter ModelDecodingTests`
Expected: FAIL — none of the types exist yet.

- [ ] **Step 3: Write minimal implementation**

```swift
// ios-app/SmartHomeKit/Sources/SmartHomeKit/Models.swift
import Foundation

public enum DeviceVendor: String, Codable, CaseIterable, Hashable, Sendable {
    case shelly = "SHELLY"
    case goe = "GOE"
}

public struct Device: Codable, Identifiable, Equatable, Sendable {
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
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `cd ios-app/SmartHomeKit && swift test --filter ModelDecodingTests`
Expected: PASS (4 tests).

- [ ] **Step 5: Commit**

```bash
git add ios-app/SmartHomeKit
git commit -m "Add SmartHomeKit domain models matching the backend DTOs"
```

---

## Task 3: `Credentials` model, `CredentialStore` protocol and in-memory test double

**Files:**
- Create: `ios-app/SmartHomeKit/Sources/SmartHomeKit/Credentials.swift`
- Create: `ios-app/SmartHomeKit/Sources/SmartHomeKit/InMemoryCredentialStore.swift`
- Test: `ios-app/SmartHomeKit/Tests/SmartHomeKitTests/InMemoryCredentialStoreTests.swift`

**Interfaces:**
- Consumes: nothing from earlier tasks.
- Produces: `Credentials(serverURL: URL, username: String, password: String)`; `protocol CredentialStore: Sendable { func load() -> Credentials?; func save(_ credentials: Credentials) throws; func clear() }`; `InMemoryCredentialStore(initial: Credentials? = nil)` conforming to `CredentialStore`. Task 4 (`KeychainCredentialStore`) and Tasks 6–10 (view models) depend on the `CredentialStore` protocol and `Credentials` type defined here.

- [ ] **Step 1: Write the failing test**

```swift
// ios-app/SmartHomeKit/Tests/SmartHomeKitTests/InMemoryCredentialStoreTests.swift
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
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd ios-app/SmartHomeKit && swift test --filter InMemoryCredentialStoreTests`
Expected: FAIL — `Credentials`, `CredentialStore` and `InMemoryCredentialStore` don't exist yet.

- [ ] **Step 3: Write minimal implementation**

```swift
// ios-app/SmartHomeKit/Sources/SmartHomeKit/Credentials.swift
import Foundation

public struct Credentials: Equatable, Sendable {
    public let serverURL: URL
    public let username: String
    public let password: String

    public init(serverURL: URL, username: String, password: String) {
        self.serverURL = serverURL
        self.username = username
        self.password = password
    }
}

public protocol CredentialStore: Sendable {
    func load() -> Credentials?
    func save(_ credentials: Credentials) throws
    func clear()
}

struct StoredCredentials: Codable {
    let serverURL: URL
    let username: String
    let password: String
}
```

```swift
// ios-app/SmartHomeKit/Sources/SmartHomeKit/InMemoryCredentialStore.swift
public final class InMemoryCredentialStore: CredentialStore, @unchecked Sendable {
    private var stored: Credentials?

    public init(initial: Credentials? = nil) {
        self.stored = initial
    }

    public func load() -> Credentials? { stored }
    public func save(_ credentials: Credentials) throws { stored = credentials }
    public func clear() { stored = nil }
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `cd ios-app/SmartHomeKit && swift test --filter InMemoryCredentialStoreTests`
Expected: PASS (4 tests).

- [ ] **Step 5: Commit**

```bash
git add ios-app/SmartHomeKit
git commit -m "Add Credentials model, CredentialStore protocol and in-memory test double"
```

---

## Task 4: `KeychainCredentialStore`

**Files:**
- Create: `ios-app/SmartHomeKit/Sources/SmartHomeKit/KeychainCredentialStore.swift`
- Test: `ios-app/SmartHomeKit/Tests/SmartHomeKitTests/KeychainCredentialStoreTests.swift`

**Interfaces:**
- Consumes: `Credentials`, `CredentialStore`, `StoredCredentials` (Task 3).
- Produces: `KeychainCredentialStore(service: String = "com.smarthome.app", synchronizable: Bool = false)` conforming to `CredentialStore`, backed by `kSecClassGenericPassword` Keychain items (a single JSON-encoded item per `service`, so the app's real store and the tests' store don't collide when given different `service` values). `KeychainError.unhandled(status: OSStatus)`.

This is the real, Keychain-backed store the app uses in production. The test below performs genuine Keychain reads/writes with `synchronizable: false` (the default) — verified to work in a plain `swift test` process. **`synchronizable: true` (which the app needs for the iCloud-Keychain cross-device sync the spec calls for) is a separate matter**: while writing this plan, a `kSecAttrSynchronizable: true` item failed in `swift test` with `errSecMissingEntitlement` (-34018) — plain SPM test binaries aren't signed with the entitlement iCloud Keychain sync requires, unlike a properly code-signed app. So `synchronizable: true` is only exercised for real in Task 12 (a signed app, ideally on a device/simulator signed into iCloud), never in this package's unit tests. Do not "fix" this by making the unit tests pass `synchronizable: true` — that would just make them fail in every plain `swift test` run, CI included.

- [ ] **Step 1: Write the failing test**

```swift
// ios-app/SmartHomeKit/Tests/SmartHomeKitTests/KeychainCredentialStoreTests.swift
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
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd ios-app/SmartHomeKit && swift test --filter KeychainCredentialStoreTests`
Expected: FAIL — `KeychainCredentialStore` doesn't exist yet.

- [ ] **Step 3: Write minimal implementation**

```swift
// ios-app/SmartHomeKit/Sources/SmartHomeKit/KeychainCredentialStore.swift
import Foundation
import Security

public final class KeychainCredentialStore: CredentialStore, @unchecked Sendable {
    private let service: String
    private let account = "default"
    private let synchronizable: Bool

    public init(service: String = "com.smarthome.app", synchronizable: Bool = false) {
        self.service = service
        self.synchronizable = synchronizable
    }

    public func load() -> Credentials? {
        var query = baseQuery()
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var item: CFTypeRef?
        let status = SecItemCopyMatching(query as CFDictionary, &item)
        guard status == errSecSuccess, let data = item as? Data else { return nil }
        guard let stored = try? JSONDecoder().decode(StoredCredentials.self, from: data) else { return nil }
        return Credentials(serverURL: stored.serverURL, username: stored.username, password: stored.password)
    }

    public func save(_ credentials: Credentials) throws {
        let stored = StoredCredentials(serverURL: credentials.serverURL, username: credentials.username, password: credentials.password)
        let data = try JSONEncoder().encode(stored)
        clear()
        var query = baseQuery()
        query[kSecValueData as String] = data
        let status = SecItemAdd(query as CFDictionary, nil)
        guard status == errSecSuccess else { throw KeychainError.unhandled(status: status) }
    }

    public func clear() {
        SecItemDelete(baseQuery() as CFDictionary)
    }

    private func baseQuery() -> [String: Any] {
        // kSecAttrSynchronizable is what makes this item follow the user's iCloud
        // Keychain across iPhone/iPad/Mac (spec "Auth-Flow", point 3). The app
        // turns it on (Task 12); this package's tests use the default `false`
        // because a plain `swift test` binary isn't signed for iCloud Keychain
        // sync and would fail with errSecMissingEntitlement otherwise.
        [kSecClass as String: kSecClassGenericPassword,
         kSecAttrService as String: service,
         kSecAttrAccount as String: account,
         kSecAttrSynchronizable as String: synchronizable]
    }
}

public enum KeychainError: Error, Equatable, Sendable {
    case unhandled(status: OSStatus)
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `cd ios-app/SmartHomeKit && swift test --filter KeychainCredentialStoreTests`
Expected: PASS (4 tests).

- [ ] **Step 5: Commit**

```bash
git add ios-app/SmartHomeKit
git commit -m "Add Keychain-backed CredentialStore implementation"
```

---

## Task 5: `APIError`, `APIClient` protocol and `HTTPAPIClient`

**Files:**
- Create: `ios-app/SmartHomeKit/Sources/SmartHomeKit/APIClient.swift`
- Test: `ios-app/SmartHomeKit/Tests/SmartHomeKitTests/Fakes/MockURLProtocol.swift`
- Test: `ios-app/SmartHomeKit/Tests/SmartHomeKitTests/HTTPAPIClientTests.swift`

**Interfaces:**
- Consumes: `Device`, `DeviceVendor`, `Location`, `Zone`, `WifiNetwork`, `DeviceWifiAssignment` (Task 2), `Credentials` (Task 3).
- Produces: `enum APIError: Error, Equatable, Sendable { case invalidResponse, unauthorized, http(status: Int), decoding, transport }`; `protocol APIClient: Sendable` with `devices(locationId: Int?, zoneId: Int?, vendor: DeviceVendor?) async throws -> [Device]`, `locations() async throws -> [Location]`, `zones(locationId: Int) async throws -> [Zone]`, `deviceWifi(vendorDeviceId: String) async throws -> [DeviceWifiAssignment]`, `wifiNetworks(locationId: Int) async throws -> [WifiNetwork]`; `HTTPAPIClient(baseURL: URL, credentials: Credentials, session: URLSession = .shared)` conforming to `APIClient`. All later tasks (view models, the app) depend on the `APIClient` protocol and `APIError`.

- [ ] **Step 1: Write the test double the tests need**

```swift
// ios-app/SmartHomeKit/Tests/SmartHomeKitTests/Fakes/MockURLProtocol.swift
import Foundation

final class MockURLProtocol: URLProtocol, @unchecked Sendable {
    static var requestHandler: (@Sendable (URLRequest) throws -> (HTTPURLResponse, Data))?

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        guard let handler = MockURLProtocol.requestHandler else {
            client?.urlProtocol(self, didFailWithError: URLError(.badServerResponse))
            return
        }
        do {
            let (response, data) = try handler(request)
            client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
            client?.urlProtocol(self, didLoad: data)
            client?.urlProtocolDidFinishLoading(self)
        } catch {
            client?.urlProtocol(self, didFailWithError: error)
        }
    }

    override func stopLoading() {}
}
```

- [ ] **Step 2: Write the failing tests**

```swift
// ios-app/SmartHomeKit/Tests/SmartHomeKitTests/HTTPAPIClientTests.swift
import XCTest
@testable import SmartHomeKit

private final class CapturedRequest: @unchecked Sendable {
    var value: URLRequest?
}

final class HTTPAPIClientTests: XCTestCase {
    private func makeSession() -> URLSession {
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [MockURLProtocol.self]
        return URLSession(configuration: config)
    }

    private func makeClient(session: URLSession) -> HTTPAPIClient {
        HTTPAPIClient(
            baseURL: URL(string: "https://smarthome.example.com")!,
            credentials: Credentials(serverURL: URL(string: "https://smarthome.example.com")!, username: "api", password: "secret"),
            session: session
        )
    }

    func testDevicesDecodesResponseAndSendsBasicAuthHeader() async throws {
        let json = """
        [{"vendorDeviceId":"abc123","vendor":"SHELLY","name":"Steckdose","locationId":1,"zoneId":2,"deviceType":"outlet","isOnline":true,"lastSyncedAt":"2026-09-06T14:32:00Z"}]
        """.data(using: .utf8)!

        let capturedRequest = CapturedRequest()
        MockURLProtocol.requestHandler = { request in
            capturedRequest.value = request
            let response = HTTPURLResponse(url: request.url!, statusCode: 200, httpVersion: nil, headerFields: nil)!
            return (response, json)
        }

        let client = makeClient(session: makeSession())
        let devices = try await client.devices(locationId: nil, zoneId: nil, vendor: nil)

        XCTAssertEqual(devices.count, 1)
        XCTAssertEqual(devices[0].vendorDeviceId, "abc123")
        XCTAssertEqual(devices[0].vendor, .shelly)

        let expectedToken = "api:secret".data(using: .utf8)!.base64EncodedString()
        XCTAssertEqual(capturedRequest.value?.value(forHTTPHeaderField: "Authorization"), "Basic \(expectedToken)")
        XCTAssertEqual(capturedRequest.value?.url?.path, "/api/v1/devices")
    }

    func testDevicesAddsFilterQueryItems() async throws {
        let capturedRequest = CapturedRequest()
        MockURLProtocol.requestHandler = { request in
            capturedRequest.value = request
            let response = HTTPURLResponse(url: request.url!, statusCode: 200, httpVersion: nil, headerFields: nil)!
            return (response, "[]".data(using: .utf8)!)
        }

        let client = makeClient(session: makeSession())
        _ = try await client.devices(locationId: 1, zoneId: 2, vendor: .goe)

        let query = capturedRequest.value?.url?.query ?? ""
        XCTAssertTrue(query.contains("locationId=1"))
        XCTAssertTrue(query.contains("zoneId=2"))
        XCTAssertTrue(query.contains("vendor=GOE"))
    }

    func testUnauthorizedResponseThrowsUnauthorizedError() async throws {
        MockURLProtocol.requestHandler = { request in
            let response = HTTPURLResponse(url: request.url!, statusCode: 401, httpVersion: nil, headerFields: nil)!
            return (response, Data())
        }

        let client = makeClient(session: makeSession())
        do {
            _ = try await client.locations()
            XCTFail("expected APIError.unauthorized")
        } catch APIError.unauthorized {
            // expected
        }
    }

    func testServerErrorThrowsHttpError() async throws {
        MockURLProtocol.requestHandler = { request in
            let response = HTTPURLResponse(url: request.url!, statusCode: 500, httpVersion: nil, headerFields: nil)!
            return (response, Data())
        }

        let client = makeClient(session: makeSession())
        do {
            _ = try await client.locations()
            XCTFail("expected APIError.http")
        } catch APIError.http(let status) {
            XCTAssertEqual(status, 500)
        }
    }
}
```

- [ ] **Step 3: Run tests to verify they fail**

Run: `cd ios-app/SmartHomeKit && swift test --filter HTTPAPIClientTests`
Expected: FAIL — `APIError`, `APIClient`, `HTTPAPIClient` don't exist yet.

- [ ] **Step 4: Write minimal implementation**

```swift
// ios-app/SmartHomeKit/Sources/SmartHomeKit/APIClient.swift
import Foundation

public enum APIError: Error, Equatable, Sendable {
    case invalidResponse
    case unauthorized
    case http(status: Int)
    case decoding
    case transport
}

public protocol APIClient: Sendable {
    func devices(locationId: Int?, zoneId: Int?, vendor: DeviceVendor?) async throws -> [Device]
    func locations() async throws -> [Location]
    func zones(locationId: Int) async throws -> [Zone]
    func deviceWifi(vendorDeviceId: String) async throws -> [DeviceWifiAssignment]
    func wifiNetworks(locationId: Int) async throws -> [WifiNetwork]
}

public final class HTTPAPIClient: APIClient, @unchecked Sendable {
    private let baseURL: URL
    private let credentials: Credentials
    private let session: URLSession
    private let decoder: JSONDecoder

    public init(baseURL: URL, credentials: Credentials, session: URLSession = .shared) {
        self.baseURL = baseURL
        self.credentials = credentials
        self.session = session
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        self.decoder = decoder
    }

    public func devices(locationId: Int?, zoneId: Int?, vendor: DeviceVendor?) async throws -> [Device] {
        var items: [URLQueryItem] = []
        if let locationId { items.append(URLQueryItem(name: "locationId", value: String(locationId))) }
        if let zoneId { items.append(URLQueryItem(name: "zoneId", value: String(zoneId))) }
        if let vendor { items.append(URLQueryItem(name: "vendor", value: vendor.rawValue)) }
        return try await get("/api/v1/devices", queryItems: items)
    }

    public func locations() async throws -> [Location] {
        try await get("/api/v1/locations")
    }

    public func zones(locationId: Int) async throws -> [Zone] {
        try await get("/api/v1/locations/\(locationId)/zones")
    }

    public func deviceWifi(vendorDeviceId: String) async throws -> [DeviceWifiAssignment] {
        try await get("/api/v1/devices/\(vendorDeviceId)/wifi")
    }

    public func wifiNetworks(locationId: Int) async throws -> [WifiNetwork] {
        try await get("/api/v1/locations/\(locationId)/wifi-networks")
    }

    private func get<T: Decodable>(_ path: String, queryItems: [URLQueryItem] = []) async throws -> T {
        guard var components = URLComponents(url: baseURL.appendingPathComponent(path), resolvingAgainstBaseURL: false) else {
            throw APIError.invalidResponse
        }
        if !queryItems.isEmpty {
            components.queryItems = queryItems
        }
        guard let url = components.url else { throw APIError.invalidResponse }

        var request = URLRequest(url: url)
        let credentialString = "\(credentials.username):\(credentials.password)"
        guard let credentialData = credentialString.data(using: .utf8) else { throw APIError.invalidResponse }
        request.setValue("Basic \(credentialData.base64EncodedString())", forHTTPHeaderField: "Authorization")

        let data: Data
        let response: URLResponse
        do {
            (data, response) = try await session.data(for: request)
        } catch {
            throw APIError.transport
        }

        guard let httpResponse = response as? HTTPURLResponse else { throw APIError.invalidResponse }
        if httpResponse.statusCode == 401 { throw APIError.unauthorized }
        guard (200..<300).contains(httpResponse.statusCode) else { throw APIError.http(status: httpResponse.statusCode) }

        do {
            return try decoder.decode(T.self, from: data)
        } catch {
            throw APIError.decoding
        }
    }
}
```

- [ ] **Step 5: Run tests to verify they pass**

Run: `cd ios-app/SmartHomeKit && swift test --filter HTTPAPIClientTests`
Expected: PASS (4 tests).

- [ ] **Step 6: Commit**

```bash
git add ios-app/SmartHomeKit
git commit -m "Add APIClient protocol and HTTPAPIClient implementation"
```

---

## Task 6: Shared `FakeAPIClient` test double

**Files:**
- Create: `ios-app/SmartHomeKit/Tests/SmartHomeKitTests/Fakes/FakeAPIClient.swift`

**Interfaces:**
- Consumes: `APIClient` protocol (Task 5).
- Produces: `FakeAPIClient` conforming to `APIClient` with settable handler closures (`devicesHandler`, `locationsHandler`, `zonesHandler`, `deviceWifiHandler`, `wifiNetworksHandler`), used by Tasks 7–10's view model tests.

This task has no behavior of its own to test — it is a test double. Verify it by using it in Task 7's tests.

- [ ] **Step 1: Create the fake**

```swift
// ios-app/SmartHomeKit/Tests/SmartHomeKitTests/Fakes/FakeAPIClient.swift
@testable import SmartHomeKit

final class FakeAPIClient: APIClient, @unchecked Sendable {
    var devicesHandler: (@Sendable (Int?, Int?, DeviceVendor?) async throws -> [Device])?
    var locationsHandler: (@Sendable () async throws -> [Location])?
    var zonesHandler: (@Sendable (Int) async throws -> [Zone])?
    var deviceWifiHandler: (@Sendable (String) async throws -> [DeviceWifiAssignment])?
    var wifiNetworksHandler: (@Sendable (Int) async throws -> [WifiNetwork])?

    func devices(locationId: Int?, zoneId: Int?, vendor: DeviceVendor?) async throws -> [Device] {
        try await devicesHandler?(locationId, zoneId, vendor) ?? []
    }

    func locations() async throws -> [Location] {
        try await locationsHandler?() ?? []
    }

    func zones(locationId: Int) async throws -> [Zone] {
        try await zonesHandler?(locationId) ?? []
    }

    func deviceWifi(vendorDeviceId: String) async throws -> [DeviceWifiAssignment] {
        try await deviceWifiHandler?(vendorDeviceId) ?? []
    }

    func wifiNetworks(locationId: Int) async throws -> [WifiNetwork] {
        try await wifiNetworksHandler?(locationId) ?? []
    }
}
```

- [ ] **Step 2: Verify the package still builds**

Run: `cd ios-app/SmartHomeKit && swift build --build-tests`
Expected: builds cleanly (the fake isn't used yet, so there's nothing to run).

- [ ] **Step 3: Commit**

```bash
git add ios-app/SmartHomeKit
git commit -m "Add shared FakeAPIClient test double"
```

---

## Task 7: `DevicesListViewModel`

**Files:**
- Create: `ios-app/SmartHomeKit/Sources/SmartHomeKit/DevicesListViewModel.swift`
- Test: `ios-app/SmartHomeKit/Tests/SmartHomeKitTests/DevicesListViewModelTests.swift`

**Interfaces:**
- Consumes: `APIClient`, `Device`, `DeviceVendor`, `APIError` (Task 5), `FakeAPIClient` (Task 6).
- Produces: `@MainActor @Observable final class DevicesListViewModel(apiClient: APIClient)` with `devices: [Device]` (read-only), `isLoading: Bool` (read-only), `errorMessage: String?`, `vendorFilter: DeviceVendor?`, `func load() async`, and computed `filteredDevices: [Device]`.

- [ ] **Step 1: Write the failing tests**

```swift
// ios-app/SmartHomeKit/Tests/SmartHomeKitTests/DevicesListViewModelTests.swift
import XCTest
@testable import SmartHomeKit

@MainActor
final class DevicesListViewModelTests: XCTestCase {
    private let device = Device(vendorDeviceId: "abc", vendor: .shelly, name: "Steckdose", locationId: 1, zoneId: 1, deviceType: "outlet", isOnline: true, lastSyncedAt: nil)

    func testLoadPopulatesDevicesOnSuccess() async {
        let fake = FakeAPIClient()
        fake.devicesHandler = { [self.device] }

        let viewModel = DevicesListViewModel(apiClient: fake)
        await viewModel.load()

        XCTAssertEqual(viewModel.devices, [device])
        XCTAssertNil(viewModel.errorMessage)
        XCTAssertFalse(viewModel.isLoading)
    }

    func testLoadSetsErrorMessageOnFailure() async {
        let fake = FakeAPIClient()
        fake.devicesHandler = { throw APIError.transport }

        let viewModel = DevicesListViewModel(apiClient: fake)
        await viewModel.load()

        XCTAssertEqual(viewModel.devices, [])
        XCTAssertEqual(viewModel.errorMessage, "Geräte konnten nicht geladen werden.")
    }

    func testFilteredDevicesFiltersByVendor() async {
        let goeDevice = Device(vendorDeviceId: "goe1", vendor: .goe, name: "Wallbox", locationId: 1, zoneId: nil, deviceType: "wallbox", isOnline: true, lastSyncedAt: nil)
        let fake = FakeAPIClient()
        fake.devicesHandler = { [self.device, goeDevice] }

        let viewModel = DevicesListViewModel(apiClient: fake)
        await viewModel.load()
        viewModel.vendorFilter = .goe

        XCTAssertEqual(viewModel.filteredDevices, [goeDevice])
    }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `cd ios-app/SmartHomeKit && swift test --filter DevicesListViewModelTests`
Expected: FAIL — `DevicesListViewModel` doesn't exist yet.

- [ ] **Step 3: Write minimal implementation**

```swift
// ios-app/SmartHomeKit/Sources/SmartHomeKit/DevicesListViewModel.swift
import Foundation
import Observation

@MainActor
@Observable
public final class DevicesListViewModel {
    public private(set) var devices: [Device] = []
    public private(set) var isLoading = false
    public var errorMessage: String?
    public var vendorFilter: DeviceVendor?

    private let apiClient: APIClient

    public init(apiClient: APIClient) {
        self.apiClient = apiClient
    }

    public func load() async {
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }
        do {
            devices = try await apiClient.devices(locationId: nil, zoneId: nil, vendor: nil)
        } catch {
            errorMessage = "Geräte konnten nicht geladen werden."
        }
    }

    public var filteredDevices: [Device] {
        guard let vendorFilter else { return devices }
        return devices.filter { $0.vendor == vendorFilter }
    }
}
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `cd ios-app/SmartHomeKit && swift test --filter DevicesListViewModelTests`
Expected: PASS (3 tests).

- [ ] **Step 5: Commit**

```bash
git add ios-app/SmartHomeKit
git commit -m "Add DevicesListViewModel"
```

---

## Task 8: `RoomsViewModel`

**Files:**
- Create: `ios-app/SmartHomeKit/Sources/SmartHomeKit/RoomsViewModel.swift`
- Test: `ios-app/SmartHomeKit/Tests/SmartHomeKitTests/RoomsViewModelTests.swift`

**Interfaces:**
- Consumes: `APIClient`, `Location`, `Zone`, `APIError` (Task 5), `FakeAPIClient` (Task 6).
- Produces: `LocationWithZones(location: Location, zones: [Zone])` (`Identifiable, Equatable, Sendable`, `id == location.id`); `@MainActor @Observable final class RoomsViewModel(apiClient: APIClient)` with `locationsWithZones: [LocationWithZones]` (read-only), `isLoading: Bool` (read-only), `errorMessage: String?`, `func load() async`.

- [ ] **Step 1: Write the failing tests**

```swift
// ios-app/SmartHomeKit/Tests/SmartHomeKitTests/RoomsViewModelTests.swift
import XCTest
@testable import SmartHomeKit

@MainActor
final class RoomsViewModelTests: XCTestCase {
    func testLoadGroupsZonesByLocation() async {
        let fake = FakeAPIClient()
        let home = Location(id: 1, name: "Zuhause")
        let livingRoom = Zone(id: 10, locationId: 1, externalRoomId: nil, name: "Wohnzimmer")
        fake.locationsHandler = { [home] }
        fake.zonesHandler = { locationId in
            XCTAssertEqual(locationId, 1)
            return [livingRoom]
        }

        let viewModel = RoomsViewModel(apiClient: fake)
        await viewModel.load()

        XCTAssertEqual(viewModel.locationsWithZones, [LocationWithZones(location: home, zones: [livingRoom])])
        XCTAssertNil(viewModel.errorMessage)
    }

    func testLoadSetsErrorMessageOnFailure() async {
        let fake = FakeAPIClient()
        fake.locationsHandler = { throw APIError.transport }

        let viewModel = RoomsViewModel(apiClient: fake)
        await viewModel.load()

        XCTAssertEqual(viewModel.locationsWithZones, [])
        XCTAssertEqual(viewModel.errorMessage, "Räume konnten nicht geladen werden.")
    }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `cd ios-app/SmartHomeKit && swift test --filter RoomsViewModelTests`
Expected: FAIL — `RoomsViewModel`, `LocationWithZones` don't exist yet.

- [ ] **Step 3: Write minimal implementation**

```swift
// ios-app/SmartHomeKit/Sources/SmartHomeKit/RoomsViewModel.swift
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
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `cd ios-app/SmartHomeKit && swift test --filter RoomsViewModelTests`
Expected: PASS (2 tests).

- [ ] **Step 5: Commit**

```bash
git add ios-app/SmartHomeKit
git commit -m "Add RoomsViewModel"
```

---

## Task 9: `DeviceDetailViewModel`

**Files:**
- Create: `ios-app/SmartHomeKit/Sources/SmartHomeKit/DeviceDetailViewModel.swift`
- Test: `ios-app/SmartHomeKit/Tests/SmartHomeKitTests/DeviceDetailViewModelTests.swift`

**Interfaces:**
- Consumes: `APIClient`, `Device`, `DeviceWifiAssignment`, `WifiSlot`, `WifiSyncStatus`, `APIError` (Task 5), `FakeAPIClient` (Task 6).
- Produces: `@MainActor @Observable final class DeviceDetailViewModel(device: Device, apiClient: APIClient)` with `device: Device` (read-only), `wifiAssignments: [DeviceWifiAssignment]` (read-only), `isLoading: Bool` (read-only), `func load() async`.

- [ ] **Step 1: Write the failing tests**

```swift
// ios-app/SmartHomeKit/Tests/SmartHomeKitTests/DeviceDetailViewModelTests.swift
import XCTest
@testable import SmartHomeKit

@MainActor
final class DeviceDetailViewModelTests: XCTestCase {
    private let device = Device(vendorDeviceId: "abc", vendor: .shelly, name: "Steckdose", locationId: 1, zoneId: 1, deviceType: "outlet", isOnline: true, lastSyncedAt: nil)

    func testLoadPopulatesWifiAssignments() async {
        let fake = FakeAPIClient()
        let assignment = DeviceWifiAssignment(vendorDeviceId: "abc", slot: .primary, wifiNetworkId: 1, enabled: true, syncStatus: .inSync, lastSyncedAt: nil)
        fake.deviceWifiHandler = { vendorDeviceId in
            XCTAssertEqual(vendorDeviceId, "abc")
            return [assignment]
        }

        let viewModel = DeviceDetailViewModel(device: device, apiClient: fake)
        await viewModel.load()

        XCTAssertEqual(viewModel.wifiAssignments, [assignment])
    }

    func testLoadHidesSectionInsteadOfSurfacingErrorOnFailure() async {
        let fake = FakeAPIClient()
        fake.deviceWifiHandler = { _ in throw APIError.http(status: 404) }

        let viewModel = DeviceDetailViewModel(device: device, apiClient: fake)
        await viewModel.load()

        XCTAssertEqual(viewModel.wifiAssignments, [])
    }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `cd ios-app/SmartHomeKit && swift test --filter DeviceDetailViewModelTests`
Expected: FAIL — `DeviceDetailViewModel` doesn't exist yet.

- [ ] **Step 3: Write minimal implementation**

```swift
// ios-app/SmartHomeKit/Sources/SmartHomeKit/DeviceDetailViewModel.swift
import Foundation
import Observation

@MainActor
@Observable
public final class DeviceDetailViewModel {
    public let device: Device
    public private(set) var wifiAssignments: [DeviceWifiAssignment] = []
    public private(set) var isLoading = false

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
        // hier bewusst verschluckt statt weitergereicht.
        wifiAssignments = (try? await apiClient.deviceWifi(vendorDeviceId: device.vendorDeviceId)) ?? []
    }
}
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `cd ios-app/SmartHomeKit && swift test --filter DeviceDetailViewModelTests`
Expected: PASS (2 tests).

- [ ] **Step 5: Commit**

```bash
git add ios-app/SmartHomeKit
git commit -m "Add DeviceDetailViewModel"
```

---

## Task 10: `ConnectionSetupViewModel` and `SettingsViewModel`

**Files:**
- Create: `ios-app/SmartHomeKit/Sources/SmartHomeKit/ConnectionSetupViewModel.swift`
- Create: `ios-app/SmartHomeKit/Sources/SmartHomeKit/SettingsViewModel.swift`
- Test: `ios-app/SmartHomeKit/Tests/SmartHomeKitTests/ConnectionSetupViewModelTests.swift`
- Test: `ios-app/SmartHomeKit/Tests/SmartHomeKitTests/SettingsViewModelTests.swift`

**Interfaces:**
- Consumes: `APIClient`, `APIError` (Task 5), `Credentials`, `CredentialStore`, `InMemoryCredentialStore` (Task 3), `Location`, `WifiNetwork` (Task 2), `FakeAPIClient` (Task 6).
- Produces: `@MainActor @Observable final class ConnectionSetupViewModel(apiClientFactory: @escaping @Sendable (Credentials) -> APIClient, credentialStore: CredentialStore)` with `serverURLText, username, password: String`, `isVerifying: Bool` (read-only), `errorMessage: String?`, `func verifyAndSave() async -> Bool`. `LocationWifiNetworks(location: Location, networks: [WifiNetwork])` (`Identifiable, Equatable, Sendable`, `id == location.id`). `@MainActor @Observable final class SettingsViewModel(apiClient: APIClient, credentialStore: CredentialStore)` with `wifiNetworksByLocation: [LocationWifiNetworks]` (read-only), `lastUpdated: Date?` (read-only), `isLoading: Bool` (read-only), `errorMessage: String?`, `connectedUsername: String?`, `serverHost: String?`, `func refresh() async`.

- [ ] **Step 1: Write the failing tests**

```swift
// ios-app/SmartHomeKit/Tests/SmartHomeKitTests/ConnectionSetupViewModelTests.swift
import XCTest
@testable import SmartHomeKit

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

    func testVerifyAndSaveRejectsEmptyFields() async {
        let store = InMemoryCredentialStore()
        let viewModel = ConnectionSetupViewModel(apiClientFactory: { _ in FakeAPIClient() }, credentialStore: store)

        let result = await viewModel.verifyAndSave()

        XCTAssertFalse(result)
        XCTAssertEqual(viewModel.errorMessage, "Bitte Server-URL, Benutzername und Passwort ausfüllen.")
    }
}
```

```swift
// ios-app/SmartHomeKit/Tests/SmartHomeKitTests/SettingsViewModelTests.swift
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
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `cd ios-app/SmartHomeKit && swift test --filter "ConnectionSetupViewModelTests|SettingsViewModelTests"`
Expected: FAIL — neither view model exists yet.

- [ ] **Step 3: Write minimal implementation**

```swift
// ios-app/SmartHomeKit/Sources/SmartHomeKit/ConnectionSetupViewModel.swift
import Foundation
import Observation

@MainActor
@Observable
public final class ConnectionSetupViewModel {
    public var serverURLText: String = ""
    public var username: String = ""
    public var password: String = ""
    public private(set) var isVerifying = false
    public var errorMessage: String?

    private let apiClientFactory: @Sendable (Credentials) -> APIClient
    private let credentialStore: CredentialStore

    public init(apiClientFactory: @escaping @Sendable (Credentials) -> APIClient, credentialStore: CredentialStore) {
        self.apiClientFactory = apiClientFactory
        self.credentialStore = credentialStore
    }

    public func verifyAndSave() async -> Bool {
        errorMessage = nil
        guard let url = URL(string: serverURLText), !username.isEmpty, !password.isEmpty else {
            errorMessage = "Bitte Server-URL, Benutzername und Passwort ausfüllen."
            return false
        }
        let credentials = Credentials(serverURL: url, username: username, password: password)
        isVerifying = true
        defer { isVerifying = false }
        do {
            _ = try await apiClientFactory(credentials).locations()
            try credentialStore.save(credentials)
            return true
        } catch APIError.unauthorized {
            errorMessage = "Benutzername oder Passwort ist falsch."
            return false
        } catch {
            errorMessage = "Server nicht erreichbar."
            return false
        }
    }
}
```

```swift
// ios-app/SmartHomeKit/Sources/SmartHomeKit/SettingsViewModel.swift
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
        } catch {
            errorMessage = "WLAN-Netzwerke konnten nicht geladen werden."
        }
    }
}
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `cd ios-app/SmartHomeKit && swift test`
Expected: PASS (every test in the package, including all earlier tasks).

- [ ] **Step 5: Commit**

```bash
git add ios-app/SmartHomeKit
git commit -m "Add ConnectionSetupViewModel and SettingsViewModel"
```

---

## Task 11: Generate the `SmartHomeApp` Xcode project (iOS + macOS)

**Files:**
- Create: `ios-app/SmartHomeApp/project.yml`
- Create: `ios-app/SmartHomeApp/SmartHomeApp/SmartHomeAppApp.swift`
- Generated (not committed as source, see `.gitignore` step): `ios-app/SmartHomeApp/SmartHomeApp.xcodeproj`

**Interfaces:**
- Consumes: the `SmartHomeKit` package (Tasks 1–10) as a local Swift package dependency.
- Produces: two Xcode schemes, `SmartHomeApp_iOS` and `SmartHomeApp_macOS`, both building the same `ios-app/SmartHomeApp/SmartHomeApp` source folder. Task 12 adds the real views into that folder; this task only proves the plumbing (project generation + package dependency + build) works.

This project uses [XcodeGen](https://github.com/yonaskolb/XcodeGen) (`brew install xcodegen` if not already installed — confirmed present as `/opt/homebrew/bin/xcodegen`, version 2.46.0, on the machine this plan was written on) to generate the `.xcodeproj` from `project.yml` instead of hand-editing project files. The generated `.xcodeproj` is a build artifact — add it (and XcodeGen's `.xcodeproj`-adjacent Derived Data) to `.gitignore` and regenerate it with `xcodegen generate` whenever `project.yml` or the source file list changes.

- [ ] **Step 1: Add the XcodeGen project spec**

```yaml
# ios-app/SmartHomeApp/project.yml
name: SmartHomeApp
options:
  bundleIdPrefix: com.smarthome
packages:
  SmartHomeKit:
    path: ../SmartHomeKit
targets:
  SmartHomeApp:
    type: application
    platform: [iOS, macOS]
    deploymentTarget:
      iOS: "17.0"
      macOS: "14.0"
    sources:
      - SmartHomeApp
    dependencies:
      - package: SmartHomeKit
    info:
      path: Generated-Info.plist
      properties:
        UILaunchScreen: {}
        CFBundleDisplayName: Smart Home
```

- [ ] **Step 2: Add a minimal app entry point**

```swift
// ios-app/SmartHomeApp/SmartHomeApp/SmartHomeAppApp.swift
import SwiftUI
import SmartHomeKit

@main
struct SmartHomeAppApp: App {
    var body: some Scene {
        WindowGroup {
            Text("SmartHomeKit \(SmartHomeKit.version)")
        }
    }
}
```

- [ ] **Step 3: Generate the Xcode project**

Run: `cd ios-app/SmartHomeApp && xcodegen generate`
Expected: `Created project at .../SmartHomeApp.xcodeproj`, no errors. (`platform: [iOS, macOS]` makes XcodeGen emit two targets/schemes, `SmartHomeApp_iOS` and `SmartHomeApp_macOS`, sharing the same `sources` folder — confirm with `xcodebuild -project SmartHomeApp.xcodeproj -list`.)

- [ ] **Step 4: Build both platforms**

Run: `cd ios-app/SmartHomeApp && xcodebuild -project SmartHomeApp.xcodeproj -scheme SmartHomeApp_macOS -destination "platform=macOS" build`
Expected: `** BUILD SUCCEEDED **`

Run: `cd ios-app/SmartHomeApp && xcodebuild -project SmartHomeApp.xcodeproj -scheme SmartHomeApp_iOS -destination "generic/platform=iOS Simulator" build`
Expected: `** BUILD SUCCEEDED **`

- [ ] **Step 5: Ignore generated project files**

Add to `.gitignore` (repo root or `ios-app/.gitignore`):

```
ios-app/SmartHomeApp/SmartHomeApp.xcodeproj/
ios-app/SmartHomeApp/Generated-Info.plist
ios-app/**/.build/
ios-app/**/.swiftpm/
```

- [ ] **Step 6: Commit**

```bash
git add ios-app/SmartHomeApp/project.yml ios-app/SmartHomeApp/SmartHomeApp/SmartHomeAppApp.swift .gitignore
git commit -m "Generate SmartHomeApp Xcode project (iOS + macOS) via XcodeGen"
```

---

## Task 12: SwiftUI views — Setup, adaptive Root, and the four screens

**Files:**
- Create: `ios-app/SmartHomeApp/SmartHomeApp/SetupView.swift`
- Create: `ios-app/SmartHomeApp/SmartHomeApp/RootView.swift`
- Create: `ios-app/SmartHomeApp/SmartHomeApp/DevicesListView.swift`
- Create: `ios-app/SmartHomeApp/SmartHomeApp/RoomsView.swift`
- Create: `ios-app/SmartHomeApp/SmartHomeApp/DeviceDetailView.swift`
- Create: `ios-app/SmartHomeApp/SmartHomeApp/SettingsView.swift`
- Modify: `ios-app/SmartHomeApp/SmartHomeApp/SmartHomeAppApp.swift`
- Modify: `ios-app/SmartHomeKit/Sources/SmartHomeKit/Models.swift` (add `Hashable` to `Device`'s conformance list — see Step 4)

**Interfaces:**
- Consumes: every public type from `SmartHomeKit` (Tasks 1–10): `Credentials`, `CredentialStore`, `KeychainCredentialStore`, `HTTPAPIClient`, `APIClient`, `ConnectionSetupViewModel`, `DevicesListViewModel`, `RoomsViewModel`, `DeviceDetailViewModel`, `SettingsViewModel`, `Device`.
- Produces: the running app. **No new unit tests** — SwiftUI view bodies aren't unit-testable without a simulator/host app, so this task is verified by building successfully (Task 11's `xcodebuild` commands, re-run here) and, where a simulator is available, by booting it and confirming the screens render and navigate as in the approved wireframes (`https://claude.ai/code/artifact/d1bf4ad5-d3da-499f-ab59-484e9cd1838f`). Say so explicitly when reporting this task done — a green build is not the same as a verified UI.

Per the spec: iPad/Mac (regular width) use `NavigationSplitView` (sidebar → device/room list → detail); iPhone (compact width) use a `TabView` with the same three sections, matching the wireframes.

- [ ] **Step 1: Wire the app entry point to Setup vs. Root**

```swift
// ios-app/SmartHomeApp/SmartHomeApp/SmartHomeAppApp.swift
import SwiftUI
import SmartHomeKit

@main
struct SmartHomeAppApp: App {
    @State private var credentialStore: CredentialStore = KeychainCredentialStore(synchronizable: true)
    @State private var credentials: Credentials?

    var body: some Scene {
        WindowGroup {
            Group {
                if let credentials {
                    RootView(apiClient: HTTPAPIClient(baseURL: credentials.serverURL, credentials: credentials), credentialStore: credentialStore)
                } else {
                    SetupView(credentialStore: credentialStore, onVerified: { credentials = $0 })
                }
            }
            .task {
                credentials = credentialStore.load()
            }
        }
    }
}
```

- [ ] **Step 2: Add the setup screen**

```swift
// ios-app/SmartHomeApp/SmartHomeApp/SetupView.swift
import SwiftUI
import SmartHomeKit

struct SetupView: View {
    let credentialStore: CredentialStore
    let onVerified: (Credentials) -> Void

    @State private var viewModel: ConnectionSetupViewModel

    init(credentialStore: CredentialStore, onVerified: @escaping (Credentials) -> Void) {
        self.credentialStore = credentialStore
        self.onVerified = onVerified
        _viewModel = State(initial: ConnectionSetupViewModel(
            apiClientFactory: { credentials in HTTPAPIClient(baseURL: credentials.serverURL, credentials: credentials) },
            credentialStore: credentialStore
        ))
    }

    var body: some View {
        Form {
            Section("Server") {
                TextField("https://smarthome.example.com", text: $viewModel.serverURLText)
                    #if os(iOS)
                    .textInputAutocapitalization(.never)
                    .keyboardType(.URL)
                    #endif
                TextField("Benutzername", text: $viewModel.username)
                    #if os(iOS)
                    .textInputAutocapitalization(.never)
                    #endif
                SecureField("Passwort", text: $viewModel.password)
            }
            if let errorMessage = viewModel.errorMessage {
                Text(errorMessage).foregroundStyle(.red)
            }
            Button(viewModel.isVerifying ? "Wird geprüft…" : "Verbinden") {
                Task {
                    if await viewModel.verifyAndSave(), let credentials = credentialStore.load() {
                        onVerified(credentials)
                    }
                }
            }
            .disabled(viewModel.isVerifying)
        }
        .padding()
        .frame(maxWidth: 420)
    }
}
```

- [ ] **Step 3: Add the adaptive root view**

```swift
// ios-app/SmartHomeApp/SmartHomeApp/RootView.swift
import SwiftUI
import SmartHomeKit

struct RootView: View {
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    let apiClient: APIClient
    let credentialStore: CredentialStore

    var body: some View {
        #if os(macOS)
        SplitRootView(apiClient: apiClient, credentialStore: credentialStore)
        #else
        if horizontalSizeClass == .compact {
            TabRootView(apiClient: apiClient, credentialStore: credentialStore)
        } else {
            SplitRootView(apiClient: apiClient, credentialStore: credentialStore)
        }
        #endif
    }
}

private struct TabRootView: View {
    let apiClient: APIClient
    let credentialStore: CredentialStore

    var body: some View {
        TabView {
            NavigationStack { DevicesListView(apiClient: apiClient) }
                .tabItem { Label("Geräte", systemImage: "square.grid.2x2") }
            NavigationStack { RoomsView(apiClient: apiClient) }
                .tabItem { Label("Räume", systemImage: "house") }
            NavigationStack { SettingsView(apiClient: apiClient, credentialStore: credentialStore) }
                .tabItem { Label("Einstellungen", systemImage: "gearshape") }
        }
    }
}

private struct SplitRootView: View {
    let apiClient: APIClient
    let credentialStore: CredentialStore

    private enum SidebarItem: Hashable {
        case allDevices
        case settings
    }

    @State private var selection: SidebarItem? = .allDevices

    var body: some View {
        NavigationSplitView {
            List(selection: $selection) {
                Label("Alle Geräte", systemImage: "square.grid.2x2").tag(SidebarItem.allDevices)
                Label("Einstellungen", systemImage: "gearshape").tag(SidebarItem.settings)
            }
        } content: {
            switch selection {
            case .settings:
                EmptyView()
            default:
                DevicesListView(apiClient: apiClient)
            }
        } detail: {
            switch selection {
            case .settings:
                SettingsView(apiClient: apiClient, credentialStore: credentialStore)
            default:
                Text("Gerät auswählen")
                    .foregroundStyle(.secondary)
            }
        }
    }
}
```

- [ ] **Step 4: Add the devices list, rooms, detail and settings screens**

```swift
// ios-app/SmartHomeApp/SmartHomeApp/DevicesListView.swift
import SwiftUI
import SmartHomeKit

struct DevicesListView: View {
    let apiClient: APIClient
    @State private var viewModel: DevicesListViewModel

    init(apiClient: APIClient) {
        self.apiClient = apiClient
        _viewModel = State(initial: DevicesListViewModel(apiClient: apiClient))
    }

    var body: some View {
        List(viewModel.filteredDevices) { device in
            NavigationLink(value: device) {
                VStack(alignment: .leading) {
                    Text(device.name)
                    Text(device.isOnline ? "Online" : "Offline")
                        .font(.caption)
                        .foregroundStyle(device.isOnline ? .green : .secondary)
                }
            }
        }
        .navigationDestination(for: Device.self) { device in
            DeviceDetailView(device: device, apiClient: apiClient)
        }
        .navigationTitle("Geräte")
        .toolbar {
            Picker("Hersteller", selection: $viewModel.vendorFilter) {
                Text("Alle").tag(DeviceVendor?.none)
                ForEach(DeviceVendor.allCases, id: \.self) { vendor in
                    Text(vendor.rawValue.capitalized).tag(DeviceVendor?.some(vendor))
                }
            }
            .pickerStyle(.segmented)
        }
        .refreshable { await viewModel.load() }
        .task { await viewModel.load() }
        .overlay {
            if let errorMessage = viewModel.errorMessage {
                ContentUnavailableView(errorMessage, systemImage: "wifi.slash")
            }
        }
    }
}
```

```swift
// ios-app/SmartHomeApp/SmartHomeApp/RoomsView.swift
import SwiftUI
import SmartHomeKit

struct RoomsView: View {
    let apiClient: APIClient
    @State private var viewModel: RoomsViewModel

    init(apiClient: APIClient) {
        self.apiClient = apiClient
        _viewModel = State(initial: RoomsViewModel(apiClient: apiClient))
    }

    var body: some View {
        List(viewModel.locationsWithZones) { entry in
            Section(entry.location.name) {
                ForEach(entry.zones) { zone in
                    Text(zone.name)
                }
            }
        }
        .navigationTitle("Räume")
        .refreshable { await viewModel.load() }
        .task { await viewModel.load() }
        .overlay {
            if let errorMessage = viewModel.errorMessage {
                ContentUnavailableView(errorMessage, systemImage: "house.slash")
            }
        }
    }
}
```

```swift
// ios-app/SmartHomeApp/SmartHomeApp/DeviceDetailView.swift
import SwiftUI
import SmartHomeKit

struct DeviceDetailView: View {
    let device: Device
    @State private var viewModel: DeviceDetailViewModel

    init(device: Device, apiClient: APIClient) {
        self.device = device
        _viewModel = State(initial: DeviceDetailViewModel(device: device, apiClient: apiClient))
    }

    var body: some View {
        Form {
            Section("Informationen") {
                LabeledContent("Hersteller", value: device.vendor.rawValue)
                LabeledContent("Typ", value: device.deviceType)
                LabeledContent("Status", value: device.isOnline ? "Online" : "Offline")
            }
            if !viewModel.wifiAssignments.isEmpty {
                Section("WLAN-Zuordnung") {
                    ForEach(viewModel.wifiAssignments, id: \.slot) { assignment in
                        LabeledContent(assignment.slot.rawValue, value: assignment.syncStatus.rawValue)
                    }
                }
            }
        }
        .navigationTitle(device.name)
        .task { await viewModel.load() }
    }
}
```

```swift
// ios-app/SmartHomeApp/SmartHomeApp/SettingsView.swift
import SwiftUI
import SmartHomeKit

struct SettingsView: View {
    let apiClient: APIClient
    let credentialStore: CredentialStore
    @State private var viewModel: SettingsViewModel

    init(apiClient: APIClient, credentialStore: CredentialStore) {
        self.apiClient = apiClient
        self.credentialStore = credentialStore
        _viewModel = State(initial: SettingsViewModel(apiClient: apiClient, credentialStore: credentialStore))
    }

    var body: some View {
        Form {
            Section("Verbindung") {
                LabeledContent("Angemeldet als", value: viewModel.connectedUsername ?? "–")
                LabeledContent("Server", value: viewModel.serverHost ?? "–")
            }
            Section("Daten") {
                if let lastUpdated = viewModel.lastUpdated {
                    LabeledContent("Letzte Aktualisierung", value: lastUpdated.formatted(date: .abbreviated, time: .shortened))
                }
                Button("Jetzt aktualisieren") { Task { await viewModel.refresh() } }
            }
            ForEach(viewModel.wifiNetworksByLocation) { entry in
                Section("WLAN-Netzwerke · \(entry.location.name)") {
                    ForEach(entry.networks) { network in
                        HStack {
                            Text(network.ssid)
                            if network.isDefault {
                                Spacer()
                                Text("Standard").font(.caption).foregroundStyle(.secondary)
                            }
                        }
                    }
                }
            }
        }
        .navigationTitle("Einstellungen")
        .task { await viewModel.refresh() }
    }
}
```

Note: `DeviceDetailView` and `DevicesListView`'s `.navigationDestination(for: Device.self)` require `Device` to be `Hashable`; add `Hashable` to `Device`'s conformance list in `ios-app/SmartHomeKit/Sources/SmartHomeKit/Models.swift` (`public struct Device: Codable, Identifiable, Equatable, Hashable, Sendable`) as part of this task, and re-run `swift test` in `ios-app/SmartHomeKit` to confirm nothing else in Task 2–10's tests relied on `Device` *not* being `Hashable` (nothing does — this is purely additive).

- [ ] **Step 5: Regenerate the project and build both platforms**

Run: `cd ios-app/SmartHomeApp && xcodegen generate`
Run: `xcodebuild -project SmartHomeApp.xcodeproj -scheme SmartHomeApp_macOS -destination "platform=macOS" build`
Run: `xcodebuild -project SmartHomeApp.xcodeproj -scheme SmartHomeApp_iOS -destination "generic/platform=iOS Simulator" build`
Expected: `** BUILD SUCCEEDED **` for both.

- [ ] **Step 6: Manual verification (if a simulator is available)**

Boot an iOS Simulator and a run of the macOS build; walk through: Setup screen rejects empty fields and a wrong password (using a real or temporarily stubbed backend), then on success shows the device list, tapping a device shows its detail (with WLAN section hidden when there's no assignment), Rooms shows grouped zones, Settings shows the connected user and WLAN networks per location, pull-to-refresh (iPhone/iPad) and the refresh button (Mac settings) reload data. Also confirm the Setup screen's save doesn't crash or silently fail with `errSecMissingEntitlement` now that `KeychainCredentialStore(synchronizable: true)` is wired into the real (signed) app — that failure mode is exactly what Task 4 could only rule out for `synchronizable: false`, not `true`. Report explicitly whether this manual pass happened or only the build was verified.

- [ ] **Step 7: Commit**

```bash
git add ios-app/SmartHomeApp ios-app/SmartHomeKit/Sources/SmartHomeKit/Models.swift
git commit -m "Add SwiftUI screens: Setup, adaptive Root, Devices, Rooms, Device detail, Settings"
```
