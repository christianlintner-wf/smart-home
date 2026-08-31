package com.smarthome.web;

import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.service.DeviceService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class DeviceController {

    private final DeviceService deviceService;

    public DeviceController(DeviceService deviceService) {
        this.deviceService = deviceService;
    }

    @GetMapping("/devices")
    public List<Device> getDevices(@RequestParam(required = false) Long locationId,
                                    @RequestParam(required = false) Long zoneId,
                                    @RequestParam(required = false) DeviceVendor vendor) {
        return deviceService.list(locationId, zoneId, vendor);
    }
}
