package com.smarthome.gateway.shelly;

import com.smarthome.gateway.shelly.dto.ShellyAllStatusResponse;
import com.smarthome.gateway.shelly.dto.ShellyDeviceStatusDto;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.util.Map;

public class ShellyApiClient {

    private final RestClient restClient;
    private final ShellyCloudProperties properties;

    public ShellyApiClient(RestClient restClient, ShellyCloudProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    public Map<String, ShellyDeviceStatusDto> getAllStatus() {
        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("auth_key", properties.getAuthKey());

        ShellyAllStatusResponse response = restClient.post()
                .uri(properties.getDevicesStatusPath())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(body)
                .retrieve()
                .body(ShellyAllStatusResponse.class);

        return response.data().devicesStatus();
    }

    public Object callRpc(String vendorDeviceId, String method, Object params) {
        return restClient.post()
                .uri(properties.getRpcPath())
                .contentType(MediaType.APPLICATION_JSON)
                .body(new RpcRequest(vendorDeviceId, properties.getAuthKey(), method, params))
                .retrieve()
                .body(Object.class);
    }

    private record RpcRequest(String id, String authKey, String method, Object params) {}
}
