# go-e Wallbox Integration Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add go-e wallbox EV chargers as a new device vendor, so they show up in the device inventory alongside Shelly devices via a read-only Cloud API sync.

**Architecture:** New `com.smarthome.gateway.goe` package mirrors the existing `com.smarthome.gateway.shelly` package: a `GoeChargerProperties` config class (list of `{serial, token, name, locationId}` entries — go-e has no fleet-listing endpoint or account-wide auth key, so each charger is addressed individually), a `GoeApiClient` that calls `https://<serial>.api.v3.go-e.io/api/status`, and a `GoeCloudGateway implements DeviceGateway` that maps each configured charger to a `Device`. `DeviceSyncService` already has a generic path for any non-Shelly vendor, but it currently forces `locationId`/`zoneId` to `null` for every such vendor — this plan includes a small, targeted fix so a `Device`'s own `locationId` survives sync.

**Tech Stack:** Spring Boot 3 (Java), Spring `RestClient`, Jackson, JUnit 5, AssertJ, Mockito, Spring's `MockRestServiceServer`, Testcontainers/PostgreSQL for integration tests, Gradle.

**Spec:** `docs/superpowers/specs/2026-09-06-goe-wallbox-integration-design.md`

## Global Constraints

- Read-only only in this effort: no start/stop-charging or current-limit control (spec "Nicht-Ziele").
- Cloud API only, not the local device API (spec "Offene Fragen").
- No charging telemetry (state/power/energy/car-connection) in the domain model — only generic metadata (name, online, deviceType="wallbox", locationId) is synced (spec "Nicht-Ziele").
- Charger credentials are a static config list (`{serial, token, name, locationId}`), not DB-managed (spec "Offene Fragen").
- A single charger's request failing (offline, bad token) must be logged and skipped, never abort the whole sync (spec "Fehlerbehandlung").
- `zoneId` is always `null` for go-e devices — go-e has no room/zone concept (spec "Datenfluss & Domain-Mapping").
- Config list may hold 0, 1, or 2 entries (0 or 1 wallbox per location, two locations) (spec "Kontext & Ziel").

All file paths below are relative to `backend/`, and all commands assume the working directory is `backend/` unless stated otherwise.

---

### Task 1: `GoeChargerProperties` config class

**Files:**
- Create: `src/main/java/com/smarthome/gateway/goe/GoeChargerProperties.java`
- Test: `src/test/java/com/smarthome/gateway/goe/GoeChargerPropertiesTest.java`

**Interfaces:**
- Produces: `GoeChargerProperties` with `getChargers(): List<GoeChargerProperties.Charger>` / `setChargers(List<Charger>)`; nested `GoeChargerProperties.Charger` with `getSerial()/setSerial(String)`, `getToken()/setToken(String)`, `getName()/setName(String)`, `getLocationId()/setLocationId(Long)`. `chargers` defaults to an empty, mutable `ArrayList`.

- [ ] **Step 1: Write the failing test**

```java
package com.smarthome.gateway.goe;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GoeChargerPropertiesTest {

    @Test
    void defaultsToEmptyChargerList() {
        GoeChargerProperties properties = new GoeChargerProperties();

        assertThat(properties.getChargers()).isEmpty();
    }

    @Test
    void chargerHoldsSerialTokenNameAndLocationId() {
        GoeChargerProperties.Charger charger = new GoeChargerProperties.Charger();
        charger.setSerial("123456");
        charger.setToken("test-token");
        charger.setName("Wallbox Pachergasse");
        charger.setLocationId(1L);

        assertThat(charger.getSerial()).isEqualTo("123456");
        assertThat(charger.getToken()).isEqualTo("test-token");
        assertThat(charger.getName()).isEqualTo("Wallbox Pachergasse");
        assertThat(charger.getLocationId()).isEqualTo(1L);

        GoeChargerProperties properties = new GoeChargerProperties();
        properties.setChargers(List.of(charger));
        assertThat(properties.getChargers()).containsExactly(charger);
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew test --tests "com.smarthome.gateway.goe.GoeChargerPropertiesTest" --console=plain -q`
Expected: FAIL — compilation error, `GoeChargerProperties` does not exist yet.

- [ ] **Step 3: Write minimal implementation**

```java
package com.smarthome.gateway.goe;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties(prefix = "goe.cloud")
@Validated
public class GoeChargerProperties {

    private List<Charger> chargers = new ArrayList<>();

    public List<Charger> getChargers() { return chargers; }
    public void setChargers(List<Charger> chargers) { this.chargers = chargers; }

    public static class Charger {
        private String serial;
        private String token;
        private String name;
        private Long locationId;

        public String getSerial() { return serial; }
        public void setSerial(String serial) { this.serial = serial; }
        public String getToken() { return token; }
        public void setToken(String token) { this.token = token; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public Long getLocationId() { return locationId; }
        public void setLocationId(Long locationId) { this.locationId = locationId; }
    }
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew test --tests "com.smarthome.gateway.goe.GoeChargerPropertiesTest" --console=plain -q`
Expected: PASS (2 tests)

- [ ] **Step 5: Commit**

```bash
git add src/main/java/com/smarthome/gateway/goe/GoeChargerProperties.java src/test/java/com/smarthome/gateway/goe/GoeChargerPropertiesTest.java
git commit -m "Add GoeChargerProperties config class for go-e wallbox integration"
```

---

### Task 2: `GoeStatusDto` and `GoeApiClient`

**Files:**
- Create: `src/main/java/com/smarthome/gateway/goe/dto/GoeStatusDto.java`
- Create: `src/main/java/com/smarthome/gateway/goe/GoeApiClient.java`
- Test: `src/test/java/com/smarthome/gateway/goe/GoeApiClientTest.java`

**Interfaces:**
- Consumes: nothing from Task 1 (client takes `serial`/`token` as plain method parameters, not the properties object — keeps the client decoupled from config shape).
- Produces: `GoeApiClient(RestClient restClient)` constructor; `GoeApiClient.getStatus(String serial, String token): GoeStatusDto`. `GoeStatusDto` is a record with a single field `car` (`Integer`, nullable), annotated `@JsonIgnoreProperties(ignoreUnknown = true)`.

- [ ] **Step 1: Write the failing test**

```java
package com.smarthome.gateway.goe;

import com.smarthome.gateway.goe.dto.GoeStatusDto;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GoeApiClientTest {

    @Test
    void getStatusCallsSerialScopedUrlWithBearerTokenAndParsesCarField() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        server.expect(requestTo("https://123456.api.v3.go-e.io/api/status?filter=car"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer test-token"))
                .andRespond(withSuccess("""
                    {"car": 2}
                    """, MediaType.APPLICATION_JSON));

        GoeApiClient client = new GoeApiClient(restClient);

        GoeStatusDto result = client.getStatus("123456", "test-token");

        assertThat(result.car()).isEqualTo(2);
        server.verify();
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew test --tests "com.smarthome.gateway.goe.GoeApiClientTest" --console=plain -q`
Expected: FAIL — compilation error, `GoeApiClient`/`GoeStatusDto` do not exist yet.

- [ ] **Step 3: Write minimal implementation**

```java
package com.smarthome.gateway.goe.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record GoeStatusDto(Integer car) {}
```

```java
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
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew test --tests "com.smarthome.gateway.goe.GoeApiClientTest" --console=plain -q`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add src/main/java/com/smarthome/gateway/goe/dto/GoeStatusDto.java src/main/java/com/smarthome/gateway/goe/GoeApiClient.java src/test/java/com/smarthome/gateway/goe/GoeApiClientTest.java
git commit -m "Add GoeApiClient for the go-e Cloud API per-charger status endpoint"
```

---

### Task 3: `DeviceVendor.GOE` and `GoeCloudGateway`

**Files:**
- Modify: `src/main/java/com/smarthome/domain/DeviceVendor.java`
- Create: `src/main/java/com/smarthome/gateway/goe/GoeCloudGateway.java`
- Test: `src/test/java/com/smarthome/gateway/goe/GoeCloudGatewayTest.java`

**Interfaces:**
- Consumes: `GoeChargerProperties`/`GoeChargerProperties.Charger` (Task 1); `GoeApiClient.getStatus(String, String): GoeStatusDto` (Task 2); `Device` record (`vendorDeviceId, vendor, name, locationId, zoneId, deviceType, isOnline, lastSyncedAt`) and `DeviceGateway` interface (`vendor(): DeviceVendor`, `listDevices(): List<Device>`), both pre-existing.
- Produces: `DeviceVendor.GOE` enum constant; `GoeCloudGateway(GoeApiClient, GoeChargerProperties)` constructor, `GoeCloudGateway.vendor()` returns `DeviceVendor.GOE`, `GoeCloudGateway.listDevices()` returns one `Device` per configured charger that responded successfully (`deviceType="wallbox"`, `zoneId=null`, `isOnline=true`, `name` = configured name or the charger's serial if no name is configured, `locationId` = configured `locationId` verbatim).

- [ ] **Step 1: Write the failing test**

```java
package com.smarthome.gateway.goe;

import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.gateway.goe.dto.GoeStatusDto;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GoeCloudGatewayTest {

    private static GoeChargerProperties.Charger charger(String serial, String token, String name, Long locationId) {
        GoeChargerProperties.Charger charger = new GoeChargerProperties.Charger();
        charger.setSerial(serial);
        charger.setToken(token);
        charger.setName(name);
        charger.setLocationId(locationId);
        return charger;
    }

    @Test
    void vendorIsGoe() {
        GoeCloudGateway gateway = new GoeCloudGateway(Mockito.mock(GoeApiClient.class), new GoeChargerProperties());

        assertThat(gateway.vendor()).isEqualTo(DeviceVendor.GOE);
    }

    @Test
    void listDevicesMapsConfiguredChargerToDevice() {
        GoeApiClient apiClient = Mockito.mock(GoeApiClient.class);
        Mockito.when(apiClient.getStatus("123456", "test-token")).thenReturn(new GoeStatusDto(2));
        GoeChargerProperties properties = new GoeChargerProperties();
        properties.setChargers(List.of(charger("123456", "test-token", "Wallbox Pachergasse", 1L)));

        GoeCloudGateway gateway = new GoeCloudGateway(apiClient, properties);

        List<Device> devices = gateway.listDevices();

        assertThat(devices).hasSize(1);
        Device device = devices.get(0);
        assertThat(device.vendorDeviceId()).isEqualTo("123456");
        assertThat(device.vendor()).isEqualTo(DeviceVendor.GOE);
        assertThat(device.name()).isEqualTo("Wallbox Pachergasse");
        assertThat(device.locationId()).isEqualTo(1L);
        assertThat(device.zoneId()).isNull();
        assertThat(device.deviceType()).isEqualTo("wallbox");
        assertThat(device.isOnline()).isTrue();
    }

    @Test
    void listDevicesFallsBackToSerialAsNameWhenNoNameConfigured() {
        GoeApiClient apiClient = Mockito.mock(GoeApiClient.class);
        Mockito.when(apiClient.getStatus("123456", "test-token")).thenReturn(new GoeStatusDto(1));
        GoeChargerProperties properties = new GoeChargerProperties();
        properties.setChargers(List.of(charger("123456", "test-token", null, null)));

        GoeCloudGateway gateway = new GoeCloudGateway(apiClient, properties);

        List<Device> devices = gateway.listDevices();

        assertThat(devices.get(0).name()).isEqualTo("123456");
        assertThat(devices.get(0).locationId()).isNull();
    }

    @Test
    void listDevicesSkipsChargerWhoseRequestFailsButKeepsOthers() {
        GoeApiClient apiClient = Mockito.mock(GoeApiClient.class);
        Mockito.when(apiClient.getStatus("111111", "bad-token")).thenThrow(new RuntimeException("403 forbidden"));
        Mockito.when(apiClient.getStatus("222222", "good-token")).thenReturn(new GoeStatusDto(1));
        GoeChargerProperties properties = new GoeChargerProperties();
        properties.setChargers(List.of(
                charger("111111", "bad-token", "Offline Wallbox", 1L),
                charger("222222", "good-token", "Online Wallbox", 2L)));

        GoeCloudGateway gateway = new GoeCloudGateway(apiClient, properties);

        List<Device> devices = gateway.listDevices();

        assertThat(devices).hasSize(1);
        assertThat(devices.get(0).vendorDeviceId()).isEqualTo("222222");
    }

    @Test
    void listDevicesReturnsEmptyListWhenNoChargersConfigured() {
        GoeCloudGateway gateway = new GoeCloudGateway(Mockito.mock(GoeApiClient.class), new GoeChargerProperties());

        assertThat(gateway.listDevices()).isEmpty();
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew test --tests "com.smarthome.gateway.goe.GoeCloudGatewayTest" --console=plain -q`
Expected: FAIL — compilation error, `DeviceVendor.GOE` and `GoeCloudGateway` do not exist yet.

- [ ] **Step 3: Write minimal implementation**

Modify `src/main/java/com/smarthome/domain/DeviceVendor.java`:

```java
package com.smarthome.domain;

public enum DeviceVendor { SHELLY, GOE }
```

Create `src/main/java/com/smarthome/gateway/goe/GoeCloudGateway.java`:

```java
package com.smarthome.gateway.goe;

import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.gateway.DeviceGateway;
import com.smarthome.gateway.goe.dto.GoeStatusDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Component
public class GoeCloudGateway implements DeviceGateway {

    private static final Logger log = LoggerFactory.getLogger(GoeCloudGateway.class);

    private final GoeApiClient apiClient;
    private final GoeChargerProperties properties;

    public GoeCloudGateway(GoeApiClient apiClient, GoeChargerProperties properties) {
        this.apiClient = apiClient;
        this.properties = properties;
    }

    @Override
    public DeviceVendor vendor() {
        return DeviceVendor.GOE;
    }

    @Override
    public List<Device> listDevices() {
        List<Device> devices = new ArrayList<>();
        for (GoeChargerProperties.Charger charger : properties.getChargers()) {
            toDeviceOrSkip(charger).ifPresent(devices::add);
        }
        return devices;
    }

    /**
     * A single charger being offline (HTTP 404) or misconfigured (bad token, HTTP 403)
     * must never abort the whole sync — it's just skipped and logged.
     */
    private Optional<Device> toDeviceOrSkip(GoeChargerProperties.Charger charger) {
        try {
            GoeStatusDto ignoredForNow = apiClient.getStatus(charger.getSerial(), charger.getToken());
            String name = charger.getName() != null ? charger.getName() : charger.getSerial();
            return Optional.of(new Device(charger.getSerial(), DeviceVendor.GOE, name,
                    charger.getLocationId(), null, "wallbox", true, Instant.now()));
        } catch (Exception e) {
            log.warn("skipping unreachable go-e charger, serial={}", charger.getSerial(), e);
            return Optional.empty();
        }
    }
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew test --tests "com.smarthome.gateway.goe.GoeCloudGatewayTest" --console=plain -q`
Expected: PASS (5 tests)

- [ ] **Step 5: Commit**

```bash
git add src/main/java/com/smarthome/domain/DeviceVendor.java src/main/java/com/smarthome/gateway/goe/GoeCloudGateway.java src/test/java/com/smarthome/gateway/goe/GoeCloudGatewayTest.java
git commit -m "Add GoeCloudGateway mapping configured go-e chargers to devices"
```

---

### Task 4: Wire go-e beans into `RestClientConfig`

**Files:**
- Modify: `src/main/java/com/smarthome/config/RestClientConfig.java`

**Interfaces:**
- Consumes: `GoeChargerProperties` (Task 1), `GoeApiClient` (Task 2).
- Produces: Spring beans `goeRestClient` (`RestClient`, no base URL — go-e's host varies per charger serial) and `goeApiClient` (`GoeApiClient`), plus `GoeChargerProperties` registered via `@EnableConfigurationProperties` so `GoeCloudGateway`'s `@Component` constructor can be autowired.

This task has no dedicated test file: every existing `@SpringBootTest`-based integration test (e.g. `DeviceSyncServiceTest`) boots the full Spring context, so a misconfigured bean graph fails the whole suite. Verification is running the full test suite.

- [ ] **Step 1: Modify `RestClientConfig`**

Replace the full file content:

```java
package com.smarthome.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.gateway.goe.GoeApiClient;
import com.smarthome.gateway.goe.GoeChargerProperties;
import com.smarthome.gateway.shelly.ShellyApiClient;
import com.smarthome.gateway.shelly.ShellyCloudProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties({ShellyCloudProperties.class, GoeChargerProperties.class})
public class RestClientConfig {

    @Bean
    public RestClient shellyRestClient(ShellyCloudProperties properties) {
        return RestClient.builder().baseUrl(properties.getServerUri()).build();
    }

    @Bean
    public ShellyApiClient shellyApiClient(RestClient shellyRestClient, ShellyCloudProperties properties, ObjectMapper objectMapper) {
        return new ShellyApiClient(shellyRestClient, properties, objectMapper);
    }

    @Bean
    public RestClient goeRestClient() {
        return RestClient.builder().build();
    }

    @Bean
    public GoeApiClient goeApiClient(RestClient goeRestClient) {
        return new GoeApiClient(goeRestClient);
    }
}
```

- [ ] **Step 2: Run the full test suite to verify the context still loads**

Run: `./gradlew test --console=plain -q`
Expected: PASS — all existing tests plus the go-e tests from Tasks 1–3 pass, confirming `GoeCloudGateway`'s constructor dependencies (`GoeApiClient`, `GoeChargerProperties`) resolve correctly in the real Spring context.

- [ ] **Step 3: Commit**

```bash
git add src/main/java/com/smarthome/config/RestClientConfig.java
git commit -m "Wire go-e RestClient and GoeApiClient beans into RestClientConfig"
```

---

### Task 5: Fix `DeviceSyncService` to not clobber a gateway-provided `locationId`/`zoneId`

**Files:**
- Modify: `src/main/java/com/smarthome/service/DeviceSyncService.java:66-68`
- Modify (add tests): `src/test/java/com/smarthome/service/DeviceSyncServiceTest.java`

**Interfaces:**
- Consumes: `GoeCloudGateway` (Task 3, as a Spring `@MockBean` in the test) and its `vendor()`/`listDevices()` methods; `Device.locationId()`/`Device.zoneId()` accessors (pre-existing); `LocationRepository`/`LocationEntity` (pre-existing, used to seed a real location row for the FK constraint on `device.location_id`).
- Produces: no new public API — `DeviceSyncService.sync(DeviceVendor)` behavior changes so that when no Shelly-style room-metadata entry exists for a device, it falls back to that device's own `locationId()`/`zoneId()` instead of forcing `null`.

**Why this is needed:** `DeviceSyncService.sync()` currently initializes `zoneId`/`locationId` to `null` and only ever sets them from Shelly's room-metadata map. For any vendor other than `SHELLY` that map is always empty, so a `Device`'s own `locationId` — e.g. the one `GoeCloudGateway` sets from config — would silently be discarded on every sync.

- [ ] **Step 1: Write the failing tests**

Add to `src/test/java/com/smarthome/service/DeviceSyncServiceTest.java` — first add the needed imports and a `LocationRepository`/`GoeCloudGateway` field, then the two test methods.

Change the top of the class from:

```java
import com.smarthome.AbstractIntegrationTest;
import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

class DeviceSyncServiceTest extends AbstractIntegrationTest {

    @Autowired DeviceSyncService deviceSyncService;
    @Autowired DeviceRepository deviceRepository;
    @Autowired ZoneRepository zoneRepository;

    @MockBean ShellyCloudGateway shellyCloudGateway;
```

to:

```java
import com.smarthome.AbstractIntegrationTest;
import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.gateway.goe.GoeCloudGateway;
import com.smarthome.gateway.shelly.ShellyCloudGateway;
import com.smarthome.gateway.shelly.dto.ShellyDeviceListEntryDto;
import com.smarthome.persistence.DeviceRepository;
import com.smarthome.persistence.LocationRepository;
import com.smarthome.persistence.ZoneRepository;
import com.smarthome.persistence.entity.LocationEntity;
import com.smarthome.web.dto.SyncReport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

class DeviceSyncServiceTest extends AbstractIntegrationTest {

    @Autowired DeviceSyncService deviceSyncService;
    @Autowired DeviceRepository deviceRepository;
    @Autowired ZoneRepository zoneRepository;
    @Autowired LocationRepository locationRepository;

    @MockBean ShellyCloudGateway shellyCloudGateway;
    @MockBean GoeCloudGateway goeCloudGateway;
```

Then add these two test methods at the end of the class, just before the final closing `}`:

```java
    @Test
    void syncCreatesGoeDeviceWithConfiguredLocationId() {
        LocationEntity location = locationRepository.save(new LocationEntity("Pachergasse"));
        when(goeCloudGateway.vendor()).thenReturn(DeviceVendor.GOE);
        when(goeCloudGateway.listDevices()).thenReturn(List.of(
                new Device("goe-sync-1", DeviceVendor.GOE, "Wallbox Pachergasse", location.getId(), null, "wallbox", true, Instant.now())));

        SyncReport report = deviceSyncService.sync(DeviceVendor.GOE);

        assertThat(report.devicesCreated()).isEqualTo(1);
        assertThat(deviceRepository.findById("goe-sync-1").get().getLocationId()).isEqualTo(location.getId());
        assertThat(deviceRepository.findById("goe-sync-1").get().getZoneId()).isNull();
    }

    @Test
    void syncKeepsGoeLocationIdOnUpdate() {
        LocationEntity location = locationRepository.save(new LocationEntity("Bad Kleinkirchheim"));
        when(goeCloudGateway.vendor()).thenReturn(DeviceVendor.GOE);
        when(goeCloudGateway.listDevices()).thenReturn(List.of(
                new Device("goe-sync-2", DeviceVendor.GOE, "Wallbox BKK", location.getId(), null, "wallbox", true, Instant.now())));
        deviceSyncService.sync(DeviceVendor.GOE);

        SyncReport secondReport = deviceSyncService.sync(DeviceVendor.GOE);

        assertThat(secondReport.devicesCreated()).isZero();
        assertThat(secondReport.devicesUpdated()).isEqualTo(1);
        assertThat(deviceRepository.findById("goe-sync-2").get().getLocationId()).isEqualTo(location.getId());
    }
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew test --tests "com.smarthome.service.DeviceSyncServiceTest" --console=plain -q`
Expected: FAIL — `syncCreatesGoeDeviceWithConfiguredLocationId` and `syncKeepsGoeLocationIdOnUpdate` fail because `locationId` comes back `null` (the sync loop currently always sets it to `null` for non-Shelly vendors).

- [ ] **Step 3: Write minimal implementation**

In `src/main/java/com/smarthome/service/DeviceSyncService.java`, change:

```java
        for (Device device : devicesToSync) {
            Long zoneId = null;
            Long locationId = null;
            ShellyDeviceListEntryDto entry = metadata.get(device.vendorDeviceId());
            if (entry != null && entry.roomId() != null) {
```

to:

```java
        for (Device device : devicesToSync) {
            // For vendors without Shelly-style room metadata (entry stays null below), fall
            // back to whatever locationId/zoneId the gateway already put on the Device itself
            // instead of forcing null — e.g. GoeCloudGateway sets locationId from static config.
            Long zoneId = device.zoneId();
            Long locationId = device.locationId();
            ShellyDeviceListEntryDto entry = metadata.get(device.vendorDeviceId());
            if (entry != null && entry.roomId() != null) {
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew test --tests "com.smarthome.service.DeviceSyncServiceTest" --console=plain -q`
Expected: PASS (all tests in the class, including the pre-existing Shelly ones — Shelly's `Device` objects always have `locationId()`/`zoneId()` as `null` coming out of `ShellyCloudGateway.toDevice()`, so the fallback is a no-op for Shelly and existing behavior is unchanged).

- [ ] **Step 5: Commit**

```bash
git add src/main/java/com/smarthome/service/DeviceSyncService.java src/test/java/com/smarthome/service/DeviceSyncServiceTest.java
git commit -m "Fix DeviceSyncService to keep a gateway-provided locationId/zoneId for non-Shelly vendors"
```

---

### Task 6: Document go-e configuration in `backend/README.md`

**Files:**
- Modify: `README.md` (in `backend/`)

**Interfaces:** None — documentation only.

**Note:** Unlike the plan's original draft, go-e charger config (including
`token`) is provided entirely via Vault, the same mechanism already used
for `shelly.cloud.auth-key` — not environment variables. This matches a
ruling made during execution (see the SDD ledger): the charger list is
not itself secret, but keeping all four fields (`serial`, `token`, `name`,
`location-id`) together in one Vault KV document is simpler than splitting
across two property sources. Spring's relaxed/indexed-list binding for
`@ConfigurationProperties` works identically regardless of which property
source (Vault, application.yml, env vars) supplies the values — this
requires no code changes to `GoeChargerProperties` (Task 1).

- [ ] **Step 1: Add go-e config documentation**

In `README.md`, add a new row to the existing "Secrets in Vault" table
(the one listing `shelly.cloud.auth-key` etc.) is not enough by itself
since the go-e keys are index-based and variable in count — instead, add
a new subsection right after the existing "Secrets in Vault" section:

```markdown
## go-e wallbox configuration (Vault)

Unlike Shelly (one account-wide Cloud API key), each go-e wallbox has its
own API token and is addressed by its serial number — there is no
"list all my chargers" endpoint. The full charger list (serial, token,
name, location) is stored as flat, indexed keys in the same
`secret/smarthome` Vault KV path used for `shelly.cloud.auth-key`, and
binds directly to `goe.cloud.chargers` (a `List` of charger entries) via
Spring's ordinary relaxed/indexed-list property binding:

```
goe.cloud.chargers[0].serial      = 123456
goe.cloud.chargers[0].token       = <go-e API token for this wallbox>
goe.cloud.chargers[0].name        = Wallbox Pachergasse
goe.cloud.chargers[0].location-id = 1
goe.cloud.chargers[1].serial      = 654321
goe.cloud.chargers[1].token       = <go-e API token for this wallbox>
goe.cloud.chargers[1].name        = Wallbox Bad Kleinkirchheim
goe.cloud.chargers[1].location-id = 2
```

The go-e API token is displayed in the go-e app under Internet / Advanced
Settings on the wallbox itself. `location-id` must reference an existing
row in the `location` table (see `GET /api/v1/locations`). If no go-e
wallbox exists for a given deployment (0 or 1 wallbox per location, per
the design spec), omit that index's `goe.cloud.chargers[n].*` keys
entirely — the sync simply reports zero go-e devices for that slot, it
does not fail.
```

- [ ] **Step 2: Verify the README renders sensibly**

Run: `cat README.md` (from `backend/`) and read through the new section for typos/formatting.
Expected: The new "go-e wallbox configuration (Vault)" section reads clearly and the code block is properly fenced.

- [ ] **Step 3: Commit**

```bash
git add README.md
git commit -m "Document go-e wallbox Vault configuration in backend README"
```

---

### Task 7: Full verification

**Files:** None — verification only.

- [ ] **Step 1: Run the full backend test suite**

Run: `./gradlew test --console=plain -q`
Expected: PASS, 0 failures — includes all new go-e tests (Tasks 1–3), the modified `DeviceSyncServiceTest` (Task 5), and every pre-existing test (Shelly, WiFi, bulk-update, etc.) unaffected.

- [ ] **Step 2: Confirm no leftover references to the old hard-coded-null behavior**

Run: `grep -n "Long zoneId = null" src/main/java/com/smarthome/service/DeviceSyncService.java`
Expected: No match (confirms Task 5's fix is in place and wasn't reverted by a later edit).
