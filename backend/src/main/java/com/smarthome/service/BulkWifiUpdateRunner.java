package com.smarthome.service;

import com.smarthome.domain.WifiSlot;
import com.smarthome.gateway.WifiConfig;
import com.smarthome.gateway.WifiStationConfig;
import com.smarthome.gateway.shelly.ShellyCloudGateway;
import com.smarthome.persistence.*;
import com.smarthome.persistence.entity.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * Executes the actual bulk WLAN rollout work in the background.
 *
 * <p>This is a separate Spring bean (rather than a method on {@link BulkWifiUpdateService})
 * so that the {@code @Async} annotation is honoured: Spring implements {@code @Async} via an
 * AOP proxy, and a call from one method to another method of the SAME bean instance (i.e.
 * {@code this.someAsyncMethod(...)}) bypasses that proxy entirely, running synchronously.
 * By injecting this bean into {@link BulkWifiUpdateService} and calling through the injected
 * reference, the call is routed through Spring's proxy and genuinely runs asynchronously.
 */
@Component
public class BulkWifiUpdateRunner {

    private final WifiNetworkRepository wifiNetworkRepository;
    private final DeviceWifiAssignmentRepository assignmentRepository;
    private final ShellyCloudGateway shellyCloudGateway;
    private final WifiUpdateLogRepository wifiUpdateLogRepository;
    private final BulkUpdateJobRepository jobRepository;
    private final BulkUpdateJobItemRepository jobItemRepository;
    private final long delayMillis;

    public BulkWifiUpdateRunner(WifiNetworkRepository wifiNetworkRepository,
                                 DeviceWifiAssignmentRepository assignmentRepository,
                                 ShellyCloudGateway shellyCloudGateway,
                                 WifiUpdateLogRepository wifiUpdateLogRepository,
                                 BulkUpdateJobRepository jobRepository,
                                 BulkUpdateJobItemRepository jobItemRepository,
                                 @Value("${smarthome.bulk-update.delay-ms:200}") long delayMillis) {
        this.wifiNetworkRepository = wifiNetworkRepository;
        this.assignmentRepository = assignmentRepository;
        this.shellyCloudGateway = shellyCloudGateway;
        this.wifiUpdateLogRepository = wifiUpdateLogRepository;
        this.jobRepository = jobRepository;
        this.jobItemRepository = jobItemRepository;
        this.delayMillis = delayMillis;
    }

    @Async
    public void runRollout(String jobId, List<DeviceEntity> devices, WifiSlot slot, Long wifiNetworkId, String newSsid, String triggeredBy) {
        for (DeviceEntity device : devices) {
            processDevice(jobId, device, slot, wifiNetworkId, newSsid, triggeredBy);
            try {
                Thread.sleep(delayMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        BulkUpdateJobEntity job = jobRepository.findById(jobId).orElseThrow();
        job.setStatus("COMPLETED");
        job.setCompletedAt(Instant.now());
        jobRepository.save(job);
    }

    private void processDevice(String jobId, DeviceEntity device, WifiSlot slot, Long wifiNetworkId, String newSsid, String triggeredBy) {
        BulkUpdateJobItemEntity item = jobItemRepository.findByJobId(jobId).stream()
                .filter(i -> i.getVendorDeviceId().equals(device.getVendorDeviceId()))
                .findFirst().orElseThrow();

        if (!device.isOnline()) {
            item.setStatus("SKIPPED_OFFLINE");
            jobItemRepository.save(item);
            logUpdate(device.getVendorDeviceId(), slot, null, newSsid, "SKIPPED_OFFLINE", null, triggeredBy);
            return;
        }

        try {
            WifiConfig current = shellyCloudGateway.getWifiConfig(device.getVendorDeviceId());
            String previousSsid = slot == WifiSlot.PRIMARY
                    ? (current.primary() == null ? null : current.primary().ssid())
                    : (current.backup() == null ? null : current.backup().ssid());

            WifiStationConfig newStation = new WifiStationConfig(true, newSsid, wifiNetworkRepository.findById(wifiNetworkId).orElseThrow().getPassword());
            WifiConfig newConfig = slot == WifiSlot.PRIMARY
                    ? new WifiConfig(newStation, current.backup())
                    : new WifiConfig(current.primary(), newStation);
            shellyCloudGateway.setWifiConfig(device.getVendorDeviceId(), newConfig);

            item.setPreviousSsid(previousSsid);
            item.setStatus("SUCCESS");
            jobItemRepository.save(item);
            upsertAssignment(device.getVendorDeviceId(), slot, wifiNetworkId);
            logUpdate(device.getVendorDeviceId(), slot, previousSsid, newSsid, "SUCCESS", null, triggeredBy);
        } catch (Exception e) {
            item.setStatus("FAILED");
            item.setErrorMessage(e.getMessage());
            jobItemRepository.save(item);
            logUpdate(device.getVendorDeviceId(), slot, null, newSsid, "FAILED", e.getMessage(), triggeredBy);
        }
    }

    private void upsertAssignment(String vendorDeviceId, WifiSlot slot, Long wifiNetworkId) {
        DeviceWifiAssignmentEntity assignment = assignmentRepository
                .findByVendorDeviceId(vendorDeviceId).stream()
                .filter(a -> a.getSlot().equals(slot.name()))
                .findFirst()
                .orElse(new DeviceWifiAssignmentEntity(vendorDeviceId, slot.name(), null, true, "PENDING", null));
        assignment.setWifiNetworkId(wifiNetworkId);
        assignment.setEnabled(true);
        assignment.setSyncStatus("IN_SYNC");
        assignment.setLastSyncedAt(Instant.now());
        assignmentRepository.save(assignment);
    }

    private void logUpdate(String vendorDeviceId, WifiSlot slot, String previousSsid, String newSsid,
                            String status, String errorMessage, String triggeredBy) {
        wifiUpdateLogRepository.save(new WifiUpdateLogEntity(
                vendorDeviceId, slot.name(), previousSsid, newSsid, status, errorMessage, triggeredBy, Instant.now()));
    }
}
