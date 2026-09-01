# Shelly Device DTO & Fleet-Scoping Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Fix `ShellyDeviceStatusDto`/`ShellyCloudGateway.listDevices()` so they match the real, heterogeneous Shelly Cloud fleet response, scope v1 support to Gen2/3 WiFi switches/plugs only, and resolve device name + zone from a separate Shelly Cloud metadata endpoint instead of nonexistent fields.

**Architecture:** `ShellyApiClient` gains two new endpoint methods (`getDeviceList()`, `getDeviceRooms()`) alongside the existing `getAllStatus()`/`callRpc()`. `ShellyAllStatusResponse` is changed to carry raw `JsonNode` per device (the four real device categories are too structurally different for one strict record). `ShellyCloudGateway.listDevices()` filters to entries with a `wifi` object, converts only those to the new `ShellyDeviceStatusDto`, and joins in name/room from the new metadata endpoint (resiliently — endpoint failure never fails the sync). `DeviceSyncService` is rewired to resolve zones from that same metadata instead of the (never-populated) old DTO fields.

**Tech Stack:** Java 21, Spring Boot (RestClient, Spring Data JPA, Flyway), Jackson, JUnit 5 + AssertJ + Mockito, Testcontainers (PostgreSQL) for `AbstractIntegrationTest`-based tests — these require Docker to run.

**Spec:** `docs/superpowers/specs/2026-09-01-shelly-device-dto-design.md`

## Global Constraints

- Nur Gen2/Gen3 WiFi-Switches/Plugs (Einträge mit `wifi`-Objekt) werden zu `Device` gemappt; alle anderen Kategorien werden beim Sync erkannt und übersprungen (DEBUG-Log), nie als Fehler behandelt.
- Fehler bei den Shelly-Metadaten-Endpunkten (Name/Room) dürfen den gesamten Sync nicht abbrechen — Fallback: `name = null`, keine Zonen-Zuordnung, WARN-Log; ein bereits bekannter Name wird bei einem späteren fehlgeschlagenen Metadaten-Call NICHT mit `null` überschrieben.
- Auth gegenüber der Shelly Cloud ausschließlich über Form-encoded `auth_key` (kein Session-Cookie/Bearer) — bereits etabliertes Muster aus `device/all_status`/`device/rpc`.
- Live-Tests sind mit `@Tag("live")` markiert, nicht Teil des Standard-`test`-Tasks, laufen nur explizit über `./gradlew liveVerification` gegen den echten Account (Vault-Auth-Key).
- Alle `AbstractIntegrationTest`-basierten Tests benötigen Docker (Testcontainers/PostgreSQL) — falls in der Ausführungsumgebung kein Docker verfügbar ist, sind diese Tests nicht lokal verifizierbar; das ist ein bestehendes, nicht neu eingeführtes Repo-Verhalten.

---

## File Structure

**Neue Dateien:**
- `backend/src/main/resources/db/migration/V7__device_name_nullable.sql` — relaxes `device.name` to nullable.
- `backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyDeviceListEntryDto.java` — device metadata (name, room, cloud-online) from `v2/devices/get`.
- `backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyDeviceListResponse.java` — envelope for `v2/devices/get`.
- `backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyRoomDto.java` — room id/name from `interface/device/get_all_lists`.
- `backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyRoomListResponse.java` — envelope for `interface/device/get_all_lists`.
- `backend/src/test/java/com/smarthome/persistence/DeviceRepositoryTest.java` — verifies `device.name` can be null.

**Geänderte Dateien:**
- `backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyDeviceStatusDto.java` — new nested shape (`id`, `code`, `sys.mac`, `wifi.ssid`/`wifi.sta_ip`, `cloud.connected`).
- `backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyAllStatusResponse.java` — `devicesStatus` becomes `Map<String, JsonNode>`.
- `backend/src/main/java/com/smarthome/gateway/shelly/ShellyCloudProperties.java` — adds `deviceListPath`, `deviceListsPath`.
- `backend/src/main/java/com/smarthome/gateway/shelly/ShellyApiClient.java` — adds `getDeviceList()`, `getDeviceRooms()`; `getAllStatus()` return type changes.
- `backend/src/main/java/com/smarthome/gateway/shelly/ShellyCloudGateway.java` — filters + joins metadata; `currentDeviceStatuses()` replaced by `currentDeviceMetadata()`/`currentRoomNames()`.
- `backend/src/main/java/com/smarthome/service/DeviceSyncService.java` — zone resolution reads the new metadata map instead of the old DTO fields; name overwrite guarded against `null`.
- `backend/src/main/java/com/smarthome/persistence/entity/DeviceEntity.java` — `name` column no longer `nullable = false`.
- `backend/src/main/resources/application.yml`, `backend/src/test/resources/application.yml` — new `shelly.cloud.device-list-path`/`device-lists-path` entries.
- `backend/src/test/java/com/smarthome/gateway/shelly/ShellyCloudGatewayTest.java` — rewritten for the new filtering/join behavior.
- `backend/src/test/java/com/smarthome/gateway/shelly/ShellyApiClientTest.java` — `getAllStatusParsesDeviceMap` updated to a real payload; two new tests for the metadata endpoints.
- `backend/src/test/java/com/smarthome/service/DeviceSyncServiceTest.java` — mocks updated to the new metadata API; new tests for null-name creation and name-preservation-on-failure.
- `backend/src/test/java/com/smarthome/service/DeviceSyncServiceWifiTest.java` — mock updated to the new metadata API.
- `backend/src/test/java/com/smarthome/gateway/shelly/ShellyLiveApiVerificationTest.java` — two new `@Tag("live")` probes for the metadata endpoints.

---

### Task 1: Make `device.name` nullable

**Files:**
- Create: `backend/src/main/resources/db/migration/V7__device_name_nullable.sql`
- Modify: `backend/src/main/java/com/smarthome/persistence/entity/DeviceEntity.java:17-18`
- Test: `backend/src/test/java/com/smarthome/persistence/DeviceRepositoryTest.java`

**Interfaces:**
- Consumes: existing `DeviceEntity(String vendorDeviceId, String vendor, String name, Long locationId, Long zoneId, String deviceType, boolean isOnline, Instant lastSyncedAt)` constructor — unchanged signature, `name` now accepts `null`.
- Produces: nothing new consumed by later tasks; later tasks rely on `device.name` being persistable as `null`.

- [ ] **Step 1: Write the failing test**

Create `backend/src/test/java/com/smarthome/persistence/DeviceRepositoryTest.java`:

```java
package com.smarthome.persistence;

import com.smarthome.AbstractIntegrationTest;
import com.smarthome.persistence.entity.DeviceEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class DeviceRepositoryTest extends AbstractIntegrationTest {

    @Autowired DeviceRepository repository;

    @Test
    void savesDeviceWithNullNameWhenMetadataUnavailable() {
        DeviceEntity saved = repository.save(new DeviceEntity(
                "device-null-name-1", "SHELLY", null, null, null, "SNSW-001P16EU", true, Instant.now()));

        assertThat(repository.findById(saved.getVendorDeviceId())).isPresent();
        assertThat(repository.findById(saved.getVendorDeviceId()).get().getName()).isNull();
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew test --tests "com.smarthome.persistence.DeviceRepositoryTest"` (requires Docker for Testcontainers)
Expected: FAIL — either a Hibernate schema validation error at context startup (`name` is `NOT NULL` in the DB but the test tries to persist `null`) or a `DataIntegrityViolationException`/`PropertyValueException` on save.

- [ ] **Step 3: Write minimal implementation**

Create `backend/src/main/resources/db/migration/V7__device_name_nullable.sql`:

```sql
-- V7__device_name_nullable.sql
ALTER TABLE device ALTER COLUMN name DROP NOT NULL;
```

Modify `backend/src/main/java/com/smarthome/persistence/entity/DeviceEntity.java` line 17-18, from:

```java
    @Column(nullable = false)
    private String name;
```

to:

```java
    @Column
    private String name;
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew test --tests "com.smarthome.persistence.DeviceRepositoryTest"`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/resources/db/migration/V7__device_name_nullable.sql \
        backend/src/main/java/com/smarthome/persistence/entity/DeviceEntity.java \
        backend/src/test/java/com/smarthome/persistence/DeviceRepositoryTest.java
git commit -m "Allow null device name (Shelly metadata endpoint may be unavailable)"
```

---

### Task 2: Shelly device-list & room-list client methods (additive)

**Files:**
- Create: `backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyDeviceListEntryDto.java`
- Create: `backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyDeviceListResponse.java`
- Create: `backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyRoomDto.java`
- Create: `backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyRoomListResponse.java`
- Modify: `backend/src/main/java/com/smarthome/gateway/shelly/ShellyCloudProperties.java`
- Modify: `backend/src/main/java/com/smarthome/gateway/shelly/ShellyApiClient.java`
- Modify: `backend/src/main/resources/application.yml`
- Modify: `backend/src/test/resources/application.yml`
- Test: `backend/src/test/java/com/smarthome/gateway/shelly/ShellyApiClientTest.java`

**Interfaces:**
- Consumes: `ShellyCloudProperties` (existing `getServerUri()`/`getAuthKey()`), `RestClient` (existing field in `ShellyApiClient`).
- Produces: `ShellyApiClient.getDeviceList(): Map<String, ShellyDeviceListEntryDto>`, `ShellyApiClient.getDeviceRooms(): Map<String, ShellyRoomDto>` — consumed by Task 3.
  `ShellyDeviceListEntryDto(String id, String name, Long roomId, boolean cloudOnline)`, `ShellyRoomDto(Long id, String name)` — field names/types consumed by Task 3.

- [ ] **Step 1: Write the failing tests**

Add to `backend/src/test/java/com/smarthome/gateway/shelly/ShellyApiClientTest.java` (new methods, keep the two existing test methods as-is for now):

```java
    @Test
    void getDeviceListParsesMetadataMap() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://shelly-api.example.com");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        server.expect(requestTo("https://shelly-api.example.com/v2/devices/get"))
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
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew test --tests "com.smarthome.gateway.shelly.ShellyApiClientTest"`
Expected: FAIL with compile errors (`getDeviceList()`/`getDeviceRooms()` and the DTOs don't exist yet).

- [ ] **Step 3: Write minimal implementation**

Create `backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyDeviceListEntryDto.java`:

```java
package com.smarthome.gateway.shelly.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record ShellyDeviceListEntryDto(
        String id,
        String name,
        @JsonProperty("room_id") Long roomId,
        @JsonProperty("cloud_online") boolean cloudOnline
) {}
```

Create `backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyDeviceListResponse.java`:

```java
package com.smarthome.gateway.shelly.dto;

import java.util.Map;

public record ShellyDeviceListResponse(boolean isok, Data data) {
    public record Data(Map<String, ShellyDeviceListEntryDto> devices) {}
}
```

Create `backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyRoomDto.java`:

```java
package com.smarthome.gateway.shelly.dto;

public record ShellyRoomDto(Long id, String name) {}
```

Create `backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyRoomListResponse.java`:

```java
package com.smarthome.gateway.shelly.dto;

import java.util.Map;

public record ShellyRoomListResponse(boolean isok, Data data) {
    public record Data(Map<String, ShellyRoomDto> rooms) {}
}
```

Modify `backend/src/main/java/com/smarthome/gateway/shelly/ShellyCloudProperties.java` — add two fields and their accessors (insert after the existing `rpcPath` field/accessors):

```java
    private String deviceListPath = "/v2/devices/get";
    private String deviceListsPath = "/interface/device/get_all_lists";
```

```java
    public String getDeviceListPath() { return deviceListPath; }
    public void setDeviceListPath(String deviceListPath) { this.deviceListPath = deviceListPath; }
    public String getDeviceListsPath() { return deviceListsPath; }
    public void setDeviceListsPath(String deviceListsPath) { this.deviceListsPath = deviceListsPath; }
```

Modify `backend/src/main/java/com/smarthome/gateway/shelly/ShellyApiClient.java` — replace the `getAllStatus()` method's body-building with a shared helper, and add the two new methods:

```java
    public Map<String, ShellyDeviceStatusDto> getAllStatus() {
        ShellyAllStatusResponse response = restClient.post()
                .uri(properties.getDevicesStatusPath())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(authKeyBody())
                .retrieve()
                .body(ShellyAllStatusResponse.class);

        return response.data().devicesStatus();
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
```

(Leave `callRpc()` and `writeParams()` untouched — `callRpc()` needs `id` first in the form body, so it keeps building its own `MultiValueMap` directly.)

Note: `getAllStatus()`'s return type here is still `Map<String, ShellyDeviceStatusDto>` — Task 3 changes it to `Map<String, JsonNode>` together with the DTO/response shape change, since those three things must change atomically to keep the code compiling.

Modify `backend/src/main/resources/application.yml` — in the `shelly.cloud` block, after `rpc-path: /device/rpc`, add:

```yaml
    device-list-path: /v2/devices/get
    device-lists-path: /interface/device/get_all_lists
```

Modify `backend/src/test/resources/application.yml` — in the `shelly.cloud` block, after `rpc-path: /device/rpc`, add the same two lines.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew test --tests "com.smarthome.gateway.shelly.ShellyApiClientTest"`
Expected: PASS (all four tests — the two new ones plus the two pre-existing ones, which are unaffected by this task).

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyDeviceListEntryDto.java \
        backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyDeviceListResponse.java \
        backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyRoomDto.java \
        backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyRoomListResponse.java \
        backend/src/main/java/com/smarthome/gateway/shelly/ShellyCloudProperties.java \
        backend/src/main/java/com/smarthome/gateway/shelly/ShellyApiClient.java \
        backend/src/main/resources/application.yml \
        backend/src/test/resources/application.yml \
        backend/src/test/java/com/smarthome/gateway/shelly/ShellyApiClientTest.java
git commit -m "Add Shelly Cloud device-list and room-list client methods"
```

---

### Task 3: New status DTO, robust filtering, gateway join, and DeviceSyncService rewire

This is the core rewiring task: the new `ShellyDeviceStatusDto` shape, `ShellyAllStatusResponse`'s switch to raw `JsonNode`, `ShellyCloudGateway`'s filter+join logic, and `DeviceSyncService`'s zone resolution all change together because none of them compiles independently against the others.

**Files:**
- Modify: `backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyDeviceStatusDto.java`
- Modify: `backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyAllStatusResponse.java`
- Modify: `backend/src/main/java/com/smarthome/gateway/shelly/ShellyApiClient.java` (return type only)
- Modify: `backend/src/main/java/com/smarthome/gateway/shelly/ShellyCloudGateway.java`
- Modify: `backend/src/main/java/com/smarthome/service/DeviceSyncService.java`
- Test: `backend/src/test/java/com/smarthome/gateway/shelly/ShellyCloudGatewayTest.java`
- Test: `backend/src/test/java/com/smarthome/gateway/shelly/ShellyApiClientTest.java` (`getAllStatusParsesDeviceMap`)
- Test: `backend/src/test/java/com/smarthome/service/DeviceSyncServiceTest.java`
- Test: `backend/src/test/java/com/smarthome/service/DeviceSyncServiceWifiTest.java`

**Interfaces:**
- Consumes: `ShellyApiClient.getDeviceList()`/`getDeviceRooms()` (Task 2), `ShellyDeviceListEntryDto`/`ShellyRoomDto` (Task 2), nullable `device.name` (Task 1).
- Produces: `ShellyCloudGateway.currentDeviceMetadata(): Map<String, ShellyDeviceListEntryDto>`, `ShellyCloudGateway.currentRoomNames(): Map<Long, String>` — replace the removed `currentDeviceStatuses()`; consumed by `DeviceSyncService` in this same task.

- [ ] **Step 1: Write the failing gateway tests**

Replace the full content of `backend/src/test/java/com/smarthome/gateway/shelly/ShellyCloudGatewayTest.java`:

```java
package com.smarthome.gateway.shelly;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.gateway.shelly.dto.ShellyDeviceListEntryDto;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ShellyCloudGatewayTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static JsonNode json(String raw) {
        try {
            return MAPPER.readTree(raw);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static final String WIFI_SWITCH = """
            {
              "switch:0": {"output": false, "apower": 0},
              "code": "SNSW-001P16EU",
              "sys": {"mac": "7c87ce7383b4", "uptime": 12345},
              "wifi": {"sta_ip": "192.168.1.50", "ssid": "LINNET", "rssi": -57},
              "id": "7c87ce7383b4",
              "cloud": {"connected": true}
            }
            """;

    private static final String BLE_SENSOR = """
            {
              "mac": "aabbccddeeff",
              "bat": {"value": 93, "voltage": 5.7},
              "tmp": {"value": 23.8, "tC": 23.8},
              "wifi_sta": {"connected": true, "ssid": "LINNET", "ip": "192.168.1.60"},
              "sensor": {"state": "close"},
              "_sleeping": true
            }
            """;

    private static final String BLU_MOTION = """
            {
              "motion:0": {"motion": false},
              "_dev_info": {"id": "XB6xxxxx", "gen": "GBLE", "code": "SBMO-003Z", "online": true}
            }
            """;

    private static final String VIRTUAL_GROUP = """
            {
              "id": "1705085590760",
              "mode": "heat",
              "type": "THERMOSTAT",
              "family": "thermostat",
              "thermostat": [{"_enabled": false, "base_temp": 22}]
            }
            """;

    @Test
    void listDevicesMapsWifiSwitchWithNameFromMetadata() {
        ShellyApiClient apiClient = Mockito.mock(ShellyApiClient.class);
        Mockito.when(apiClient.getAllStatus()).thenReturn(Map.of("7c87ce7383b4", json(WIFI_SWITCH)));
        Mockito.when(apiClient.getDeviceList()).thenReturn(Map.of(
                "7c87ce7383b4", new ShellyDeviceListEntryDto("7c87ce7383b4", "Plug 1", 42L, true)));

        ShellyCloudGateway gateway = new ShellyCloudGateway(apiClient, MAPPER);

        List<Device> devices = gateway.listDevices();

        assertThat(devices).hasSize(1);
        Device device = devices.get(0);
        assertThat(device.vendorDeviceId()).isEqualTo("7c87ce7383b4");
        assertThat(device.vendor()).isEqualTo(DeviceVendor.SHELLY);
        assertThat(device.name()).isEqualTo("Plug 1");
        assertThat(device.deviceType()).isEqualTo("SNSW-001P16EU");
        assertThat(device.isOnline()).isTrue();
        assertThat(device.locationId()).isNull();
        assertThat(device.zoneId()).isNull();
        assertThat(gateway.vendor()).isEqualTo(DeviceVendor.SHELLY);
    }

    @Test
    void listDevicesSkipsNonWifiCategories() {
        ShellyApiClient apiClient = Mockito.mock(ShellyApiClient.class);
        Mockito.when(apiClient.getAllStatus()).thenReturn(Map.of(
                "7c87ce7383b4", json(WIFI_SWITCH),
                "aabbccddeeff", json(BLE_SENSOR),
                "xb6motion1", json(BLU_MOTION),
                "1705085590760", json(VIRTUAL_GROUP)
        ));
        Mockito.when(apiClient.getDeviceList()).thenReturn(Map.of());

        ShellyCloudGateway gateway = new ShellyCloudGateway(apiClient, MAPPER);

        List<Device> devices = gateway.listDevices();

        assertThat(devices).hasSize(1);
        assertThat(devices.get(0).vendorDeviceId()).isEqualTo("7c87ce7383b4");
    }

    @Test
    void listDevicesLeavesNameNullWhenMetadataEndpointFails() {
        ShellyApiClient apiClient = Mockito.mock(ShellyApiClient.class);
        Mockito.when(apiClient.getAllStatus()).thenReturn(Map.of("7c87ce7383b4", json(WIFI_SWITCH)));
        Mockito.when(apiClient.getDeviceList()).thenThrow(new RuntimeException("404 not found"));

        ShellyCloudGateway gateway = new ShellyCloudGateway(apiClient, MAPPER);

        List<Device> devices = gateway.listDevices();

        assertThat(devices).hasSize(1);
        assertThat(devices.get(0).name()).isNull();
    }

    @Test
    void currentDeviceMetadataReturnsEmptyMapWhenEndpointFails() {
        ShellyApiClient apiClient = Mockito.mock(ShellyApiClient.class);
        Mockito.when(apiClient.getDeviceList()).thenThrow(new RuntimeException("boom"));

        ShellyCloudGateway gateway = new ShellyCloudGateway(apiClient, MAPPER);

        assertThat(gateway.currentDeviceMetadata()).isEmpty();
    }

    @Test
    void currentRoomNamesReturnsEmptyMapWhenEndpointFails() {
        ShellyApiClient apiClient = Mockito.mock(ShellyApiClient.class);
        Mockito.when(apiClient.getDeviceRooms()).thenThrow(new RuntimeException("boom"));

        ShellyCloudGateway gateway = new ShellyCloudGateway(apiClient, MAPPER);

        assertThat(gateway.currentRoomNames()).isEmpty();
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew test --tests "com.smarthome.gateway.shelly.ShellyCloudGatewayTest"`
Expected: FAIL with compile errors (old `ShellyDeviceStatusDto` constructor signature, `apiClient.getAllStatus()` still typed to the old DTO, `currentDeviceMetadata()`/`currentRoomNames()` don't exist).

- [ ] **Step 3: Update the status DTO and response envelope**

Replace `backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyDeviceStatusDto.java`:

```java
package com.smarthome.gateway.shelly.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record ShellyDeviceStatusDto(
        String id,
        String code,
        SysDto sys,
        WifiDto wifi,
        CloudDto cloud
) {
    public record SysDto(String mac) {}
    public record WifiDto(String ssid, @JsonProperty("sta_ip") String staIp) {}
    public record CloudDto(boolean connected) {}
}
```

Replace `backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyAllStatusResponse.java`:

```java
package com.smarthome.gateway.shelly.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Map;

public record ShellyAllStatusResponse(boolean isok, Data data) {
    public record Data(@JsonProperty("devices_status") Map<String, JsonNode> devicesStatus) {}
}
```

Modify `backend/src/main/java/com/smarthome/gateway/shelly/ShellyApiClient.java` — change `getAllStatus()`'s return type and import:

```java
    public Map<String, com.fasterxml.jackson.databind.JsonNode> getAllStatus() {
```

(the body stays exactly as Task 2 left it — only the declared return type changes, matching `ShellyAllStatusResponse.Data.devicesStatus()`'s new type).

- [ ] **Step 4: Rewrite `ShellyCloudGateway`**

Replace the full content of `backend/src/main/java/com/smarthome/gateway/shelly/ShellyCloudGateway.java`:

```java
package com.smarthome.gateway.shelly;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.gateway.ShellyWifiCapableGateway;
import com.smarthome.gateway.WifiConfig;
import com.smarthome.gateway.WifiStationConfig;
import com.smarthome.gateway.shelly.dto.ShellyDeviceListEntryDto;
import com.smarthome.gateway.shelly.dto.ShellyDeviceStatusDto;
import com.smarthome.gateway.shelly.dto.ShellyRoomDto;
import com.smarthome.gateway.shelly.dto.ShellyStationConfigDto;
import com.smarthome.gateway.shelly.dto.ShellyWifiConfigDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Component
public class ShellyCloudGateway implements ShellyWifiCapableGateway {

    private static final Logger log = LoggerFactory.getLogger(ShellyCloudGateway.class);

    private final ShellyApiClient apiClient;
    private final ObjectMapper objectMapper;

    public ShellyCloudGateway(ShellyApiClient apiClient, ObjectMapper objectMapper) {
        this.apiClient = apiClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public DeviceVendor vendor() {
        return DeviceVendor.SHELLY;
    }

    @Override
    public List<Device> listDevices() {
        Map<String, ShellyDeviceListEntryDto> metadata = currentDeviceMetadata();
        return apiClient.getAllStatus().entrySet().stream()
                .filter(entry -> isWifiCapable(entry.getKey(), entry.getValue()))
                .map(entry -> toDevice(entry.getKey(), entry.getValue(), metadata))
                .toList();
    }

    private boolean isWifiCapable(String id, JsonNode node) {
        boolean wifiCapable = node.has("wifi");
        if (!wifiCapable) {
            log.debug("skipping non-WiFi device entry, id={}, keys={}", id, fieldNames(node));
        }
        return wifiCapable;
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private Device toDevice(String id, JsonNode statusNode, Map<String, ShellyDeviceListEntryDto> metadata) {
        ShellyDeviceStatusDto status = objectMapper.convertValue(statusNode, ShellyDeviceStatusDto.class);
        ShellyDeviceListEntryDto entry = metadata.get(id);
        String name = entry != null ? entry.name() : null;
        boolean online = status.cloud() != null && status.cloud().connected();
        return new Device(status.id(), DeviceVendor.SHELLY, name, null, null, status.code(), online, Instant.now());
    }

    /**
     * Device metadata (name, room) from the Shelly Cloud device-list endpoint, keyed by device id.
     * Falls back to an empty map if the endpoint is unavailable, so a sync never fails outright
     * because of it — name/zone just stay unset for that sync run.
     */
    public Map<String, ShellyDeviceListEntryDto> currentDeviceMetadata() {
        try {
            return apiClient.getDeviceList();
        } catch (Exception e) {
            log.warn("Shelly device metadata endpoint unavailable, device names/rooms will be missing this sync", e);
            return Map.of();
        }
    }

    /** Room id -> room name, from the Shelly Cloud room-list endpoint. Same fallback as {@link #currentDeviceMetadata()}. */
    public Map<Long, String> currentRoomNames() {
        try {
            return apiClient.getDeviceRooms().values().stream()
                    .collect(Collectors.toMap(ShellyRoomDto::id, ShellyRoomDto::name));
        } catch (Exception e) {
            log.warn("Shelly room metadata endpoint unavailable, zone names will fall back to the room id", e);
            return Map.of();
        }
    }

    @Override
    public WifiConfig getWifiConfig(String vendorDeviceId) {
        Object rpcResult = apiClient.callRpc(vendorDeviceId, "WiFi.GetConfig", null);
        ShellyWifiConfigDto dto = objectMapper.convertValue(rpcResult, ShellyWifiConfigDto.class);
        return new WifiConfig(toStationConfig(dto.sta()), toStationConfig(dto.sta1()));
    }

    @Override
    public void setWifiConfig(String vendorDeviceId, WifiConfig config) {
        Map<String, Object> params = new HashMap<>();
        if (config.primary() != null) {
            params.put("sta", toRpcParams(config.primary()));
        }
        if (config.backup() != null) {
            params.put("sta1", toRpcParams(config.backup()));
        }
        apiClient.callRpc(vendorDeviceId, "WiFi.SetConfig", params);
    }

    private static WifiStationConfig toStationConfig(ShellyStationConfigDto dto) {
        if (dto == null) return null;
        return new WifiStationConfig(dto.enable(), dto.ssid(), null);
    }

    private static Map<String, Object> toRpcParams(WifiStationConfig station) {
        Map<String, Object> map = new HashMap<>();
        map.put("enable", station.enabled());
        map.put("ssid", station.ssid());
        map.put("pass", station.password());
        return map;
    }
}
```

Note: `currentDeviceStatuses()` is gone — replaced by `currentDeviceMetadata()`/`currentRoomNames()`.

- [ ] **Step 5: Run gateway tests to verify they pass**

Run: `./gradlew test --tests "com.smarthome.gateway.shelly.ShellyCloudGatewayTest" --tests "com.smarthome.gateway.shelly.ShellyCloudGatewayWifiTest"`
Expected: PASS (the Wifi test file is untouched by this task and should already pass — it doesn't call `listDevices()`).

- [ ] **Step 6: Update `ShellyApiClientTest.getAllStatusParsesDeviceMap` to a real payload**

In `backend/src/test/java/com/smarthome/gateway/shelly/ShellyApiClientTest.java`, replace the `getAllStatusParsesDeviceMap` test body:

```java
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
```

- [ ] **Step 7: Update `DeviceSyncService`**

Replace the full content of `backend/src/main/java/com/smarthome/service/DeviceSyncService.java`:

```java
package com.smarthome.service;

import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.gateway.DeviceGateway;
import com.smarthome.gateway.shelly.ShellyCloudGateway;
import com.smarthome.gateway.shelly.dto.ShellyDeviceListEntryDto;
import com.smarthome.persistence.DeviceRepository;
import com.smarthome.persistence.DeviceWifiAssignmentRepository;
import com.smarthome.persistence.WifiNetworkRepository;
import com.smarthome.persistence.ZoneRepository;
import com.smarthome.persistence.entity.DeviceEntity;
import com.smarthome.persistence.entity.ZoneEntity;
import com.smarthome.web.dto.SyncReport;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

@Service
public class DeviceSyncService {

    private final List<DeviceGateway> gateways;
    private final ShellyCloudGateway shellyCloudGateway;
    private final DeviceRepository deviceRepository;
    private final ZoneRepository zoneRepository;
    private final WifiNetworkRepository wifiNetworkRepository;
    private final DeviceWifiAssignmentRepository assignmentRepository;

    public DeviceSyncService(List<DeviceGateway> gateways, ShellyCloudGateway shellyCloudGateway,
                              DeviceRepository deviceRepository, ZoneRepository zoneRepository,
                              WifiNetworkRepository wifiNetworkRepository,
                              DeviceWifiAssignmentRepository assignmentRepository) {
        this.gateways = gateways;
        this.shellyCloudGateway = shellyCloudGateway;
        this.deviceRepository = deviceRepository;
        this.zoneRepository = zoneRepository;
        this.wifiNetworkRepository = wifiNetworkRepository;
        this.assignmentRepository = assignmentRepository;
    }

    public List<SyncReport> syncAll() {
        return gateways.stream().map(gateway -> sync(gateway.vendor())).toList();
    }

    public SyncReport sync(DeviceVendor vendor) {
        DeviceGateway gateway = gateways.stream()
                .filter(g -> g.vendor() == vendor)
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("No gateway registered for vendor " + vendor));

        Map<String, ShellyDeviceListEntryDto> metadata = vendor == DeviceVendor.SHELLY
                ? shellyCloudGateway.currentDeviceMetadata() : Map.of();
        Map<Long, String> roomNames = vendor == DeviceVendor.SHELLY
                ? shellyCloudGateway.currentRoomNames() : Map.of();

        int created = 0;
        int updated = 0;
        int zonesCreated = 0;

        for (Device device : gateway.listDevices()) {
            Long zoneId = null;
            Long locationId = null;
            ShellyDeviceListEntryDto entry = metadata.get(device.vendorDeviceId());
            if (entry != null && entry.roomId() != null) {
                String externalRoomId = String.valueOf(entry.roomId());
                String roomName = roomNames.getOrDefault(entry.roomId(), externalRoomId);
                ZoneEntity zone = zoneRepository.findByExternalRoomId(externalRoomId).orElse(null);
                if (zone == null) {
                    zone = zoneRepository.save(new ZoneEntity(null, externalRoomId, roomName));
                    zonesCreated++;
                } else if (!zone.getName().equals(roomName)) {
                    zone.setName(roomName);
                    zoneRepository.save(zone);
                }
                zoneId = zone.getId();
                locationId = zone.getLocationId();
            }

            DeviceEntity existing = deviceRepository.findById(device.vendorDeviceId()).orElse(null);
            if (existing == null) {
                deviceRepository.save(new DeviceEntity(device.vendorDeviceId(), vendor.name(), device.name(),
                        locationId, zoneId, device.deviceType(), device.isOnline(), Instant.now()));
                created++;
            } else {
                // A transient metadata-endpoint failure means device.name() is null for this sync
                // run — don't clobber a previously known-good name with null.
                if (device.name() != null) {
                    existing.setName(device.name());
                }
                existing.setZoneId(zoneId);
                existing.setLocationId(locationId);
                existing.setOnline(device.isOnline());
                existing.setLastSyncedAt(Instant.now());
                deviceRepository.save(existing);
                updated++;
            }

            if (gateway instanceof com.smarthome.gateway.ShellyWifiCapableGateway wifiGateway) {
                reconcileWifiStatus(wifiGateway, device.vendorDeviceId());
            }
        }

        return new SyncReport(vendor, created, updated, zonesCreated);
    }

    private void reconcileWifiStatus(com.smarthome.gateway.ShellyWifiCapableGateway wifiGateway, String vendorDeviceId) {
        var assignments = assignmentRepository.findByVendorDeviceId(vendorDeviceId);
        if (assignments.isEmpty()) {
            return;
        }

        com.smarthome.gateway.WifiConfig config;
        try {
            config = wifiGateway.getWifiConfig(vendorDeviceId);
        } catch (Exception e) {
            for (var assignment : assignments) {
                assignment.setSyncStatus(com.smarthome.domain.WifiSyncStatus.FAILED.name());
                assignment.setLastSyncedAt(java.time.Instant.now());
                assignmentRepository.save(assignment);
            }
            return;
        }

        for (var assignment : assignments) {
            var slot = com.smarthome.domain.WifiSlot.valueOf(assignment.getSlot());
            var station = slot == com.smarthome.domain.WifiSlot.PRIMARY ? config.primary() : config.backup();
            String expectedSsid = wifiNetworkRepository.findById(assignment.getWifiNetworkId())
                    .map(com.smarthome.persistence.entity.WifiNetworkEntity::getSsid)
                    .orElse(null);
            boolean inSync = station != null && java.util.Objects.equals(station.ssid(), expectedSsid);
            assignment.setSyncStatus(inSync
                    ? com.smarthome.domain.WifiSyncStatus.IN_SYNC.name()
                    : com.smarthome.domain.WifiSyncStatus.MISMATCH.name());
            assignment.setLastSyncedAt(java.time.Instant.now());
            assignmentRepository.save(assignment);
        }
    }
}
```

- [ ] **Step 8: Update `DeviceSyncServiceTest`**

Replace the full content of `backend/src/test/java/com/smarthome/service/DeviceSyncServiceTest.java`:

```java
package com.smarthome.service;

import com.smarthome.AbstractIntegrationTest;
import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.gateway.DeviceGateway;
import com.smarthome.gateway.shelly.ShellyCloudGateway;
import com.smarthome.gateway.shelly.dto.ShellyDeviceListEntryDto;
import com.smarthome.persistence.DeviceRepository;
import com.smarthome.persistence.ZoneRepository;
import com.smarthome.web.dto.SyncReport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

class DeviceSyncServiceTest extends AbstractIntegrationTest {

    @Autowired DeviceSyncService deviceSyncService;
    @Autowired DeviceRepository deviceRepository;
    @Autowired ZoneRepository zoneRepository;

    @MockBean ShellyCloudGateway shellyCloudGateway;

    @Test
    void syncCreatesNewDeviceAndUnassignedZoneFromShellyRoom() {
        when(shellyCloudGateway.vendor()).thenReturn(DeviceVendor.SHELLY);
        when(shellyCloudGateway.listDevices()).thenReturn(List.of(
                new Device("shelly-sync-1", DeviceVendor.SHELLY, "Plug 1", null, null, "PLUS_1PM", true, Instant.now())));
        when(shellyCloudGateway.currentDeviceMetadata()).thenReturn(Map.of(
                "shelly-sync-1", new ShellyDeviceListEntryDto("shelly-sync-1", "Plug 1", 4242L, true)));
        when(shellyCloudGateway.currentRoomNames()).thenReturn(Map.of(4242L, "Wohnzimmer"));

        SyncReport report = deviceSyncService.sync(DeviceVendor.SHELLY);

        assertThat(report.devicesCreated()).isEqualTo(1);
        assertThat(report.zonesCreated()).isEqualTo(1);
        assertThat(deviceRepository.findById("shelly-sync-1")).isPresent();
        assertThat(zoneRepository.findByExternalRoomId("4242")).isPresent();
        assertThat(zoneRepository.findByExternalRoomId("4242").get().getName()).isEqualTo("Wohnzimmer");
        assertThat(zoneRepository.findByExternalRoomId("4242").get().getLocationId()).isNull();
    }

    @Test
    void syncUpdatesExistingDeviceNameFromCloud() {
        when(shellyCloudGateway.vendor()).thenReturn(DeviceVendor.SHELLY);
        when(shellyCloudGateway.listDevices()).thenReturn(List.of(
                new Device("shelly-sync-2", DeviceVendor.SHELLY, "Renamed In Cloud", null, null, "PLUS_1PM", true, Instant.now())));
        when(shellyCloudGateway.currentDeviceMetadata()).thenReturn(Map.of(
                "shelly-sync-2", new ShellyDeviceListEntryDto("shelly-sync-2", "Renamed In Cloud", null, true)));
        when(shellyCloudGateway.currentRoomNames()).thenReturn(Map.of());

        deviceSyncService.sync(DeviceVendor.SHELLY);
        SyncReport secondReport = deviceSyncService.sync(DeviceVendor.SHELLY);

        assertThat(secondReport.devicesCreated()).isZero();
        assertThat(secondReport.devicesUpdated()).isEqualTo(1);
        assertThat(deviceRepository.findById("shelly-sync-2").get().getName()).isEqualTo("Renamed In Cloud");
    }

    @Test
    void syncCreatesDeviceWithNullNameWhenMetadataUnavailable() {
        when(shellyCloudGateway.vendor()).thenReturn(DeviceVendor.SHELLY);
        when(shellyCloudGateway.listDevices()).thenReturn(List.of(
                new Device("shelly-sync-4", DeviceVendor.SHELLY, null, null, null, "PLUS_1PM", true, Instant.now())));
        when(shellyCloudGateway.currentDeviceMetadata()).thenReturn(Map.of());
        when(shellyCloudGateway.currentRoomNames()).thenReturn(Map.of());

        SyncReport report = deviceSyncService.sync(DeviceVendor.SHELLY);

        assertThat(report.devicesCreated()).isEqualTo(1);
        assertThat(deviceRepository.findById("shelly-sync-4").get().getName()).isNull();
    }

    @Test
    void syncKeepsPreviousNameWhenMetadataMissingOnLaterSync() {
        when(shellyCloudGateway.vendor()).thenReturn(DeviceVendor.SHELLY);
        when(shellyCloudGateway.listDevices()).thenReturn(List.of(
                new Device("shelly-sync-3", DeviceVendor.SHELLY, "Known Name", null, null, "PLUS_1PM", true, Instant.now())));
        when(shellyCloudGateway.currentDeviceMetadata()).thenReturn(Map.of(
                "shelly-sync-3", new ShellyDeviceListEntryDto("shelly-sync-3", "Known Name", null, true)));
        when(shellyCloudGateway.currentRoomNames()).thenReturn(Map.of());
        deviceSyncService.sync(DeviceVendor.SHELLY);

        when(shellyCloudGateway.listDevices()).thenReturn(List.of(
                new Device("shelly-sync-3", DeviceVendor.SHELLY, null, null, null, "PLUS_1PM", true, Instant.now())));
        when(shellyCloudGateway.currentDeviceMetadata()).thenReturn(Map.of());

        deviceSyncService.sync(DeviceVendor.SHELLY);

        assertThat(deviceRepository.findById("shelly-sync-3").get().getName()).isEqualTo("Known Name");
    }
}
```

- [ ] **Step 9: Update `DeviceSyncServiceWifiTest`**

In `backend/src/test/java/com/smarthome/service/DeviceSyncServiceWifiTest.java`, replace:

```java
        when(shellyCloudGateway.currentDeviceStatuses()).thenReturn(Map.of());
```

with:

```java
        when(shellyCloudGateway.currentDeviceMetadata()).thenReturn(Map.of());
        when(shellyCloudGateway.currentRoomNames()).thenReturn(Map.of());
```

- [ ] **Step 10: Run the full affected test set**

Run: `./gradlew test --tests "com.smarthome.gateway.shelly.*" --tests "com.smarthome.service.*" --tests "com.smarthome.persistence.*"` (requires Docker for the `AbstractIntegrationTest`-based classes)
Expected: PASS across all listed tests.

- [ ] **Step 11: Commit**

```bash
git add backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyDeviceStatusDto.java \
        backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyAllStatusResponse.java \
        backend/src/main/java/com/smarthome/gateway/shelly/ShellyApiClient.java \
        backend/src/main/java/com/smarthome/gateway/shelly/ShellyCloudGateway.java \
        backend/src/main/java/com/smarthome/service/DeviceSyncService.java \
        backend/src/test/java/com/smarthome/gateway/shelly/ShellyCloudGatewayTest.java \
        backend/src/test/java/com/smarthome/gateway/shelly/ShellyApiClientTest.java \
        backend/src/test/java/com/smarthome/service/DeviceSyncServiceTest.java \
        backend/src/test/java/com/smarthome/service/DeviceSyncServiceWifiTest.java
git commit -m "Scope Shelly device sync to WiFi-capable devices, resolve name/zone from metadata endpoint"
```

---

### Task 4: Live-verify the metadata endpoints

**Files:**
- Modify: `backend/src/test/java/com/smarthome/gateway/shelly/ShellyLiveApiVerificationTest.java`

**Interfaces:**
- Consumes: `ShellyCloudProperties.getDeviceListPath()`/`getDeviceListsPath()` (Task 2), `properties.getServerUri()`/`getAuthKey()` (existing).
- Produces: nothing consumed by other tasks — this is an exploratory, manually-run probe against the real account, matching the existing `getAllStatusAcceptsFormEncodedAuthKey`/`rpcFormEncodedAuthKeyPassesAuthButMethodIsUnresolved` pattern in this same file.

- [ ] **Step 1: Add the two live probes**

In `backend/src/test/java/com/smarthome/gateway/shelly/ShellyLiveApiVerificationTest.java`, add two new `@Test` methods after `rpcFormEncodedAuthKeyPassesAuthButMethodIsUnresolved`:

```java
    @Test
    void deviceListEndpointAuthAndShape() {
        RestClient restClient = RestClient.create(properties.getServerUri());
        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("auth_key", properties.getAuthKey());

        try {
            String raw = restClient.post()
                    .uri(properties.getDeviceListPath())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            System.out.println("[live] " + properties.getDeviceListPath() + " HTTP 200, body head: "
                    + raw.substring(0, Math.min(500, raw.length())));
        } catch (RestClientResponseException ex) {
            System.out.println("[live] " + properties.getDeviceListPath() + " HTTP " + ex.getStatusCode()
                    + " body: " + ex.getResponseBodyAsString());
        }
    }

    @Test
    void deviceRoomsEndpointAuthAndShape() {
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
```

Update the class-level Javadoc comment to add, after the existing paragraph about `device/rpc`:

```java
 *
 * Also probes {@code v2/devices/get} and {@code interface/device/get_all_lists} (issue #4):
 * these paths and their response envelope were inferred from control.shelly.cloud's own
 * network calls and localStorage cache, NOT from a captured raw HTTP response — the web app
 * authenticates via browser session, not the form-encoded auth_key this backend uses, so
 * whether auth_key works against these endpoints at all is exactly what this probe checks.
```

- [ ] **Step 2: Run the live tests manually against the real account**

Run: `./gradlew liveVerification --tests "com.smarthome.gateway.shelly.ShellyLiveApiVerificationTest"` (requires `VAULT_URI`/`VAULT_TOKEN` in the environment; not part of the default `test` task, not run in CI)
Expected: Both new tests complete without throwing (the try/catch prints the outcome either way) and print either a 200 body or an HTTP error status/body to stdout. Read the printed output to confirm/correct the assumed envelope (`{"isok":..., "data":{"devices": {...}}}` / `{"data":{"rooms": {...}}}`) and the `auth_key` compatibility question from the spec. If the real shape differs, adjust `ShellyDeviceListResponse`/`ShellyRoomListResponse`/`ShellyCloudProperties` path defaults from Task 2/3 accordingly in a follow-up commit.

- [ ] **Step 3: Commit**

```bash
git add backend/src/test/java/com/smarthome/gateway/shelly/ShellyLiveApiVerificationTest.java
git commit -m "Add live probes for the Shelly device-list and room-list endpoints"
```

---

### Task 5: Full regression check

**Files:** none (verification only)

**Interfaces:** none — this task only runs the build/test suite to confirm nothing else in the codebase broke.

- [ ] **Step 1: Full build**

Run: `./gradlew build -x test`
Expected: `BUILD SUCCESSFUL` (compiles main + test sources, confirms no leftover references to the removed `currentDeviceStatuses()` or the old flat `ShellyDeviceStatusDto` constructor anywhere in the codebase).

- [ ] **Step 2: Full test suite (excluding live tests, which are already excluded by default)**

Run: `./gradlew test`
Expected: All non-Docker-dependent tests pass. The `AbstractIntegrationTest`-based tests (`DeviceRepositoryTest`, `DeviceSyncServiceTest`, `DeviceSyncServiceWifiTest`, `WifiUpdateLogRepositoryTest`, `BulkUpdateJobRepositoryTest`, `FlywayMigrationTest`, and others) require Docker for Testcontainers — if Docker isn't available in the current environment, these fail with a Docker-connectivity error unrelated to this change (a pre-existing environment limitation, not a regression); note this explicitly rather than treating it as a new failure.

- [ ] **Step 3: Confirm Flyway migration ordering**

Run: `./gradlew test --tests "com.smarthome.persistence.FlywayMigrationTest"` (requires Docker)
Expected: PASS — confirms `V7__device_name_nullable.sql` applies cleanly after `V1`-`V6` with no checksum/ordering conflicts.
