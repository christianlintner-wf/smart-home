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
