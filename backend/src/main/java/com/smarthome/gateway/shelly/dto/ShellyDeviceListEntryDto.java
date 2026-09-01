package com.smarthome.gateway.shelly.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record ShellyDeviceListEntryDto(
        String id,
        String name,
        @JsonProperty("room_id") Long roomId,
        @JsonProperty("cloud_online") boolean cloudOnline
) {}
