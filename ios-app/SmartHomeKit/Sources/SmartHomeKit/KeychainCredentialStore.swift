import Foundation
import Security

public final class KeychainCredentialStore: CredentialStore, @unchecked Sendable {
    private let service: String
    private let account = "default"
    private let synchronizable: Bool
    private let accessGroup: String?

    public init(service: String = "com.smarthome.app", synchronizable: Bool = false, accessGroup: String? = nil) {
        self.service = service
        self.synchronizable = synchronizable
        self.accessGroup = accessGroup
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
        //
        // kSecAttrAccessGroup, when provided, must match a
        // `keychain-access-groups` entry in the app's entitlements (fully
        // qualified as "$(AppIdentifierPrefix)<group>" at build time). It's
        // what makes the *same* keychain item visible to the iOS and macOS
        // builds despite them being separate apps — without it, each app's
        // default access group differs and sync cannot bridge them. Tests use
        // the default `nil` for the same signing reasons as above.
        var query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecAttrSynchronizable as String: synchronizable,
        ]
        if let accessGroup {
            query[kSecAttrAccessGroup as String] = accessGroup
        }
        return query
    }
}

public enum KeychainError: Error, Equatable, Sendable {
    case unhandled(status: OSStatus)
}
