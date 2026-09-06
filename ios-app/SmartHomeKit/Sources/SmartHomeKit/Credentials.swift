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
