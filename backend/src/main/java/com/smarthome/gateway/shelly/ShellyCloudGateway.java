package com.smarthome.gateway.shelly;

import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.gateway.ShellyWifiCapableGateway;
import com.smarthome.gateway.WifiConfig;
import com.smarthome.gateway.WifiStationConfig;
import com.smarthome.gateway.shelly.dto.ShellyDeviceStatusDto;
import com.smarthome.gateway.shelly.dto.ShellyStationConfigDto;
import com.smarthome.gateway.shelly.dto.ShellyWifiConfigDto;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

@Component
public class ShellyCloudGateway implements ShellyWifiCapableGateway {

    private final ShellyApiClient apiClient;
    private final ObjectMapper objectMapper;

    public ShellyCloudGateway(ShellyApiClient apiClient, ObjectMapper objectMapper) {
        this.apiClient = apiClient;
        this.objectMapper = objectMapper;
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
        Object rpcResult = apiClient.callRpc(vendorDeviceId, "WiFi.GetConfig", null);
        ShellyWifiConfigDto dto = objectMapper.convertValue(rpcResult, ShellyWifiConfigDto.class);
        return new WifiConfig(toStationConfig(dto.sta()), toStationConfig(dto.sta1()));
    }

    @Override
    public void setWifiConfig(String vendorDeviceId, WifiConfig config) {
        java.util.Map<String, Object> params = new java.util.HashMap<>();
        if (config.primary() != null) {
            params.put("sta", toRpcParams(config.primary()));
        }
        if (config.backup() != null) {
            params.put("sta1", toRpcParams(config.backup()));
        }
        apiClient.callRpc(vendorDeviceId, "WiFi.SetConfig", params);
    }

    private static WifiStationConfig toStationConfig(ShellyStationConfigDto dto) {
        if (dto == null) return null;
        return new WifiStationConfig(dto.enable(), dto.ssid(), null);
    }

    private static java.util.Map<String, Object> toRpcParams(WifiStationConfig station) {
        java.util.Map<String, Object> map = new java.util.HashMap<>();
        map.put("enable", station.enabled());
        map.put("ssid", station.ssid());
        map.put("pass", station.password());
        return map;
    }

    public java.util.Map<String, ShellyDeviceStatusDto> currentDeviceStatuses() {
        return apiClient.getAllStatus();
    }
}
