package com.smarthome.gateway.shelly;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties(prefix = "shelly.cloud")
@Validated
public class ShellyCloudProperties {

    @NotBlank
    private String serverUri;
    @NotBlank
    private String authKey;
    private String devicesStatusPath = "/device/all_status";
    private String rpcPath = "/device/rpc";
    private String deviceListPath = "/v2/devices/get";
    private String deviceListsPath = "/interface/device/get_all_lists";

    public String getServerUri() { return serverUri; }
    public void setServerUri(String serverUri) { this.serverUri = serverUri; }
    public String getAuthKey() { return authKey; }
    public void setAuthKey(String authKey) { this.authKey = authKey; }
    public String getDevicesStatusPath() { return devicesStatusPath; }
    public void setDevicesStatusPath(String devicesStatusPath) { this.devicesStatusPath = devicesStatusPath; }
    public String getRpcPath() { return rpcPath; }
    public void setRpcPath(String rpcPath) { this.rpcPath = rpcPath; }
    public String getDeviceListPath() { return deviceListPath; }
    public void setDeviceListPath(String deviceListPath) { this.deviceListPath = deviceListPath; }
    public String getDeviceListsPath() { return deviceListsPath; }
    public void setDeviceListsPath(String deviceListsPath) { this.deviceListsPath = deviceListsPath; }
}
