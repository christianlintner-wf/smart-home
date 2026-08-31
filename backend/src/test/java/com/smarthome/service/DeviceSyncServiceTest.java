package com.smarthome.service;

import com.smarthome.AbstractIntegrationTest;
import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.gateway.DeviceGateway;
import com.smarthome.gateway.shelly.ShellyCloudGateway;
import com.smarthome.gateway.shelly.dto.ShellyDeviceStatusDto;
import com.smarthome.persistence.DeviceRepository;
import com.smarthome.persistence.ZoneRepository;
import com.smarthome.web.dto.SyncReport;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

class DeviceSyncServiceTest extends AbstractIntegrationTest {

    @Autowired DeviceSyncService deviceSyncService;
    @Autowired DeviceRepository deviceRepository;
    @Autowired ZoneRepository zoneRepository;

    @MockBean ShellyCloudGateway shellyCloudGateway;

    @Test
    void syncCreatesNewDeviceAndUnassignedZoneFromShellyRoom() {
        when(shellyCloudGateway.vendor()).thenReturn(DeviceVendor.SHELLY);
        when(shellyCloudGateway.listDevices()).thenReturn(List.of(
                new Device("shelly-sync-1", DeviceVendor.SHELLY, "Plug 1", null, null, "PLUS_1PM", true, Instant.now())));
        when(shellyCloudGateway.currentDeviceStatuses()).thenReturn(Map.of(
                "shelly-sync-1", new ShellyDeviceStatusDto("shelly-sync-1", "Plug 1", "PLUS_1PM", 4242L, "Wohnzimmer", true)));

        SyncReport report = deviceSyncService.sync(DeviceVendor.SHELLY);

        assertThat(report.devicesCreated()).isEqualTo(1);
        assertThat(report.zonesCreated()).isEqualTo(1);
        assertThat(deviceRepository.findById("shelly-sync-1")).isPresent();
        assertThat(zoneRepository.findByExternalRoomId("4242")).isPresent();
        assertThat(zoneRepository.findByExternalRoomId("4242").get().getLocationId()).isNull();
    }

    @Test
    void syncUpdatesExistingDeviceNameFromCloud() {
        when(shellyCloudGateway.vendor()).thenReturn(DeviceVendor.SHELLY);
        when(shellyCloudGateway.listDevices()).thenReturn(List.of(
                new Device("shelly-sync-2", DeviceVendor.SHELLY, "Renamed In Cloud", null, null, "PLUS_1PM", true, Instant.now())));
        when(shellyCloudGateway.currentDeviceStatuses()).thenReturn(Map.of(
                "shelly-sync-2", new ShellyDeviceStatusDto("shelly-sync-2", "Renamed In Cloud", "PLUS_1PM", null, null, true)));

        deviceSyncService.sync(DeviceVendor.SHELLY);
        SyncReport secondReport = deviceSyncService.sync(DeviceVendor.SHELLY);

        assertThat(secondReport.devicesCreated()).isZero();
        assertThat(secondReport.devicesUpdated()).isEqualTo(1);
        assertThat(deviceRepository.findById("shelly-sync-2").get().getName()).isEqualTo("Renamed In Cloud");
    }
}
