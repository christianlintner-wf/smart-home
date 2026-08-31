package com.smarthome.web;

import com.smarthome.domain.DeviceWifiAssignment;
import com.smarthome.service.DeviceWifiService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class DeviceWifiController {

    private final DeviceWifiService deviceWifiService;

    public DeviceWifiController(DeviceWifiService deviceWifiService) {
        this.deviceWifiService = deviceWifiService;
    }

    @GetMapping("/devices/{vendorDeviceId}/wifi")
    public List<DeviceWifiAssignment> getDeviceWifi(@PathVariable String vendorDeviceId) {
        return deviceWifiService.list(vendorDeviceId);
    }
}
