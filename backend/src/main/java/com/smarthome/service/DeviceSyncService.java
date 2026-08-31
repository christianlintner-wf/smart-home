package com.smarthome.service;

import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.gateway.DeviceGateway;
import com.smarthome.gateway.shelly.ShellyCloudGateway;
import com.smarthome.gateway.shelly.dto.ShellyDeviceStatusDto;
import com.smarthome.persistence.DeviceRepository;
import com.smarthome.persistence.ZoneRepository;
import com.smarthome.persistence.entity.DeviceEntity;
import com.smarthome.persistence.entity.ZoneEntity;
import com.smarthome.web.dto.SyncReport;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

@Service
public class DeviceSyncService {

    private final List<DeviceGateway> gateways;
    private final ShellyCloudGateway shellyCloudGateway;
    private final DeviceRepository deviceRepository;
    private final ZoneRepository zoneRepository;

    public DeviceSyncService(List<DeviceGateway> gateways, ShellyCloudGateway shellyCloudGateway,
                              DeviceRepository deviceRepository, ZoneRepository zoneRepository) {
        this.gateways = gateways;
        this.shellyCloudGateway = shellyCloudGateway;
        this.deviceRepository = deviceRepository;
        this.zoneRepository = zoneRepository;
    }

    public List<SyncReport> syncAll() {
        return gateways.stream().map(gateway -> sync(gateway.vendor())).toList();
    }

    public SyncReport sync(DeviceVendor vendor) {
        DeviceGateway gateway = gateways.stream()
                .filter(g -> g.vendor() == vendor)
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("No gateway registered for vendor " + vendor));

        Map<String, ShellyDeviceStatusDto> statuses = vendor == DeviceVendor.SHELLY
                ? shellyCloudGateway.currentDeviceStatuses()
                : Map.of();

        int created = 0;
        int updated = 0;
        int zonesCreated = 0;

        for (Device device : gateway.listDevices()) {
            Long zoneId = null;
            ShellyDeviceStatusDto status = statuses.get(device.vendorDeviceId());
            if (status != null && status.roomId() != null) {
                String externalRoomId = String.valueOf(status.roomId());
                ZoneEntity zone = zoneRepository.findByExternalRoomId(externalRoomId).orElse(null);
                if (zone == null) {
                    zone = zoneRepository.save(new ZoneEntity(null, externalRoomId, status.roomName()));
                    zonesCreated++;
                } else if (!zone.getName().equals(status.roomName())) {
                    zone.setName(status.roomName());
                    zoneRepository.save(zone);
                }
                zoneId = zone.getId();
            }

            DeviceEntity existing = deviceRepository.findById(device.vendorDeviceId()).orElse(null);
            if (existing == null) {
                deviceRepository.save(new DeviceEntity(device.vendorDeviceId(), vendor.name(), device.name(),
                        null, zoneId, device.deviceType(), device.isOnline(), Instant.now()));
                created++;
            } else {
                existing.setName(device.name());
                existing.setZoneId(zoneId);
                existing.setOnline(device.isOnline());
                existing.setLastSyncedAt(Instant.now());
                deviceRepository.save(existing);
                updated++;
            }
        }

        return new SyncReport(vendor, created, updated, zonesCreated);
    }
}
