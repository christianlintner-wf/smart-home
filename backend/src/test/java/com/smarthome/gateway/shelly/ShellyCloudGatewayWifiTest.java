package com.smarthome.gateway.shelly;

import com.smarthome.gateway.WifiConfig;
import com.smarthome.gateway.WifiStationConfig;
import com.smarthome.gateway.shelly.dto.ShellyStationConfigDto;
import com.smarthome.gateway.shelly.dto.ShellyWifiConfigDto;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class ShellyCloudGatewayWifiTest {

    @Test
    void getWifiConfigMapsStaAndSta1() {
        ShellyApiClient apiClient = Mockito.mock(ShellyApiClient.class);
        when(apiClient.callRpc(eq("shellyplus1pm-abc123"), eq("WiFi.GetConfig"), isNull()))
                .thenReturn(new ShellyWifiConfigDto(
                        new ShellyStationConfigDto(true, "LINNET"),
                        new ShellyStationConfigDto(false, "Backup-Net")));

        ShellyCloudGateway gateway = new ShellyCloudGateway(apiClient, new com.fasterxml.jackson.databind.ObjectMapper());

        WifiConfig config = gateway.getWifiConfig("shellyplus1pm-abc123");

        assertThat(config.primary()).isEqualTo(new WifiStationConfig(true, "LINNET", null));
        assertThat(config.backup()).isEqualTo(new WifiStationConfig(false, "Backup-Net", null));
    }

    @Test
    void getWifiConfigHandlesRawMapFromJsonDeserialization() {
        ShellyApiClient apiClient = Mockito.mock(ShellyApiClient.class);
        // Simulates what RestClient.retrieve().body(Object.class) actually returns for real JSON —
        // a LinkedHashMap, not a typed DTO — proving the cast bug is fixed via ObjectMapper.convertValue.
        java.util.Map<String, Object> staMap = new java.util.LinkedHashMap<>();
        staMap.put("enable", true);
        staMap.put("ssid", "LINNET");
        java.util.Map<String, Object> rawResponse = new java.util.LinkedHashMap<>();
        rawResponse.put("sta", staMap);
        rawResponse.put("sta1", null);
        Mockito.when(apiClient.callRpc(eq("shellyplus1pm-abc123"), eq("WiFi.GetConfig"), isNull()))
                .thenReturn(rawResponse);

        ShellyCloudGateway gateway = new ShellyCloudGateway(apiClient, new com.fasterxml.jackson.databind.ObjectMapper());

        WifiConfig config = gateway.getWifiConfig("shellyplus1pm-abc123");

        assertThat(config.primary()).isEqualTo(new WifiStationConfig(true, "LINNET", null));
        assertThat(config.backup()).isNull();
    }

    @Test
    void setWifiConfigSendsStaOrSta1BasedOnGivenSlotConfig() {
        ShellyApiClient apiClient = Mockito.mock(ShellyApiClient.class);
        ShellyCloudGateway gateway = new ShellyCloudGateway(apiClient, new com.fasterxml.jackson.databind.ObjectMapper());

        WifiConfig config = new WifiConfig(
                new WifiStationConfig(true, "LINNET", "correct-pass"),
                null);

        gateway.setWifiConfig("shellyplus1pm-abc123", config);

        ArgumentCaptor<Object> paramsCaptor = ArgumentCaptor.forClass(Object.class);
        verify(apiClient).callRpc(eq("shellyplus1pm-abc123"), eq("WiFi.SetConfig"), paramsCaptor.capture());
        assertThat(paramsCaptor.getValue().toString()).contains("LINNET").contains("correct-pass");
    }
}
