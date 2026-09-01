package com.smarthome.gateway.shelly;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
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
    private final ObjectMapper objectMapper;

    public ShellyApiClient(RestClient restClient, ShellyCloudProperties properties, ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public Map<String, ShellyDeviceStatusDto> getAllStatus() {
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

    public Map<String, com.smarthome.gateway.shelly.dto.ShellyDeviceListEntryDto> getDeviceList() {
        com.smarthome.gateway.shelly.dto.ShellyDeviceListResponse response = restClient.post()
                .uri(properties.getDeviceListPath())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(authKeyBody())
                .retrieve()
                .body(com.smarthome.gateway.shelly.dto.ShellyDeviceListResponse.class);

        return response.data().devices();
    }

    public Map<String, com.smarthome.gateway.shelly.dto.ShellyRoomDto> getDeviceRooms() {
        com.smarthome.gateway.shelly.dto.ShellyRoomListResponse response = restClient.post()
                .uri(properties.getDeviceListsPath())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(authKeyBody())
                .retrieve()
                .body(com.smarthome.gateway.shelly.dto.ShellyRoomListResponse.class);

        return response.data().rooms();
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
