package com.smarthome.domain;

public record WifiNetwork(Long id, Long locationId, String ssid, String password, boolean isDefault) {}
