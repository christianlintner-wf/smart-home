import SwiftUI
import SmartHomeKit

struct RootView: View {
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    let apiClient: APIClient
    let credentialStore: CredentialStore

    var body: some View {
        #if os(macOS)
        SplitRootView(apiClient: apiClient, credentialStore: credentialStore)
        #else
        if horizontalSizeClass == .compact {
            TabRootView(apiClient: apiClient, credentialStore: credentialStore)
        } else {
            SplitRootView(apiClient: apiClient, credentialStore: credentialStore)
        }
        #endif
    }
}

private struct TabRootView: View {
    let apiClient: APIClient
    let credentialStore: CredentialStore

    var body: some View {
        TabView {
            NavigationStack { DevicesListView(apiClient: apiClient) }
                .tabItem { Label("Geräte", systemImage: "square.grid.2x2") }
            NavigationStack { RoomsView(apiClient: apiClient) }
                .tabItem { Label("Räume", systemImage: "house") }
            NavigationStack { SettingsView(apiClient: apiClient, credentialStore: credentialStore) }
                .tabItem { Label("Einstellungen", systemImage: "gearshape") }
        }
    }
}

private struct SplitRootView: View {
    let apiClient: APIClient
    let credentialStore: CredentialStore

    private enum SidebarItem: Hashable {
        case allDevices
        case settings
    }

    @State private var selection: SidebarItem? = .allDevices

    var body: some View {
        NavigationSplitView {
            List(selection: $selection) {
                Label("Alle Geräte", systemImage: "square.grid.2x2").tag(SidebarItem.allDevices)
                Label("Einstellungen", systemImage: "gearshape").tag(SidebarItem.settings)
            }
        } content: {
            switch selection {
            case .settings:
                EmptyView()
            default:
                DevicesListView(apiClient: apiClient)
            }
        } detail: {
            switch selection {
            case .settings:
                SettingsView(apiClient: apiClient, credentialStore: credentialStore)
            default:
                Text("Gerät auswählen")
                    .foregroundStyle(.secondary)
            }
        }
    }
}
