import SwiftUI
import SmartHomeKit

struct SettingsView: View {
    let apiClient: APIClient
    let credentialStore: CredentialStore
    @State private var viewModel: SettingsViewModel

    init(apiClient: APIClient, credentialStore: CredentialStore) {
        self.apiClient = apiClient
        self.credentialStore = credentialStore
        _viewModel = State(initialValue: SettingsViewModel(apiClient: apiClient, credentialStore: credentialStore))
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
