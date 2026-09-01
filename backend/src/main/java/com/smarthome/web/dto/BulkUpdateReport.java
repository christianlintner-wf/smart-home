package com.smarthome.web.dto;

import java.util.List;

public record BulkUpdateReport(String jobId, String status, List<Item> items) {
    public record Item(String deviceId, String previousSsid, String newSsid, String status, String errorMessage) {}
}
