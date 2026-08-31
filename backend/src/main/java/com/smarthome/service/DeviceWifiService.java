package com.smarthome.service;

import com.smarthome.domain.DeviceWifiAssignment;
import com.smarthome.domain.WifiSlot;
import com.smarthome.domain.WifiSyncStatus;
import com.smarthome.persistence.DeviceWifiAssignmentRepository;
import com.smarthome.persistence.entity.DeviceWifiAssignmentEntity;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class DeviceWifiService {

    private final DeviceWifiAssignmentRepository assignmentRepository;

    public DeviceWifiService(DeviceWifiAssignmentRepository assignmentRepository) {
        this.assignmentRepository = assignmentRepository;
    }

    public List<DeviceWifiAssignment> list(String vendorDeviceId) {
        return assignmentRepository.findByVendorDeviceId(vendorDeviceId).stream()
                .map(DeviceWifiService::toDomain)
                .toList();
    }

    static DeviceWifiAssignment toDomain(DeviceWifiAssignmentEntity e) {
        return new DeviceWifiAssignment(e.getVendorDeviceId(), WifiSlot.valueOf(e.getSlot()), e.getWifiNetworkId(),
                e.isEnabled(), WifiSyncStatus.valueOf(e.getSyncStatus()), e.getLastSyncedAt());
    }
}
