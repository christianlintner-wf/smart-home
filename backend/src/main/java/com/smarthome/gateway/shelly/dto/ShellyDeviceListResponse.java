package com.smarthome.gateway.shelly.dto;

import java.util.Map;

public record ShellyDeviceListResponse(boolean isok, Data data) {
    public record Data(Map<String, ShellyDeviceListEntryDto> devices, Map<String, ShellyRoomDto> rooms) {}
}
