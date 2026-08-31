package com.smarthome.gateway.shelly;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ShellyApiClientTest {

    @Test
    void getAllStatusParsesDeviceMap() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://shelly-api.example.com");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        server.expect(requestTo("https://shelly-api.example.com/device/all_status"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andRespond(withSuccess("""
                    {
                      "isok": true,
                      "data": {
                        "devices_status": {
                          "shellyplus1pm-abc123": {
                            "id": "shellyplus1pm-abc123",
                            "name": "Plug 1",
                            "type": "PLUS_1PM",
                            "roomId": 42,
                            "roomName": "Wohnzimmer",
                            "online": true
                          }
                        }
                      }
                    }
                    """, MediaType.APPLICATION_JSON));

        ShellyCloudProperties properties = new ShellyCloudProperties();
        properties.setServerUri("https://shelly-api.example.com");
        properties.setAuthKey("test-key");

        ShellyApiClient client = new ShellyApiClient(restClient, properties);

        Map<String, com.smarthome.gateway.shelly.dto.ShellyDeviceStatusDto> result = client.getAllStatus();

        assertThat(result).containsKey("shellyplus1pm-abc123");
        assertThat(result.get("shellyplus1pm-abc123").roomName()).isEqualTo("Wohnzimmer");
        server.verify();
    }
}
