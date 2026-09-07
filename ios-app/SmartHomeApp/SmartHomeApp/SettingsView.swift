import SwiftUI
import SmartHomeKit

struct SettingsView: View {
    let apiClient: APIClient
    let credentialStore: CredentialStore
    var onUnauthorized: () -> Void
    @State private var viewModel: SettingsViewModel

    init(apiClient: APIClient, credentialStore: CredentialStore, onUnauthorized: @escaping () -> Void = {}) {
        self.apiClient = apiClient
        self.credentialStore = credentialStore
        self.onUnauthorized = onUnauthorized
        _viewModel = State(initialValue: SettingsViewModel(apiClient: apiClient, credentialStore: credentialStore))
    }

    private var appVersion: String {
        Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.0"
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
            Section("Über") {
                LabeledContent("App-Version", value: appVersion)
            }
        }
        .navigationTitle("Einstellungen")
        .task { await viewModel.refresh() }
        .onChange(of: viewModel.didReceiveUnauthorized) { _, didReceiveUnauthorized in
            if didReceiveUnauthorized { onUnauthorized() }
        }
    }
}
