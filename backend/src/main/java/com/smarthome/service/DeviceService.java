package com.smarthome.service;

import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.persistence.DeviceRepository;
import com.smarthome.persistence.entity.DeviceEntity;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class DeviceService {

    private final DeviceRepository deviceRepository;

    public DeviceService(DeviceRepository deviceRepository) {
        this.deviceRepository = deviceRepository;
    }

    public List<Device> list(Long locationId, Long zoneId, DeviceVendor vendor) {
        String vendorName = vendor == null ? null : vendor.name();
        return deviceRepository.findByFilters(locationId, zoneId, vendorName).stream()
                .map(DeviceService::toDomain)
                .toList();
    }

    static Device toDomain(DeviceEntity e) {
        return new Device(e.getVendorDeviceId(), DeviceVendor.valueOf(e.getVendor()), e.getName(),
                e.getLocationId(), e.getZoneId(), e.getDeviceType(), e.isOnline(), e.getLastSyncedAt());
    }
}
