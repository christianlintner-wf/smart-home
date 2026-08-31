package com.smarthome.persistence.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "wifi_update_log")
public class WifiUpdateLogEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "vendor_device_id", nullable = false)
    private String vendorDeviceId;

    @Column(nullable = false)
    private String slot;

    @Column(name = "previous_ssid")
    private String previousSsid;

    @Column(name = "new_ssid")
    private String newSsid;

    @Column(nullable = false)
    private String status;

    @Column(name = "error_message")
    private String errorMessage;

    @Column(name = "triggered_by", nullable = false)
    private String triggeredBy;

    @Column(nullable = false)
    private Instant timestamp;

    protected WifiUpdateLogEntity() {}

    public WifiUpdateLogEntity(String vendorDeviceId, String slot, String previousSsid, String newSsid,
                                String status, String errorMessage, String triggeredBy, Instant timestamp) {
        this.vendorDeviceId = vendorDeviceId;
        this.slot = slot;
        this.previousSsid = previousSsid;
        this.newSsid = newSsid;
        this.status = status;
        this.errorMessage = errorMessage;
        this.triggeredBy = triggeredBy;
        this.timestamp = timestamp;
    }

    public Long getId() { return id; }
    public String getVendorDeviceId() { return vendorDeviceId; }
    public String getSlot() { return slot; }
    public String getPreviousSsid() { return previousSsid; }
    public String getNewSsid() { return newSsid; }
    public String getStatus() { return status; }
    public String getErrorMessage() { return errorMessage; }
    public String getTriggeredBy() { return triggeredBy; }
    public Instant getTimestamp() { return timestamp; }
}
