package com.smarthome.gateway;

public record WifiConfig(WifiStationConfig primary, WifiStationConfig backup) {}
