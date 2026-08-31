package com.smarthome.gateway.shelly.dto;

public record ShellyDeviceStatusDto(String id, String name, String type, Long roomId, String roomName, boolean online) {}
