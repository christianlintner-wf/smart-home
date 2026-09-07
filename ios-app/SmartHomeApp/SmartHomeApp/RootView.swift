import SwiftUI
import SmartHomeKit

struct RootView: View {
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    let apiClient: APIClient
    let credentialStore: CredentialStore
    var onUnauthorized: () -> Void = {}

    var body: some View {
        #if os(macOS)
        SplitRootView(apiClient: apiClient, credentialStore: credentialStore, onUnauthorized: onUnauthorized)
        #else
        if horizontalSizeClass == .compact {
            TabRootView(apiClient: apiClient, credentialStore: credentialStore, onUnauthorized: onUnauthorized)
        } else {
            SplitRootView(apiClient: apiClient, credentialStore: credentialStore, onUnauthorized: onUnauthorized)
        }
        #endif
    }
}

private struct TabRootView: View {
    let apiClient: APIClient
    let credentialStore: CredentialStore
    let onUnauthorized: () -> Void

    var body: some View {
        TabView {
            NavigationStack { DevicesListView(apiClient: apiClient, onUnauthorized: onUnauthorized) }
                .tabItem { Label("Geräte", systemImage: "square.grid.2x2") }
            NavigationStack { RoomsView(apiClient: apiClient, onUnauthorized: onUnauthorized) }
                .tabItem { Label("Räume", systemImage: "house") }
            NavigationStack { SettingsView(apiClient: apiClient, credentialStore: credentialStore, onUnauthorized: onUnauthorized) }
                .tabItem { Label("Einstellungen", systemImage: "gearshape") }
        }
    }
}

private struct SplitRootView: View {
    let apiClient: APIClient
    let credentialStore: CredentialStore
    let onUnauthorized: () -> Void

    private enum SidebarItem: Hashable {
        case allDevices
        case rooms
        case settings
    }

    @State private var selection: SidebarItem? = .allDevices
    @State private var selectedDevice: Device?

    var body: some View {
        NavigationSplitView {
            List(selection: $selection) {
                Label("Alle Geräte", systemImage: "square.grid.2x2").tag(SidebarItem.allDevices)
                Label("Räume", systemImage: "house").tag(SidebarItem.rooms)
                Label("Einstellungen", systemImage: "gearshape").tag(SidebarItem.settings)
            }
        } content: {
            switch selection {
            case .settings:
                EmptyView()
            case .rooms:
                RoomsView(apiClient: apiClient, onUnauthorized: onUnauthorized)
            default:
                // NavigationSplitView's genuine 3-column layout needs a
                // selection-driven list here, not push navigation (Finding 5)
                // — the detail column below renders the current selection.
                DevicesListView(apiClient: apiClient, selection: $selectedDevice, onUnauthorized: onUnauthorized)
            }
        } detail: {
            switch selection {
            case .settings:
                SettingsView(apiClient: apiClient, credentialStore: credentialStore, onUnauthorized: onUnauthorized)
            case .rooms:
                Text("Raum auswählen")
                    .foregroundStyle(.secondary)
            default:
                if let selectedDevice {
                    DeviceDetailView(device: selectedDevice, apiClient: apiClient, onUnauthorized: onUnauthorized)
                        .id(selectedDevice)
                } else {
                    Text("Gerät auswählen")
                        .foregroundStyle(.secondary)
                }
            }
        }
    }
}
