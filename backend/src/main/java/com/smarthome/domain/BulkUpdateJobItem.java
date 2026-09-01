package com.smarthome.domain;

public record BulkUpdateJobItem(
        String jobId, String vendorDeviceId, String previousSsid, String newSsid, String status, String errorMessage
) {}
