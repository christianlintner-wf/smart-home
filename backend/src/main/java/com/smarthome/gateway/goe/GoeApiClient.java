package com.smarthome.gateway.goe;

import com.smarthome.gateway.goe.dto.GoeStatusDto;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;

public class GoeApiClient {

    private final RestClient restClient;

    public GoeApiClient(RestClient restClient) {
        this.restClient = restClient;
    }

    public GoeStatusDto getStatus(String serial, String token) {
        return restClient.get()
                .uri("https://{serial}.api.v3.go-e.io/api/status?filter=car", serial)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .retrieve()
                .body(GoeStatusDto.class);
    }
}
