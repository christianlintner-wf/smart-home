package com.smarthome.persistence.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "device_wifi_assignment")
@IdClass(DeviceWifiAssignmentId.class)
public class DeviceWifiAssignmentEntity {

    @Id
    @Column(name = "vendor_device_id")
    private String vendorDeviceId;

    @Id
    private String slot;

    @Column(name = "wifi_network_id")
    private Long wifiNetworkId;

    private boolean enabled;

    @Column(name = "sync_status", nullable = false)
    private String syncStatus;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    protected DeviceWifiAssignmentEntity() {}

    public DeviceWifiAssignmentEntity(String vendorDeviceId, String slot, Long wifiNetworkId, boolean enabled,
                                       String syncStatus, Instant lastSyncedAt) {
        this.vendorDeviceId = vendorDeviceId;
        this.slot = slot;
        this.wifiNetworkId = wifiNetworkId;
        this.enabled = enabled;
        this.syncStatus = syncStatus;
        this.lastSyncedAt = lastSyncedAt;
    }

    public String getVendorDeviceId() { return vendorDeviceId; }
    public String getSlot() { return slot; }
    public Long getWifiNetworkId() { return wifiNetworkId; }
    public void setWifiNetworkId(Long wifiNetworkId) { this.wifiNetworkId = wifiNetworkId; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getSyncStatus() { return syncStatus; }
    public void setSyncStatus(String syncStatus) { this.syncStatus = syncStatus; }
    public Instant getLastSyncedAt() { return lastSyncedAt; }
    public void setLastSyncedAt(Instant lastSyncedAt) { this.lastSyncedAt = lastSyncedAt; }
}
