package com.smarthome.gateway.shelly.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;

public record ShellyAllStatusResponse(boolean isok, Data data) {
    public record Data(@JsonProperty("devices_status") Map<String, ShellyDeviceStatusDto> devicesStatus) {}
}
