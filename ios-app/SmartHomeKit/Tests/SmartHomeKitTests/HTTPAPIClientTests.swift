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
