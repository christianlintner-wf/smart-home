package com.smarthome.persistence.entity;

import java.io.Serializable;
import java.util.Objects;

public class BulkUpdateJobItemId implements Serializable {
    private String jobId;
    private String vendorDeviceId;

    public BulkUpdateJobItemId() {}

    public BulkUpdateJobItemId(String jobId, String vendorDeviceId) {
        this.jobId = jobId;
        this.vendorDeviceId = vendorDeviceId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof BulkUpdateJobItemId that)) return false;
        return Objects.equals(jobId, that.jobId) && Objects.equals(vendorDeviceId, that.vendorDeviceId);
    }

    @Override
    public int hashCode() { return Objects.hash(jobId, vendorDeviceId); }
}
