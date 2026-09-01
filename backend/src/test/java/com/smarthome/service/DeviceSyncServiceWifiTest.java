package com.smarthome.service;

import com.smarthome.AbstractIntegrationTest;
import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.domain.WifiSlot;
import com.smarthome.domain.WifiSyncStatus;
import com.smarthome.gateway.WifiConfig;
import com.smarthome.gateway.WifiStationConfig;
import com.smarthome.gateway.shelly.ShellyCloudGateway;
import com.smarthome.persistence.*;
import com.smarthome.persistence.entity.DeviceEntity;
import com.smarthome.persistence.entity.DeviceWifiAssignmentEntity;
import com.smarthome.persistence.entity.LocationEntity;
import com.smarthome.persistence.entity.WifiNetworkEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

class DeviceSyncServiceWifiTest extends AbstractIntegrationTest {

    @Autowired DeviceSyncService deviceSyncService;
    @Autowired DeviceRepository deviceRepository;
    @Autowired LocationRepository locationRepository;
    @Autowired WifiNetworkRepository wifiNetworkRepository;
    @Autowired DeviceWifiAssignmentRepository assignmentRepository;

    @MockBean ShellyCloudGateway shellyCloudGateway;

    @Test
    void marksAssignmentMismatchWhenDeviceSsidDiffersFromExpectedNetwork() {
        deviceRepository.save(new DeviceEntity(
                "shelly-wifi-sync-1", "SHELLY", "Plug 1", null, null, "PLUS_1PM", true, Instant.now()));
        LocationEntity location = locationRepository.save(new LocationEntity("Wifi Sync Test Location"));
        WifiNetworkEntity expectedNetwork = wifiNetworkRepository.save(
                new WifiNetworkEntity(location.getId(), "LINNET", "correct-pass", true));
        assignmentRepository.save(new DeviceWifiAssignmentEntity(
                "shelly-wifi-sync-1", "PRIMARY", expectedNetwork.getId(), true, "PENDING", null));

        when(shellyCloudGateway.vendor()).thenReturn(DeviceVendor.SHELLY);
        when(shellyCloudGateway.listDevices()).thenReturn(List.of(
                new Device("shelly-wifi-sync-1", DeviceVendor.SHELLY, "Plug 1", null, null, "PLUS_1PM", true, Instant.now())));
        when(shellyCloudGateway.currentDeviceMetadata()).thenReturn(Map.of());
        when(shellyCloudGateway.currentRoomNames()).thenReturn(Map.of());
        when(shellyCloudGateway.getWifiConfig("shelly-wifi-sync-1")).thenReturn(new WifiConfig(
                new WifiStationConfig(true, "SomeOtherNetwork", null), null));

        deviceSyncService.sync(DeviceVendor.SHELLY);

        DeviceWifiAssignmentEntity updated = assignmentRepository.findByVendorDeviceId("shelly-wifi-sync-1").get(0);
        assertThat(updated.getSyncStatus()).isEqualTo(WifiSyncStatus.MISMATCH.name());
    }
}
