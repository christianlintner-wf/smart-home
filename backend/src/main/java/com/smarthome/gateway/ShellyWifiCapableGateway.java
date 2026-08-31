package com.smarthome.gateway;

public interface ShellyWifiCapableGateway extends DeviceGateway {
    WifiConfig getWifiConfig(String vendorDeviceId);
    void setWifiConfig(String vendorDeviceId, WifiConfig config);
}
