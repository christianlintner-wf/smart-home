package com.smarthome.domain;

import java.time.Instant;

public record Device(
        String vendorDeviceId,
        DeviceVendor vendor,
        String name,
        Long locationId,
        Long zoneId,
        String deviceType,
        boolean isOnline,
        Instant lastSyncedAt
) {}
