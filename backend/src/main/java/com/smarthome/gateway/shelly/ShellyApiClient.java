package com.smarthome.gateway.shelly;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.gateway.shelly.dto.ShellyAllStatusResponse;
import com.smarthome.gateway.shelly.dto.ShellyDeviceListResponse;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.util.Map;

public class ShellyApiClient {

    private final RestClient restClient;
    private final ShellyCloudProperties properties;
    private final ObjectMapper objectMapper;

    public ShellyApiClient(RestClient restClient, ShellyCloudProperties properties, ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public Map<String, com.fasterxml.jackson.databind.JsonNode> getAllStatus() {
        ShellyAllStatusResponse response = restClient.post()
                .uri(properties.getDevicesStatusPath())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(authKeyBody())
                .retrieve()
                .body(ShellyAllStatusResponse.class);

        return response.data().devicesStatus();
    }

    public Object callRpc(String vendorDeviceId, String method, Object params) {
        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("id", vendorDeviceId);
        body.add("auth_key", properties.getAuthKey());
        body.add("method", method);
        if (params != null) {
            body.add("params", writeParams(params));
        }

        return restClient.post()
                .uri(properties.getRpcPath())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(body)
                .retrieve()
                .body(Object.class);
    }

    /**
     * Fetches devices and rooms in a single call: both are returned in one envelope by
     * the Shelly Cloud device-list endpoint, and this is the only method that calls it.
     */
    public ShellyDeviceListResponse.Data getDeviceListing() {
        ShellyDeviceListResponse response = restClient.post()
                .uri(properties.getDeviceListsPath())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(authKeyBody())
                .retrieve()
                .body(ShellyDeviceListResponse.class);

        return response.data();
    }

    private MultiValueMap<String, String> authKeyBody() {
        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("auth_key", properties.getAuthKey());
        return body;
    }

    private String writeParams(Object params) {
        try {
            return objectMapper.writeValueAsString(params);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Could not serialize RPC params", e);
        }
    }
}
