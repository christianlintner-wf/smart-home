package com.smarthome.domain;

import java.time.Instant;

public record WifiUpdateLog(
        Long id, String vendorDeviceId, WifiSlot slot, String previousSsid, String newSsid,
        String status, String errorMessage, String triggeredBy, Instant timestamp
) {}
