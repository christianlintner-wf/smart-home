import SwiftUI
import SmartHomeKit

// NOTE (Finding 3): "com.smarthome.shared" is the intended
// keychain-access-group *suffix*. At runtime, kSecAttrAccessGroup must be the
// fully-qualified "$(AppIdentifierPrefix)com.smarthome.shared" (i.e. prefixed
// with the real Apple Developer Team ID), which the entitlements file
// resolves at build/sign time — Swift code can't compute that prefix itself.
// This session has no real DEVELOPMENT_TEAM configured (see project.yml), so
// this value is wired correctly but cannot be verified end-to-end without a
// signed build under a real Apple Developer account.
private let sharedKeychainAccessGroup = "com.smarthome.shared"

@main
struct SmartHomeAppApp: App {
    @State private var credentialStore: CredentialStore = KeychainCredentialStore(synchronizable: true, accessGroup: sharedKeychainAccessGroup)
    @State private var credentials: Credentials?
    @State private var setupErrorHint: String?

    var body: some Scene {
        WindowGroup {
            Group {
                if let credentials {
                    RootView(
                        apiClient: HTTPAPIClient(baseURL: credentials.serverURL, credentials: credentials),
                        credentialStore: credentialStore,
                        onUnauthorized: {
                            credentialStore.clear()
                            self.credentials = nil
                            setupErrorHint = "Sitzung abgelaufen — bitte erneut anmelden."
                        }
                    )
                } else {
                    SetupView(
                        credentialStore: credentialStore,
                        initialErrorMessage: setupErrorHint,
                        onVerified: {
                            credentials = $0
                            setupErrorHint = nil
                        }
                    )
                }
            }
            .task {
                credentials = credentialStore.load()
            }
        }
    }
}
