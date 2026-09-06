package com.smarthome.gateway.shelly;

import com.fasterxml.jackson.databind.ObjectMapper;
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
                          "7c87ce7383b4": {
                            "code": "SNSW-001P16EU",
                            "sys": {"mac": "7c87ce7383b4"},
                            "wifi": {"sta_ip": "192.168.1.50", "ssid": "LINNET"},
                            "id": "7c87ce7383b4",
                            "cloud": {"connected": true}
                          }
                        }
                      }
                    }
                    """, MediaType.APPLICATION_JSON));

        ShellyCloudProperties properties = new ShellyCloudProperties();
        properties.setServerUri("https://shelly-api.example.com");
        properties.setAuthKey("test-key");

        ShellyApiClient client = new ShellyApiClient(restClient, properties, new ObjectMapper());

        Map<String, com.fasterxml.jackson.databind.JsonNode> result = client.getAllStatus();

        assertThat(result).containsKey("7c87ce7383b4");
        assertThat(result.get("7c87ce7383b4").path("wifi").path("ssid").asText()).isEqualTo("LINNET");
        server.verify();
    }

    @Test
    void callRpcSendsFormEncodedAuthKeyConsistentWithGetAllStatus() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://shelly-api.example.com");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        org.springframework.util.MultiValueMap<String, String> expectedForm = new org.springframework.util.LinkedMultiValueMap<>();
        expectedForm.add("id", "shellyplus1pm-abc123");
        expectedForm.add("auth_key", "test-key");
        expectedForm.add("method", "WiFi.GetConfig");

        server.expect(requestTo("https://shelly-api.example.com/device/rpc"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andExpect(content().formData(expectedForm))
                .andRespond(withSuccess("""
                    {"sta": {"enable": true, "ssid": "LINNET"}, "sta1": null}
                    """, MediaType.APPLICATION_JSON));

        ShellyCloudProperties properties = new ShellyCloudProperties();
        properties.setServerUri("https://shelly-api.example.com");
        properties.setAuthKey("test-key");

        ShellyApiClient client = new ShellyApiClient(restClient, properties, new ObjectMapper());

        Object result = client.callRpc("shellyplus1pm-abc123", "WiFi.GetConfig", null);

        assertThat(result).isNotNull();
        server.verify();
    }

    @Test
    void getDeviceListParsesMetadataMap() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://shelly-api.example.com");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        server.expect(requestTo("https://shelly-api.example.com/interface/device/get_all_lists"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andRespond(withSuccess("""
                    {
                      "isok": true,
                      "data": {
                        "devices": {
                          "7c87ce7383b4": {
                            "id": "7c87ce7383b4",
                            "name": "Internet",
                            "room_id": 1,
                            "cloud_online": true
                          }
                        }
                      }
                    }
                    """, MediaType.APPLICATION_JSON));

        ShellyCloudProperties properties = new ShellyCloudProperties();
        properties.setServerUri("https://shelly-api.example.com");
        properties.setAuthKey("test-key");

        ShellyApiClient client = new ShellyApiClient(restClient, properties, new ObjectMapper());

        Map<String, com.smarthome.gateway.shelly.dto.ShellyDeviceListEntryDto> result = client.getDeviceList();

        assertThat(result).containsKey("7c87ce7383b4");
        assertThat(result.get("7c87ce7383b4").name()).isEqualTo("Internet");
        assertThat(result.get("7c87ce7383b4").roomId()).isEqualTo(1L);
        assertThat(result.get("7c87ce7383b4").cloudOnline()).isTrue();
        server.verify();
    }

    @Test
    void getDeviceRoomsParsesRoomMap() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://shelly-api.example.com");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        server.expect(requestTo("https://shelly-api.example.com/interface/device/get_all_lists"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andRespond(withSuccess("""
                    {
                      "isok": true,
                      "data": {
                        "rooms": {
                          "1": {"id": 1, "name": "BKK"}
                        }
                      }
                    }
                    """, MediaType.APPLICATION_JSON));

        ShellyCloudProperties properties = new ShellyCloudProperties();
        properties.setServerUri("https://shelly-api.example.com");
        properties.setAuthKey("test-key");

        ShellyApiClient client = new ShellyApiClient(restClient, properties, new ObjectMapper());

        Map<String, com.smarthome.gateway.shelly.dto.ShellyRoomDto> result = client.getDeviceRooms();

        assertThat(result.get("1").id()).isEqualTo(1L);
        assertThat(result.get("1").name()).isEqualTo("BKK");
        server.verify();
    }
}
