package com.smarthome.scheduling;

import com.smarthome.service.DeviceSyncService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class DeviceSyncScheduler {

    private final DeviceSyncService deviceSyncService;

    public DeviceSyncScheduler(DeviceSyncService deviceSyncService) {
        this.deviceSyncService = deviceSyncService;
    }

    @Scheduled(fixedDelayString = "${smarthome.sync.interval-ms:300000}")
    public void syncAllGateways() {
        deviceSyncService.syncAll();
    }
}
