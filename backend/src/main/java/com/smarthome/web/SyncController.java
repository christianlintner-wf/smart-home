package com.smarthome.web;

import com.smarthome.domain.DeviceVendor;
import com.smarthome.service.DeviceSyncService;
import com.smarthome.web.dto.SyncReport;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class SyncController {

    private final DeviceSyncService deviceSyncService;

    public SyncController(DeviceSyncService deviceSyncService) {
        this.deviceSyncService = deviceSyncService;
    }

    @PostMapping("/sync/{vendor}")
    public SyncReport triggerSync(@PathVariable DeviceVendor vendor) {
        return deviceSyncService.sync(vendor);
    }
}
