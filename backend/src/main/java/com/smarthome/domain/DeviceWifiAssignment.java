package com.smarthome.domain;

import java.time.Instant;

public record DeviceWifiAssignment(
        String vendorDeviceId,
        WifiSlot slot,
        Long wifiNetworkId,
        boolean enabled,
        WifiSyncStatus syncStatus,
        Instant lastSyncedAt
) {}
