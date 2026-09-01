package com.smarthome.service;

import com.smarthome.AbstractIntegrationTest;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.domain.WifiSlot;
import com.smarthome.gateway.WifiConfig;
import com.smarthome.gateway.WifiStationConfig;
import com.smarthome.gateway.shelly.ShellyCloudGateway;
import com.smarthome.persistence.*;
import com.smarthome.persistence.entity.DeviceEntity;
import com.smarthome.persistence.entity.LocationEntity;
import com.smarthome.persistence.entity.WifiNetworkEntity;
import com.smarthome.web.dto.BulkUpdateReport;
import com.smarthome.web.dto.BulkWifiUpdateRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.*;

class BulkWifiUpdateServiceTest extends AbstractIntegrationTest {

    @Autowired BulkWifiUpdateService bulkWifiUpdateService;
    @Autowired DeviceRepository deviceRepository;
    @Autowired LocationRepository locationRepository;
    @Autowired WifiNetworkRepository wifiNetworkRepository;

    @MockBean ShellyCloudGateway shellyCloudGateway;

    @Test
    void updatesOnlineDeviceAndSkipsOfflineDevice() {
        when(shellyCloudGateway.vendor()).thenReturn(DeviceVendor.SHELLY);
        LocationEntity location = locationRepository.save(new LocationEntity("Maria Enzersdorf"));
        WifiNetworkEntity network = wifiNetworkRepository.save(new WifiNetworkEntity(location.getId(), "LINNET", "correct-pass", true));
        deviceRepository.save(new DeviceEntity("shelly-online", "SHELLY", "Plug 1", location.getId(), null, "PLUS_1PM", true, Instant.now()));
        deviceRepository.save(new DeviceEntity("shelly-offline", "SHELLY", "Plug 2", location.getId(), null, "PLUS_1PM", false, Instant.now()));

        when(shellyCloudGateway.getWifiConfig("shelly-online")).thenReturn(
                new WifiConfig(new WifiStationConfig(true, "OldSsid", null), null));

        String jobId = bulkWifiUpdateService.startBulkUpdate(
                new BulkWifiUpdateRequest(List.of("shelly-online", "shelly-offline"), null, null, WifiSlot.PRIMARY, network.getId()),
                "christian.lintner@icloud.com");

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            BulkUpdateReport report = bulkWifiUpdateService.getReport(jobId);
            assertThat(report.status()).isEqualTo("COMPLETED");
        });

        BulkUpdateReport report = bulkWifiUpdateService.getReport(jobId);
        var online = report.items().stream().filter(i -> i.deviceId().equals("shelly-online")).findFirst().orElseThrow();
        var offline = report.items().stream().filter(i -> i.deviceId().equals("shelly-offline")).findFirst().orElseThrow();

        assertThat(online.status()).isEqualTo("SUCCESS");
        assertThat(online.previousSsid()).isEqualTo("OldSsid");
        assertThat(online.newSsid()).isEqualTo("LINNET");
        assertThat(offline.status()).isEqualTo("SKIPPED_OFFLINE");

        verify(shellyCloudGateway).setWifiConfig(eq("shelly-online"), any());
        verify(shellyCloudGateway, never()).setWifiConfig(eq("shelly-offline"), any());
    }

    @Test
    void startBulkUpdateReturnsPromptlyWithoutWaitingForRolloutToComplete() throws InterruptedException {
        when(shellyCloudGateway.vendor()).thenReturn(DeviceVendor.SHELLY);
        LocationEntity location = locationRepository.save(new LocationEntity("Maria Enzersdorf"));
        WifiNetworkEntity network = wifiNetworkRepository.save(new WifiNetworkEntity(location.getId(), "LINNET", "correct-pass", true));
        deviceRepository.save(new DeviceEntity("shelly-slow", "SHELLY", "Plug 1", location.getId(), null, "PLUS_1PM", true, Instant.now()));

        long rolloutDelayMillis = 2000;
        when(shellyCloudGateway.getWifiConfig("shelly-slow")).thenAnswer(invocation -> {
            Thread.sleep(rolloutDelayMillis);
            return new WifiConfig(new WifiStationConfig(true, "OldSsid", null), null);
        });

        long start = System.nanoTime();
        String jobId = bulkWifiUpdateService.startBulkUpdate(
                new BulkWifiUpdateRequest(List.of("shelly-slow"), null, null, WifiSlot.PRIMARY, network.getId()),
                "christian.lintner@icloud.com");
        long elapsedMillis = Duration.ofNanos(System.nanoTime() - start).toMillis();

        assertThat(elapsedMillis)
                .as("startBulkUpdate must return immediately instead of blocking on the async rollout")
                .isLessThan(500);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            BulkUpdateReport report = bulkWifiUpdateService.getReport(jobId);
            assertThat(report.status()).isEqualTo("COMPLETED");
        });

        BulkUpdateReport report = bulkWifiUpdateService.getReport(jobId);
        var item = report.items().stream().filter(i -> i.deviceId().equals("shelly-slow")).findFirst().orElseThrow();
        assertThat(item.status()).isEqualTo("SUCCESS");
    }
}
