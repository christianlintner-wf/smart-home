package com.smarthome.web.dto;

import com.smarthome.domain.WifiSlot;

import java.util.List;

public record BulkWifiUpdateRequest(List<String> vendorDeviceIds, Long locationId, Long zoneId,
                                     WifiSlot slot, Long wifiNetworkId) {}
