package com.smarthome.gateway.shelly.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ShellyDeviceStatusDto(
        String id,
        String code,
        SysDto sys,
        WifiDto wifi,
        CloudDto cloud
) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SysDto(String mac) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record WifiDto(String ssid, @JsonProperty("sta_ip") String staIp) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CloudDto(boolean connected) {}
}
