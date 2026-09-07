import SwiftUI
import SmartHomeKit

struct SetupView: View {
    let credentialStore: CredentialStore
    let onVerified: (Credentials) -> Void

    @State private var viewModel: ConnectionSetupViewModel

    init(credentialStore: CredentialStore, initialErrorMessage: String? = nil, onVerified: @escaping (Credentials) -> Void) {
        self.credentialStore = credentialStore
        self.onVerified = onVerified
        let info = Bundle.main.infoDictionary
        let viewModel = ConnectionSetupViewModel(
            apiClientFactory: { credentials in HTTPAPIClient(baseURL: credentials.serverURL, credentials: credentials) },
            credentialStore: credentialStore,
            defaultServerURLText: info?["SmartHomeDefaultServerURL"] as? String ?? "",
            defaultUsername: info?["SmartHomeDefaultUsername"] as? String ?? "",
            defaultPassword: info?["SmartHomeDefaultPassword"] as? String ?? ""
        )
        viewModel.errorMessage = initialErrorMessage
        _viewModel = State(initialValue: viewModel)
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
