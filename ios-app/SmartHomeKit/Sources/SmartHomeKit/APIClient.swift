import Foundation

public enum APIError: Error, Equatable, Sendable {
    case invalidResponse
    case unauthorized
    case http(status: Int)
    case decoding
    case transport
}

extension JSONDecoder.DateDecodingStrategy {
    /// The backend emits `Instant.now()` timestamps, which usually carry
    /// fractional seconds (e.g. "2026-09-06T14:32:00.123Z") but occasionally
    /// don't. Plain `.iso8601` rejects the fractional-second form on the
    /// iOS 17 / macOS 14 deployment targets, so this tries the
    /// fractional-second formatter first and falls back to the whole-second
    /// one.
    public static var smartHomeISO8601: JSONDecoder.DateDecodingStrategy {
        .custom { decoder in
            let container = try decoder.singleValueContainer()
            let dateString = try container.decode(String.self)

            let fractional = ISO8601DateFormatter()
            fractional.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
            if let date = fractional.date(from: dateString) {
                return date
            }

            let wholeSecond = ISO8601DateFormatter()
            wholeSecond.formatOptions = [.withInternetDateTime]
            if let date = wholeSecond.date(from: dateString) {
                return date
            }

            throw DecodingError.dataCorruptedError(
                in: container,
                debugDescription: "Expected ISO8601 date string, got \(dateString)"
            )
        }
    }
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
        decoder.dateDecodingStrategy = .smartHomeISO8601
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
