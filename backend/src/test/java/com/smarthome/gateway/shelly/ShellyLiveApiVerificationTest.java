package com.smarthome.gateway.shelly;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Manual, read-only verification against the REAL Shelly Cloud API, using the real
 * auth key sourced from Vault. Never invoked by the default {@code test} task (tagged
 * "live", excluded there) — run explicitly with {@code ./gradlew liveVerification}.
 * Requires VAULT_URI / VAULT_TOKEN in the environment.
 *
 * Confirmed against a real account (see issue #3): {@code device/all_status} accepts
 * form-encoded {@code auth_key} (snake_case) — this is what ShellyApiClient sends.
 * {@code device/rpc}'s exact accepted method name/format is still open (issue #5);
 * this test only exercises the confirmed auth format for it, not a method-name guess,
 * to avoid burning the account's rate limit on repeated runs.
 *
 * Also probes {@code interface/device/get_all_lists} (issue #4): confirmed against a real
 * account to return {@code data.devices} (id/name/room_id/cloud_online, used for device
 * metadata) and {@code data.rooms} (room id -> name) in one envelope. {@code v2/devices/get}
 * was tried first but returns a bare JSON array with no name/room fields at all, so it is
 * not used for metadata.
 */
@Tag("live")
@SpringBootTest(
        classes = ShellyLiveApiVerificationTest.LiveConfig.class,
        properties = {
                "spring.config.import=vault://",
                "spring.cloud.vault.enabled=true",
                "spring.cloud.vault.uri=${VAULT_URI}",
                "spring.cloud.vault.authentication=TOKEN",
                "spring.cloud.vault.token=${VAULT_TOKEN}",
                "spring.cloud.vault.fail-fast=true",
                "spring.cloud.vault.kv.enabled=true",
                "spring.cloud.vault.kv.backend=secret",
                "spring.cloud.vault.kv.default-context=smarthome"
        }
)
class ShellyLiveApiVerificationTest {

    @Configuration
    @org.springframework.boot.context.properties.EnableConfigurationProperties(ShellyCloudProperties.class)
    static class LiveConfig {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }

    @Autowired
    private ShellyCloudProperties properties;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void getAllStatusAcceptsFormEncodedAuthKey() throws Exception {
        RestClient restClient = RestClient.create(properties.getServerUri());
        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("auth_key", properties.getAuthKey());

        try {
            String raw = restClient.post()
                    .uri(properties.getDevicesStatusPath())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            JsonNode root = objectMapper.readTree(raw);
            System.out.println("[live] isok=" + root.path("isok").asBoolean()
                    + ", device count=" + root.path("data").path("devices_status").size());
        } catch (RestClientResponseException ex) {
            System.out.println("[live] HTTP " + ex.getStatusCode() + " body: " + ex.getResponseBodyAsString());
            throw ex;
        }
    }

    @Test
    void rpcFormEncodedAuthKeyPassesAuthButMethodIsUnresolved() {
        RestClient restClient = RestClient.create(properties.getServerUri());
        String deviceId = firstDeviceId(restClient);
        if (deviceId == null) {
            System.out.println("[live] no device id available — skipping RPC probe");
            return;
        }

        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("id", deviceId);
        body.add("auth_key", properties.getAuthKey());
        body.add("method", "WiFi.GetConfig");
        body.add("params", "{}");

        try {
            String raw = restClient.post()
                    .uri(properties.getRpcPath())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            System.out.println("[live] unexpected success, body: " + raw);
        } catch (RestClientResponseException ex) {
            // As of issue #3/#5: expect 404 "method not found", NOT 401 (auth is confirmed working).
            // A 401 here would mean the auth format regressed; a 404 confirms only the method/format
            // question from #5 remains open.
            System.out.println("[live] HTTP " + ex.getStatusCode() + " body: " + ex.getResponseBodyAsString());
        }
    }

    @Test
    void deviceListsEndpointAuthAndShape() {
        RestClient restClient = RestClient.create(properties.getServerUri());
        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("auth_key", properties.getAuthKey());

        try {
            String raw = restClient.post()
                    .uri(properties.getDeviceListsPath())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            System.out.println("[live] " + properties.getDeviceListsPath() + " HTTP 200, body head: "
                    + raw.substring(0, Math.min(500, raw.length())));
        } catch (RestClientResponseException ex) {
            System.out.println("[live] " + properties.getDeviceListsPath() + " HTTP " + ex.getStatusCode()
                    + " body: " + ex.getResponseBodyAsString());
        }
    }

    private String firstDeviceId(RestClient restClient) {
        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("auth_key", properties.getAuthKey());
        try {
            String raw = restClient.post()
                    .uri(properties.getDevicesStatusPath())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            JsonNode devicesStatus = objectMapper.readTree(raw).path("data").path("devices_status");
            if (devicesStatus.isObject() && devicesStatus.fieldNames().hasNext()) {
                return devicesStatus.fieldNames().next();
            }
        } catch (Exception ignored) {
            // fall through to null
        }
        return null;
    }
}
