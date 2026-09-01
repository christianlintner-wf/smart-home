package com.smarthome.gateway.shelly.dto;

import java.util.Map;

public record ShellyRoomListResponse(boolean isok, Data data) {
    public record Data(Map<String, ShellyRoomDto> rooms) {}
}
