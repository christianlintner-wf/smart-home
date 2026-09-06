package com.smarthome.service;

import com.smarthome.AbstractIntegrationTest;
import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.gateway.shelly.ShellyCloudGateway;
import com.smarthome.gateway.shelly.dto.ShellyDeviceListEntryDto;
import com.smarthome.persistence.DeviceRepository;
import com.smarthome.persistence.ZoneRepository;
import com.smarthome.web.dto.SyncReport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

class DeviceSyncServiceTest extends AbstractIntegrationTest {

    @Autowired DeviceSyncService deviceSyncService;
    @Autowired DeviceRepository deviceRepository;
    @Autowired ZoneRepository zoneRepository;

    @MockBean ShellyCloudGateway shellyCloudGateway;

    @Test
    void syncCreatesNewDeviceAndUnassignedZoneFromShellyRoom() {
        when(shellyCloudGateway.vendor()).thenReturn(DeviceVendor.SHELLY);
        when(shellyCloudGateway.fetchListing()).thenReturn(new ShellyCloudGateway.ShellyListing(
                Map.of("shelly-sync-1", new ShellyDeviceListEntryDto("shelly-sync-1", "Plug 1", 4242L, true)),
                Map.of(4242L, "Wohnzimmer")));
        when(shellyCloudGateway.listDevices(any())).thenReturn(List.of(
                new Device("shelly-sync-1", DeviceVendor.SHELLY, "Plug 1", null, null, "PLUS_1PM", true, Instant.now())));

        SyncReport report = deviceSyncService.sync(DeviceVendor.SHELLY);

        assertThat(report.devicesCreated()).isEqualTo(1);
        assertThat(report.zonesCreated()).isEqualTo(1);
        assertThat(deviceRepository.findById("shelly-sync-1")).isPresent();
        assertThat(zoneRepository.findByExternalRoomId("4242")).isPresent();
        assertThat(zoneRepository.findByExternalRoomId("4242").get().getName()).isEqualTo("Wohnzimmer");
        assertThat(zoneRepository.findByExternalRoomId("4242").get().getLocationId()).isNull();
    }

    @Test
    void syncUpdatesExistingDeviceNameFromCloud() {
        when(shellyCloudGateway.vendor()).thenReturn(DeviceVendor.SHELLY);
        when(shellyCloudGateway.fetchListing()).thenReturn(new ShellyCloudGateway.ShellyListing(
                Map.of("shelly-sync-2", new ShellyDeviceListEntryDto("shelly-sync-2", "Renamed In Cloud", null, true)),
                Map.of()));
        when(shellyCloudGateway.listDevices(any())).thenReturn(List.of(
                new Device("shelly-sync-2", DeviceVendor.SHELLY, "Renamed In Cloud", null, null, "PLUS_1PM", true, Instant.now())));

        deviceSyncService.sync(DeviceVendor.SHELLY);
        SyncReport secondReport = deviceSyncService.sync(DeviceVendor.SHELLY);

        assertThat(secondReport.devicesCreated()).isZero();
        assertThat(secondReport.devicesUpdated()).isEqualTo(1);
        assertThat(deviceRepository.findById("shelly-sync-2").get().getName()).isEqualTo("Renamed In Cloud");
    }

    @Test
    void syncCreatesDeviceWithNullNameWhenMetadataUnavailable() {
        when(shellyCloudGateway.vendor()).thenReturn(DeviceVendor.SHELLY);
        when(shellyCloudGateway.fetchListing()).thenReturn(ShellyCloudGateway.ShellyListing.empty());
        when(shellyCloudGateway.listDevices(any())).thenReturn(List.of(
                new Device("shelly-sync-4", DeviceVendor.SHELLY, null, null, null, "PLUS_1PM", true, Instant.now())));

        SyncReport report = deviceSyncService.sync(DeviceVendor.SHELLY);

        assertThat(report.devicesCreated()).isEqualTo(1);
        assertThat(deviceRepository.findById("shelly-sync-4").get().getName()).isNull();
    }

    @Test
    void syncKeepsPreviousNameWhenMetadataMissingOnLaterSync() {
        when(shellyCloudGateway.vendor()).thenReturn(DeviceVendor.SHELLY);
        when(shellyCloudGateway.fetchListing()).thenReturn(new ShellyCloudGateway.ShellyListing(
                Map.of("shelly-sync-3", new ShellyDeviceListEntryDto("shelly-sync-3", "Known Name", null, true)),
                Map.of()));
        when(shellyCloudGateway.listDevices(any())).thenReturn(List.of(
                new Device("shelly-sync-3", DeviceVendor.SHELLY, "Known Name", null, null, "PLUS_1PM", true, Instant.now())));
        deviceSyncService.sync(DeviceVendor.SHELLY);

        when(shellyCloudGateway.fetchListing()).thenReturn(ShellyCloudGateway.ShellyListing.empty());
        when(shellyCloudGateway.listDevices(any())).thenReturn(List.of(
                new Device("shelly-sync-3", DeviceVendor.SHELLY, null, null, null, "PLUS_1PM", true, Instant.now())));

        deviceSyncService.sync(DeviceVendor.SHELLY);

        assertThat(deviceRepository.findById("shelly-sync-3").get().getName()).isEqualTo("Known Name");
    }

    @Test
    void syncKeepsPreviousZoneNameWhenRoomEndpointFailsOnLaterSync() {
        when(shellyCloudGateway.vendor()).thenReturn(DeviceVendor.SHELLY);
        when(shellyCloudGateway.fetchListing()).thenReturn(new ShellyCloudGateway.ShellyListing(
                Map.of("shelly-sync-5", new ShellyDeviceListEntryDto("shelly-sync-5", "Plug 1", 4242L, true)),
                Map.of(4242L, "Wohnzimmer")));
        when(shellyCloudGateway.listDevices(any())).thenReturn(List.of(
                new Device("shelly-sync-5", DeviceVendor.SHELLY, "Plug 1", null, null, "PLUS_1PM", true, Instant.now())));
        deviceSyncService.sync(DeviceVendor.SHELLY);
        assertThat(zoneRepository.findByExternalRoomId("4242").get().getName()).isEqualTo("Wohnzimmer");

        // Simulate a transient failure of the device-list endpoint: it now returns an empty
        // listing (the resilient fallback), not null. The zone name must not be clobbered with "4242".
        when(shellyCloudGateway.fetchListing()).thenReturn(new ShellyCloudGateway.ShellyListing(
                Map.of("shelly-sync-5", new ShellyDeviceListEntryDto("shelly-sync-5", "Plug 1", 4242L, true)),
                Map.of()));

        deviceSyncService.sync(DeviceVendor.SHELLY);

        assertThat(zoneRepository.findByExternalRoomId("4242").get().getName()).isEqualTo("Wohnzimmer");
    }
}
