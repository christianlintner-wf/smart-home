package com.smarthome.web;

import com.smarthome.service.BulkWifiUpdateService;
import com.smarthome.web.dto.BulkUpdateReport;
import com.smarthome.web.dto.BulkWifiUpdateRequest;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class BulkWifiUpdateController {

    private final BulkWifiUpdateService bulkWifiUpdateService;

    public BulkWifiUpdateController(BulkWifiUpdateService bulkWifiUpdateService) {
        this.bulkWifiUpdateService = bulkWifiUpdateService;
    }

    @PostMapping("/devices/wifi/bulk-update")
    public BulkUpdateReport bulkUpdateWifi(@RequestBody BulkWifiUpdateRequest request, Authentication authentication) {
        String jobId = bulkWifiUpdateService.startBulkUpdate(request, authentication.getName());
        return bulkWifiUpdateService.getReport(jobId);
    }

    @GetMapping("/devices/wifi/bulk-update/{jobId}")
    public BulkUpdateReport getBulkUpdateStatus(@PathVariable String jobId) {
        return bulkWifiUpdateService.getReport(jobId);
    }
}
