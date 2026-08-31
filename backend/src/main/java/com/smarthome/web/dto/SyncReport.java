package com.smarthome.web.dto;

import com.smarthome.domain.DeviceVendor;

public record SyncReport(DeviceVendor vendor, int devicesCreated, int devicesUpdated, int zonesCreated) {}
