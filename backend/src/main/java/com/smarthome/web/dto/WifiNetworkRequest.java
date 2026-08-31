package com.smarthome.web.dto;

import jakarta.validation.constraints.NotBlank;

public record WifiNetworkRequest(@NotBlank String ssid, @NotBlank String password, boolean isDefault) {}
