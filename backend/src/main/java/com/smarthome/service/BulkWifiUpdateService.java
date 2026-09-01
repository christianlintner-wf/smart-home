package com.smarthome.service;

import com.smarthome.persistence.*;
import com.smarthome.persistence.entity.*;
import com.smarthome.web.dto.BulkUpdateReport;
import com.smarthome.web.dto.BulkWifiUpdateRequest;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

@Service
public class BulkWifiUpdateService {

    private final DeviceRepository deviceRepository;
    private final WifiNetworkRepository wifiNetworkRepository;
    private final BulkUpdateJobRepository jobRepository;
    private final BulkUpdateJobItemRepository jobItemRepository;
    private final BulkWifiUpdateRunner bulkWifiUpdateRunner;

    public BulkWifiUpdateService(DeviceRepository deviceRepository, WifiNetworkRepository wifiNetworkRepository,
                                  BulkUpdateJobRepository jobRepository, BulkUpdateJobItemRepository jobItemRepository,
                                  BulkWifiUpdateRunner bulkWifiUpdateRunner) {
        this.deviceRepository = deviceRepository;
        this.wifiNetworkRepository = wifiNetworkRepository;
        this.jobRepository = jobRepository;
        this.jobItemRepository = jobItemRepository;
        this.bulkWifiUpdateRunner = bulkWifiUpdateRunner;
    }

    public String startBulkUpdate(BulkWifiUpdateRequest request, String triggeredBy) {
        if (request.slot() == null) {
            throw new IllegalArgumentException("slot must not be null");
        }
        boolean hasVendorDeviceIds = request.vendorDeviceIds() != null && !request.vendorDeviceIds().isEmpty();
        if (!hasVendorDeviceIds && request.locationId() == null && request.zoneId() == null) {
            throw new IllegalArgumentException("at least one of vendorDeviceIds, locationId, or zoneId must be provided");
        }
        String expectedSsid = wifiNetworkRepository.findById(request.wifiNetworkId())
                .map(WifiNetworkEntity::getSsid)
                .orElseThrow(() -> new NoSuchElementException("WifiNetwork " + request.wifiNetworkId() + " not found"));

        String jobId = UUID.randomUUID().toString();
        jobRepository.save(new BulkUpdateJobEntity(jobId, "RUNNING", Instant.now(), null));

        List<DeviceEntity> targetDevices = resolveTargetDevices(request);

        for (DeviceEntity device : targetDevices) {
            jobItemRepository.save(new BulkUpdateJobItemEntity(jobId, device.getVendorDeviceId(), null, expectedSsid, "PENDING", null));
        }

        bulkWifiUpdateRunner.runRollout(jobId, targetDevices, request.slot(), request.wifiNetworkId(), expectedSsid, triggeredBy);
        return jobId;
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
