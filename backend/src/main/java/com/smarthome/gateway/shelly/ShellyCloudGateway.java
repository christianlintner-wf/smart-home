package com.smarthome.gateway.shelly;

import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.gateway.ShellyWifiCapableGateway;
import com.smarthome.gateway.WifiConfig;
import com.smarthome.gateway.shelly.dto.ShellyDeviceStatusDto;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

@Component
public class ShellyCloudGateway implements ShellyWifiCapableGateway {

    private final ShellyApiClient apiClient;

    public ShellyCloudGateway(ShellyApiClient apiClient) {
        this.apiClient = apiClient;
    }

    @Override
    public DeviceVendor vendor() {
        return DeviceVendor.SHELLY;
    }

    @Override
    public List<Device> listDevices() {
        return apiClient.getAllStatus().values().stream()
                .map(this::toDevice)
                .toList();
    }

    private Device toDevice(ShellyDeviceStatusDto dto) {
        return new Device(dto.id(), DeviceVendor.SHELLY, dto.name(), null, null, dto.type(), dto.online(), Instant.now());
    }

    @Override
    public WifiConfig getWifiConfig(String vendorDeviceId) {
        throw new UnsupportedOperationException("implemented in Task 8");
    }

    @Override
    public void setWifiConfig(String vendorDeviceId, WifiConfig config) {
        throw new UnsupportedOperationException("implemented in Task 8");
    }

    public java.util.Map<String, ShellyDeviceStatusDto> currentDeviceStatuses() {
        return apiClient.getAllStatus();
    }
}
