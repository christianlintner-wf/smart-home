package com.smarthome.persistence.entity;

import java.io.Serializable;
import java.util.Objects;

public class DeviceWifiAssignmentId implements Serializable {
    private String vendorDeviceId;
    private String slot;

    public DeviceWifiAssignmentId() {}

    public DeviceWifiAssignmentId(String vendorDeviceId, String slot) {
        this.vendorDeviceId = vendorDeviceId;
        this.slot = slot;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof DeviceWifiAssignmentId that)) return false;
        return Objects.equals(vendorDeviceId, that.vendorDeviceId) && Objects.equals(slot, that.slot);
    }

    @Override
    public int hashCode() { return Objects.hash(vendorDeviceId, slot); }
}
