package com.smarthome.persistence.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "bulk_update_job_item")
@IdClass(BulkUpdateJobItemId.class)
public class BulkUpdateJobItemEntity {

    @Id
    @Column(name = "job_id")
    private String jobId;

    @Id
    @Column(name = "vendor_device_id")
    private String vendorDeviceId;

    @Column(name = "previous_ssid")
    private String previousSsid;

    @Column(name = "new_ssid")
    private String newSsid;

    @Column(nullable = false)
    private String status;

    @Column(name = "error_message")
    private String errorMessage;

    protected BulkUpdateJobItemEntity() {}

    public BulkUpdateJobItemEntity(String jobId, String vendorDeviceId, String previousSsid, String newSsid,
                                    String status, String errorMessage) {
        this.jobId = jobId;
        this.vendorDeviceId = vendorDeviceId;
        this.previousSsid = previousSsid;
        this.newSsid = newSsid;
        this.status = status;
        this.errorMessage = errorMessage;
    }

    public String getJobId() { return jobId; }
    public String getVendorDeviceId() { return vendorDeviceId; }
    public String getPreviousSsid() { return previousSsid; }
    public void setPreviousSsid(String previousSsid) { this.previousSsid = previousSsid; }
    public String getNewSsid() { return newSsid; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
}
