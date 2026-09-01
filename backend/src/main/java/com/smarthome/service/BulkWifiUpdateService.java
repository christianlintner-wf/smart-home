package com.smarthome.service;

import com.smarthome.domain.WifiSlot;
import com.smarthome.gateway.WifiConfig;
import com.smarthome.gateway.WifiStationConfig;
import com.smarthome.gateway.shelly.ShellyCloudGateway;
import com.smarthome.persistence.*;
import com.smarthome.persistence.entity.*;
import com.smarthome.web.dto.BulkUpdateReport;
import com.smarthome.web.dto.BulkWifiUpdateRequest;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

@Service
public class BulkWifiUpdateService {

    private final DeviceRepository deviceRepository;
    private final WifiNetworkRepository wifiNetworkRepository;
    private final DeviceWifiAssignmentRepository assignmentRepository;
    private final ShellyCloudGateway shellyCloudGateway;
    private final WifiUpdateLogRepository wifiUpdateLogRepository;
    private final BulkUpdateJobRepository jobRepository;
    private final BulkUpdateJobItemRepository jobItemRepository;

    public BulkWifiUpdateService(DeviceRepository deviceRepository, WifiNetworkRepository wifiNetworkRepository,
                                  DeviceWifiAssignmentRepository assignmentRepository, ShellyCloudGateway shellyCloudGateway,
                                  WifiUpdateLogRepository wifiUpdateLogRepository, BulkUpdateJobRepository jobRepository,
                                  BulkUpdateJobItemRepository jobItemRepository) {
        this.deviceRepository = deviceRepository;
        this.wifiNetworkRepository = wifiNetworkRepository;
        this.assignmentRepository = assignmentRepository;
        this.shellyCloudGateway = shellyCloudGateway;
        this.wifiUpdateLogRepository = wifiUpdateLogRepository;
        this.jobRepository = jobRepository;
        this.jobItemRepository = jobItemRepository;
    }

    public String startBulkUpdate(BulkWifiUpdateRequest request, String triggeredBy) {
        String jobId = UUID.randomUUID().toString();
        jobRepository.save(new BulkUpdateJobEntity(jobId, "RUNNING", Instant.now(), null));

        List<DeviceEntity> targetDevices = resolveTargetDevices(request);
        String expectedSsid = wifiNetworkRepository.findById(request.wifiNetworkId())
                .map(WifiNetworkEntity::getSsid)
                .orElseThrow(() -> new NoSuchElementException("WifiNetwork " + request.wifiNetworkId() + " not found"));

        for (DeviceEntity device : targetDevices) {
            jobItemRepository.save(new BulkUpdateJobItemEntity(jobId, device.getVendorDeviceId(), null, expectedSsid, "PENDING", null));
        }

        runRollout(jobId, targetDevices, request.slot(), request.wifiNetworkId(), expectedSsid, triggeredBy);
        return jobId;
    }

    @Async
    void runRollout(String jobId, List<DeviceEntity> devices, WifiSlot slot, Long wifiNetworkId, String newSsid, String triggeredBy) {
        for (DeviceEntity device : devices) {
            processDevice(jobId, device, slot, wifiNetworkId, newSsid, triggeredBy);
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

    private List<DeviceEntity> resolveTargetDevices(BulkWifiUpdateRequest request) {
        if (request.vendorDeviceIds() != null && !request.vendorDeviceIds().isEmpty()) {
            return deviceRepository.findAllById(request.vendorDeviceIds());
        }
        return deviceRepository.findByFilters(request.locationId(), request.zoneId(), "SHELLY");
    }

    public BulkUpdateReport getReport(String jobId) {
        BulkUpdateJobEntity job = jobRepository.findById(jobId)
                .orElseThrow(() -> new NoSuchElementException("Job " + jobId + " not found"));
        List<BulkUpdateReport.Item> items = jobItemRepository.findByJobId(jobId).stream()
                .map(i -> new BulkUpdateReport.Item(i.getVendorDeviceId(), i.getPreviousSsid(), i.getNewSsid(), i.getStatus(), i.getErrorMessage()))
                .toList();
        return new BulkUpdateReport(jobId, job.getStatus(), items);
    }
}
