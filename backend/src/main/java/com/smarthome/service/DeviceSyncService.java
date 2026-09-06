package com.smarthome.service;

import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.gateway.DeviceGateway;
import com.smarthome.gateway.shelly.ShellyCloudGateway;
import com.smarthome.gateway.shelly.dto.ShellyDeviceListEntryDto;
import com.smarthome.persistence.DeviceRepository;
import com.smarthome.persistence.DeviceWifiAssignmentRepository;
import com.smarthome.persistence.WifiNetworkRepository;
import com.smarthome.persistence.ZoneRepository;
import com.smarthome.persistence.entity.DeviceEntity;
import com.smarthome.persistence.entity.ZoneEntity;
import com.smarthome.web.dto.SyncReport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

@Service
public class DeviceSyncService {

    private static final Logger log = LoggerFactory.getLogger(DeviceSyncService.class);

    private final List<DeviceGateway> gateways;
    private final ShellyCloudGateway shellyCloudGateway;
    private final DeviceRepository deviceRepository;
    private final ZoneRepository zoneRepository;
    private final WifiNetworkRepository wifiNetworkRepository;
    private final DeviceWifiAssignmentRepository assignmentRepository;

    public DeviceSyncService(List<DeviceGateway> gateways, ShellyCloudGateway shellyCloudGateway,
                              DeviceRepository deviceRepository, ZoneRepository zoneRepository,
                              WifiNetworkRepository wifiNetworkRepository,
                              DeviceWifiAssignmentRepository assignmentRepository) {
        this.gateways = gateways;
        this.shellyCloudGateway = shellyCloudGateway;
        this.deviceRepository = deviceRepository;
        this.zoneRepository = zoneRepository;
        this.wifiNetworkRepository = wifiNetworkRepository;
        this.assignmentRepository = assignmentRepository;
    }

    public List<SyncReport> syncAll() {
        List<SyncReport> reports = new ArrayList<>();
        for (DeviceGateway gateway : gateways) {
            try {
                reports.add(sync(gateway.vendor()));
            } catch (Exception e) {
                log.warn("skipping sync for vendor={} due to error, other vendors still sync", gateway.vendor(), e);
            }
        }
        return reports;
    }

    public SyncReport sync(DeviceVendor vendor) {
        DeviceGateway gateway = gateways.stream()
                .filter(g -> g.vendor() == vendor)
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("No gateway registered for vendor " + vendor));

        ShellyCloudGateway.ShellyListing listing = vendor == DeviceVendor.SHELLY
                ? shellyCloudGateway.fetchListing() : ShellyCloudGateway.ShellyListing.empty();
        Map<String, ShellyDeviceListEntryDto> metadata = listing.devices();
        Map<Long, String> roomNames = listing.roomNames();

        int created = 0;
        int updated = 0;
        int zonesCreated = 0;

        List<Device> devicesToSync = vendor == DeviceVendor.SHELLY
                ? shellyCloudGateway.listDevices(listing) : gateway.listDevices();

        for (Device device : devicesToSync) {
            // For vendors without Shelly-style room metadata (entry stays null below), fall
            // back to whatever locationId/zoneId the gateway already put on the Device itself
            // instead of forcing null — e.g. GoeCloudGateway sets locationId from static config.
            Long zoneId = device.zoneId();
            Long locationId = device.locationId();
            ShellyDeviceListEntryDto entry = metadata.get(device.vendorDeviceId());
            if (entry != null && entry.roomId() != null) {
                String externalRoomId = String.valueOf(entry.roomId());
                // A transient room-list-endpoint failure means roomNames is empty for this sync
                // run — don't clobber a previously known-good zone name with the id-string
                // fallback. That fallback is only appropriate when creating a brand-new zone,
                // which needs some non-null name to satisfy the NOT NULL constraint.
                String resolvedRoomName = roomNames.get(entry.roomId());
                ZoneEntity zone = zoneRepository.findByExternalRoomId(externalRoomId).orElse(null);
                if (zone == null) {
                    zone = zoneRepository.save(new ZoneEntity(null, externalRoomId,
                            resolvedRoomName != null ? resolvedRoomName : externalRoomId));
                    zonesCreated++;
                } else if (resolvedRoomName != null && !zone.getName().equals(resolvedRoomName)) {
                    zone.setName(resolvedRoomName);
                    zoneRepository.save(zone);
                }
                zoneId = zone.getId();
                locationId = zone.getLocationId();
            }

            DeviceEntity existing = deviceRepository.findById(device.vendorDeviceId()).orElse(null);
            if (existing == null) {
                deviceRepository.save(new DeviceEntity(device.vendorDeviceId(), vendor.name(), device.name(),
                        locationId, zoneId, device.deviceType(), device.isOnline(), Instant.now()));
                created++;
            } else {
                // A transient metadata-endpoint failure means device.name() is null for this sync
                // run — don't clobber a previously known-good name with null.
                if (device.name() != null) {
                    existing.setName(device.name());
                }
                existing.setZoneId(zoneId);
                existing.setLocationId(locationId);
                existing.setOnline(device.isOnline());
                existing.setLastSyncedAt(Instant.now());
                deviceRepository.save(existing);
                updated++;
            }

            if (gateway instanceof com.smarthome.gateway.ShellyWifiCapableGateway wifiGateway) {
                reconcileWifiStatus(wifiGateway, device.vendorDeviceId());
            }
        }

        return new SyncReport(vendor, created, updated, zonesCreated);
    }

    private void reconcileWifiStatus(com.smarthome.gateway.ShellyWifiCapableGateway wifiGateway, String vendorDeviceId) {
        var assignments = assignmentRepository.findByVendorDeviceId(vendorDeviceId);
        if (assignments.isEmpty()) {
            return;
        }

        com.smarthome.gateway.WifiConfig config;
        try {
            config = wifiGateway.getWifiConfig(vendorDeviceId);
        } catch (Exception e) {
            for (var assignment : assignments) {
                assignment.setSyncStatus(com.smarthome.domain.WifiSyncStatus.FAILED.name());
                assignment.setLastSyncedAt(java.time.Instant.now());
                assignmentRepository.save(assignment);
            }
            return;
        }

        for (var assignment : assignments) {
            var slot = com.smarthome.domain.WifiSlot.valueOf(assignment.getSlot());
            var station = slot == com.smarthome.domain.WifiSlot.PRIMARY ? config.primary() : config.backup();
            String expectedSsid = wifiNetworkRepository.findById(assignment.getWifiNetworkId())
                    .map(com.smarthome.persistence.entity.WifiNetworkEntity::getSsid)
                    .orElse(null);
            boolean inSync = station != null && java.util.Objects.equals(station.ssid(), expectedSsid);
            assignment.setSyncStatus(inSync
                    ? com.smarthome.domain.WifiSyncStatus.IN_SYNC.name()
                    : com.smarthome.domain.WifiSyncStatus.MISMATCH.name());
            assignment.setLastSyncedAt(java.time.Instant.now());
            assignmentRepository.save(assignment);
        }
    }
}
