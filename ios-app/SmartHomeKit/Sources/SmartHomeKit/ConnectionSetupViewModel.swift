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

    public init(
        apiClientFactory: @escaping @Sendable (Credentials) -> APIClient,
        credentialStore: CredentialStore,
        defaultServerURLText: String = "",
        defaultUsername: String = "",
        defaultPassword: String = ""
    ) {
        self.apiClientFactory = apiClientFactory
        self.credentialStore = credentialStore
        self.serverURLText = defaultServerURLText
        self.username = defaultUsername
        self.password = defaultPassword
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
        } catch is KeychainError {
            errorMessage = "Zugangsdaten konnten nicht gespeichert werden."
            return false
        } catch {
            errorMessage = "Server nicht erreichbar."
            return false
        }
    }
}
