package com.smarthome.persistence;

import com.smarthome.persistence.entity.DeviceWifiAssignmentEntity;
import com.smarthome.persistence.entity.DeviceWifiAssignmentId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DeviceWifiAssignmentRepository extends JpaRepository<DeviceWifiAssignmentEntity, DeviceWifiAssignmentId> {
    List<DeviceWifiAssignmentEntity> findByVendorDeviceId(String vendorDeviceId);
}
