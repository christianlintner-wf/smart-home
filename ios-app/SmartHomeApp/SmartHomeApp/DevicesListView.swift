import SwiftUI
import SmartHomeKit

struct DevicesListView: View {
    let apiClient: APIClient
    @State private var viewModel: DevicesListViewModel
    var selection: Binding<Device?>?
    var onUnauthorized: () -> Void

    init(apiClient: APIClient, selection: Binding<Device?>? = nil, onUnauthorized: @escaping () -> Void = {}) {
        self.apiClient = apiClient
        self.selection = selection
        self.onUnauthorized = onUnauthorized
        _viewModel = State(initialValue: DevicesListViewModel(apiClient: apiClient))
    }

    // Grouped by room (Finding 7). The view model doesn't currently resolve
    // zone names, so zones are shown by raw id until that data is available
    // here without a larger fetch.
    private var sections: [DeviceSection] {
        let groups = Dictionary(grouping: viewModel.filteredDevices, by: { $0.zoneId ?? -1 })
        return groups.keys.sorted().map { key in
            DeviceSection(
                id: key,
                title: key == -1 ? "Ohne Raum" : "Raum \(key)",
                devices: groups[key] ?? []
            )
        }
    }

    var body: some View {
        Group {
            if let selection {
                SelectableDeviceList(sections: sections, selection: selection)
            } else {
                PushDeviceList(sections: sections, apiClient: apiClient, onUnauthorized: onUnauthorized)
            }
        }
        .navigationTitle("Geräte")
        .toolbar { toolbarContent }
        .refreshable { await viewModel.load() }
        .task { await viewModel.load() }
        .onChange(of: viewModel.didReceiveUnauthorized) { _, didReceiveUnauthorized in
            if didReceiveUnauthorized { onUnauthorized() }
        }
        .overlay { overlayContent }
    }

    @ToolbarContentBuilder
    private var toolbarContent: some ToolbarContent {
        ToolbarItem {
            Picker("Hersteller", selection: $viewModel.vendorFilter) {
                Text("Alle").tag(DeviceVendor?.none)
                ForEach(DeviceVendor.allCases, id: \.self) { vendor in
                    Text(vendor.rawValue.capitalized).tag(DeviceVendor?.some(vendor))
                }
            }
            .pickerStyle(.segmented)
        }
        #if os(macOS)
        ToolbarItem {
            Button {
                Task { await viewModel.load() }
            } label: {
                Label("Aktualisieren", systemImage: "arrow.clockwise")
            }
        }
        #endif
    }

    @ViewBuilder
    private var overlayContent: some View {
        if let errorMessage = viewModel.errorMessage {
            ContentUnavailableView {
                Label(errorMessage, systemImage: "wifi.slash")
            } actions: {
                Button("Erneut versuchen") { Task { await viewModel.load() } }
            }
        } else if !viewModel.isLoading && viewModel.filteredDevices.isEmpty {
            ContentUnavailableView("Keine Geräte gefunden", systemImage: "square.grid.2x2")
        }
    }
}

struct DeviceSection: Identifiable {
    let id: Int
    let title: String
    let devices: [Device]
}

private struct SelectableDeviceList: View {
    let sections: [DeviceSection]
    let selection: Binding<Device?>

    var body: some View {
        List(selection: selection) {
            ForEach(sections) { section in
                Section(section.title) {
                    ForEach(section.devices) { device in
                        DeviceRow(device: device)
                            .tag(device)
                    }
                }
            }
        }
    }
}

private struct PushDeviceList: View {
    let sections: [DeviceSection]
    let apiClient: APIClient
    let onUnauthorized: () -> Void

    var body: some View {
        List {
            ForEach(sections) { section in
                Section(section.title) {
                    ForEach(section.devices) { device in
                        NavigationLink(value: device) {
                            DeviceRow(device: device)
                        }
                    }
                }
            }
        }
        .navigationDestination(for: Device.self) { device in
            DeviceDetailView(device: device, apiClient: apiClient, onUnauthorized: onUnauthorized)
        }
    }
}

private struct DeviceRow: View {
    let device: Device

    private var vendorIcon: String {
        switch device.vendor {
        case .shelly: return "bolt.fill"
        case .goe: return "bolt.car.fill"
        }
    }

    var body: some View {
        HStack {
            Image(systemName: vendorIcon)
                .foregroundStyle(.secondary)
            VStack(alignment: .leading) {
                Text(device.name)
                Text(device.isOnline ? "Online" : "Offline")
                    .font(.caption)
                    .foregroundStyle(device.isOnline ? .green : .secondary)
            }
        }
    }
}
