package com.smarthome.persistence.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "device")
public class DeviceEntity {

    @Id
    @Column(name = "vendor_device_id")
    private String vendorDeviceId;

    @Column(nullable = false)
    private String vendor;

    @Column(nullable = false)
    private String name;

    @Column(name = "location_id")
    private Long locationId;

    @Column(name = "zone_id")
    private Long zoneId;

    @Column(name = "device_type")
    private String deviceType;

    @Column(name = "is_online", nullable = false)
    private boolean isOnline;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    protected DeviceEntity() {}

    public DeviceEntity(String vendorDeviceId, String vendor, String name, Long locationId, Long zoneId,
                         String deviceType, boolean isOnline, Instant lastSyncedAt) {
        this.vendorDeviceId = vendorDeviceId;
        this.vendor = vendor;
        this.name = name;
        this.locationId = locationId;
        this.zoneId = zoneId;
        this.deviceType = deviceType;
        this.isOnline = isOnline;
        this.lastSyncedAt = lastSyncedAt;
    }

    public String getVendorDeviceId() { return vendorDeviceId; }
    public String getVendor() { return vendor; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Long getLocationId() { return locationId; }
    public void setLocationId(Long locationId) { this.locationId = locationId; }
    public Long getZoneId() { return zoneId; }
    public void setZoneId(Long zoneId) { this.zoneId = zoneId; }
    public String getDeviceType() { return deviceType; }
    public boolean isOnline() { return isOnline; }
    public void setOnline(boolean online) { isOnline = online; }
    public Instant getLastSyncedAt() { return lastSyncedAt; }
    public void setLastSyncedAt(Instant lastSyncedAt) { this.lastSyncedAt = lastSyncedAt; }
}
