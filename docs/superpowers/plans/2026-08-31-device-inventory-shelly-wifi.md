# Device Inventory & Shelly WLAN Management Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the Spring Boot backend for GitHub issue #1 — a vendor-neutral device/zone/location inventory backed by a Shelly Cloud API gateway, with WLAN-network CRUD, a scheduled sync job, and an auditable bulk WLAN-rollout endpoint.

**Architecture:** Layered Spring Boot app: JPA entities + repositories (persistence) → domain records (`Device`, `WifiNetwork`, …, immutable, vendor-neutral where the spec calls for it) → `DeviceGateway`/`ShellyWifiCapableGateway` abstraction with a single `ShellyCloudGateway` implementation talking to the Shelly Cloud API → services (sync, WifiNetwork CRUD, bulk update) → REST controllers matching `SmartHomeApi`. PostgreSQL via Flyway migrations; Testcontainers for integration tests.

**Tech Stack:** Java 21, Spring Boot 3.3.x (Web, Data JPA, Validation), Gradle (Kotlin DSL), PostgreSQL + Flyway, JUnit 5, Mockito, AssertJ, Spring `MockRestServiceServer` (Shelly HTTP client tests), Testcontainers (`@DataJpaTest`/`@SpringBootTest` against real Postgres).

**Spec:** `docs/superpowers/specs/2026-08-30-shelly-device-wifi-management-design.md`

## Global Constraints

- Java 21, Gradle Kotlin DSL, project root at `backend/` (leaves repo root free for a future SwiftUI client directory).
- Base package: `com.smarthome`.
- All persistence via Spring Data JPA + Flyway migrations under `backend/src/main/resources/db/migration`; one migration file per task that changes schema, numbered sequentially (`V1__`, `V2__`, …).
- Domain layer uses immutable Java records exactly as named in the spec (`Device`, `Location`, `Zone`, `WifiNetwork`, `DeviceWifiAssignment`, `WifiUpdateLog`, `BulkUpdateJob`, `BulkUpdateJobItem`, plus enums `DeviceVendor`, `WifiSlot`, `WifiSyncStatus`, `BulkUpdateJobStatus`). JPA entities are separate mutable classes in `persistence.entity`; each service maps entity ↔ domain record explicitly (no JPA annotations on domain records).
- **Zone → Location resolution gap (not covered by the spec):** the Shelly Cloud API has no concept of our `Location`; a newly-discovered Shelly "Room" therefore cannot be auto-assigned to Maria Enzersdorf or Bad Kleinkirchheim. Resolution for this plan: `Zone.locationId` and `Device.locationId` are **nullable**. The sync job creates new zones with `locationId = null` ("unassigned"); location-scoped queries simply exclude them until someone assigns a location directly in the database. No admin endpoint for this assignment is in scope for issue #1 — flag it to the user as a follow-up if it turns out to be needed day-to-day.
- Every REST endpoint from `SmartHomeApi` in the spec must exist by the end of this plan; Task 15 does a final coverage pass.
- Run `cd backend && ./gradlew test` before every commit; all tests must pass.

---

### Task 1: Gradle/Spring Boot project scaffolding

**Files:**
- Create: `backend/settings.gradle.kts`
- Create: `backend/build.gradle.kts`
- Create: `backend/gradle.properties`
- Create: `backend/src/main/java/com/smarthome/SmartHomeApplication.java`
- Create: `backend/src/main/resources/application.yml`
- Test: `backend/src/test/java/com/smarthome/SmartHomeApplicationTests.java`

**Interfaces:**
- Produces: `com.smarthome.SmartHomeApplication` (the `@SpringBootApplication` entry point every later Spring context test boots).

- [ ] **Step 1: Write `settings.gradle.kts` and `build.gradle.kts`**

`backend/settings.gradle.kts`:
```kotlin
rootProject.name = "smart-home-backend"
```

`backend/build.gradle.kts`:
```kotlin
plugins {
    java
    id("org.springframework.boot") version "3.3.4"
    id("io.spring.dependency-management") version "1.1.6"
}

group = "com.smarthome"
version = "0.0.1-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.flywaydb:flyway-core")
    implementation("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:junit-jupiter")
    testImplementation("org.testcontainers:postgresql")
}

tasks.withType<Test> {
    useJUnitPlatform()
}
```

`backend/gradle.properties`:
```properties
org.gradle.jvmargs=-Xmx1024m
```

- [ ] **Step 2: Generate the Gradle wrapper**

Run: `cd backend && gradle wrapper --gradle-version 8.10.2`
Expected: creates `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties`.

- [ ] **Step 3: Write the failing context test**

```java
package com.smarthome;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class SmartHomeApplicationTests {

    @Test
    void contextLoads() {
    }
}
```

- [ ] **Step 4: Run it and confirm it fails to compile**

Run: `cd backend && ./gradlew test`
Expected: FAIL — `SmartHomeApplication` / `@SpringBootApplication` class does not exist yet, compilation error.

- [ ] **Step 5: Create the application class and config**

```java
package com.smarthome;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class SmartHomeApplication {
    public static void main(String[] args) {
        SpringApplication.run(SmartHomeApplication.class, args);
    }
}
```

`backend/src/main/resources/application.yml`:
```yaml
spring:
  application:
    name: smart-home-backend
  datasource:
    url: ${DB_URL:jdbc:postgresql://localhost:5432/smarthome}
    username: ${DB_USERNAME:smarthome}
    password: ${DB_PASSWORD:smarthome}
  jpa:
    hibernate:
      ddl-auto: validate
    open-in-view: false
  flyway:
    enabled: true

shelly:
  cloud:
    server-uri: ${SHELLY_SERVER_URI:https://shelly-api.example.com}
    auth-key: ${SHELLY_AUTH_KEY:}
    devices-status-path: /device/all_status
    rpc-path: /device/rpc

smarthome:
  sync:
    interval-ms: ${SYNC_INTERVAL_MS:300000}
```

- [ ] **Step 6: Run tests, confirm pass**

Run: `cd backend && ./gradlew test`
Expected: PASS (1 test).

- [ ] **Step 7: Commit**

```bash
git add backend/settings.gradle.kts backend/build.gradle.kts backend/gradle.properties backend/gradlew backend/gradlew.bat backend/gradle backend/src
git commit -m "Scaffold Spring Boot backend project"
```

---

### Task 2: Flyway baseline schema (Location, Zone)

**Files:**
- Create: `backend/src/main/resources/db/migration/V1__init_location_zone.sql`
- Create: `backend/src/test/java/com/smarthome/AbstractIntegrationTest.java`
- Test: `backend/src/test/java/com/smarthome/persistence/FlywayMigrationTest.java`

**Interfaces:**
- Produces: `com.smarthome.AbstractIntegrationTest` — base class every later `@SpringBootTest`/`@DataJpaTest` integration test extends; boots a shared Testcontainers Postgres via `@ServiceConnection` and is annotated `@SpringBootTest` + `@Testcontainers`.
- Produces: tables `location`, `zone`.

- [ ] **Step 1: Write the failing migration test**

```java
package com.smarthome.persistence;

import com.smarthome.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

class FlywayMigrationTest extends AbstractIntegrationTest {

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    void locationAndZoneTablesExist() {
        Integer locationRows = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM location", Integer.class);
        Integer zoneRows = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM zone", Integer.class);
        assertThat(locationRows).isZero();
        assertThat(zoneRows).isZero();
    }
}
```

```java
package com.smarthome;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest
public abstract class AbstractIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16-alpine");
}
```

- [ ] **Step 2: Run it, confirm it fails**

Run: `cd backend && ./gradlew test --tests "com.smarthome.persistence.FlywayMigrationTest"`
Expected: FAIL — relation "location" does not exist (no migration yet).

- [ ] **Step 3: Write the migration**

```sql
-- V1__init_location_zone.sql
CREATE TABLE location (
    id   BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL
);

CREATE TABLE zone (
    id                BIGSERIAL PRIMARY KEY,
    location_id       BIGINT REFERENCES location(id),
    external_room_id  VARCHAR(255),
    name              VARCHAR(255) NOT NULL
);

CREATE INDEX idx_zone_location_id ON zone(location_id);
CREATE UNIQUE INDEX uq_zone_external_room_id ON zone(external_room_id) WHERE external_room_id IS NOT NULL;
```

- [ ] **Step 4: Run tests, confirm pass**

Run: `cd backend && ./gradlew test --tests "com.smarthome.persistence.FlywayMigrationTest"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/resources/db/migration/V1__init_location_zone.sql backend/src/test/java/com/smarthome/AbstractIntegrationTest.java backend/src/test/java/com/smarthome/persistence/FlywayMigrationTest.java
git commit -m "Add Flyway baseline schema for location and zone"
```

---

### Task 3: Location & Zone domain, persistence, service, REST

**Files:**
- Create: `backend/src/main/java/com/smarthome/domain/Location.java`
- Create: `backend/src/main/java/com/smarthome/domain/Zone.java`
- Create: `backend/src/main/java/com/smarthome/persistence/entity/LocationEntity.java`
- Create: `backend/src/main/java/com/smarthome/persistence/entity/ZoneEntity.java`
- Create: `backend/src/main/java/com/smarthome/persistence/LocationRepository.java`
- Create: `backend/src/main/java/com/smarthome/persistence/ZoneRepository.java`
- Create: `backend/src/main/java/com/smarthome/service/LocationService.java`
- Create: `backend/src/main/java/com/smarthome/web/LocationController.java`
- Test: `backend/src/test/java/com/smarthome/service/LocationServiceTest.java`
- Test: `backend/src/test/java/com/smarthome/web/LocationControllerTest.java`

**Interfaces:**
- Consumes: `AbstractIntegrationTest` (Task 2).
- Produces: `LocationService.listLocations(): List<Location>`, `LocationService.listZones(Long locationId): List<Zone>`, `LocationRepository`, `ZoneRepository` (used by Task 5's sync job to upsert zones).

- [ ] **Step 1: Write domain records**

```java
package com.smarthome.domain;

public record Location(Long id, String name) {}
```

```java
package com.smarthome.domain;

public record Zone(Long id, Long locationId, String externalRoomId, String name) {}
```

- [ ] **Step 2: Write JPA entities**

```java
package com.smarthome.persistence.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "location")
public class LocationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    protected LocationEntity() {}

    public LocationEntity(String name) {
        this.name = name;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
}
```

```java
package com.smarthome.persistence.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "zone")
public class ZoneEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "location_id")
    private Long locationId;

    @Column(name = "external_room_id")
    private String externalRoomId;

    @Column(nullable = false)
    private String name;

    protected ZoneEntity() {}

    public ZoneEntity(Long locationId, String externalRoomId, String name) {
        this.locationId = locationId;
        this.externalRoomId = externalRoomId;
        this.name = name;
    }

    public Long getId() { return id; }
    public Long getLocationId() { return locationId; }
    public void setLocationId(Long locationId) { this.locationId = locationId; }
    public String getExternalRoomId() { return externalRoomId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
}
```

- [ ] **Step 3: Write repositories**

```java
package com.smarthome.persistence;

import com.smarthome.persistence.entity.LocationEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LocationRepository extends JpaRepository<LocationEntity, Long> {}
```

```java
package com.smarthome.persistence;

import com.smarthome.persistence.entity.ZoneEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface ZoneRepository extends JpaRepository<ZoneEntity, Long> {
    List<ZoneEntity> findByLocationId(Long locationId);
    Optional<ZoneEntity> findByExternalRoomId(String externalRoomId);
}
```

- [ ] **Step 4: Write the failing service test**

```java
package com.smarthome.service;

import com.smarthome.AbstractIntegrationTest;
import com.smarthome.domain.Location;
import com.smarthome.domain.Zone;
import com.smarthome.persistence.LocationRepository;
import com.smarthome.persistence.ZoneRepository;
import com.smarthome.persistence.entity.LocationEntity;
import com.smarthome.persistence.entity.ZoneEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LocationServiceTest extends AbstractIntegrationTest {

    @Autowired LocationService locationService;
    @Autowired LocationRepository locationRepository;
    @Autowired ZoneRepository zoneRepository;

    @Test
    void listLocationsReturnsAllLocations() {
        LocationEntity saved = locationRepository.save(new LocationEntity("Maria Enzersdorf"));

        List<Location> result = locationService.listLocations();

        assertThat(result).contains(new Location(saved.getId(), "Maria Enzersdorf"));
    }

    @Test
    void listZonesReturnsOnlyZonesForGivenLocation() {
        LocationEntity location = locationRepository.save(new LocationEntity("Bad Kleinkirchheim"));
        ZoneEntity zone = zoneRepository.save(new ZoneEntity(location.getId(), "room-1", "Wohnzimmer"));
        zoneRepository.save(new ZoneEntity(null, "room-2", "Unassigned Room"));

        List<Zone> result = locationService.listZones(location.getId());

        assertThat(result).containsExactly(new Zone(zone.getId(), location.getId(), "room-1", "Wohnzimmer"));
    }
}
```

- [ ] **Step 5: Run, confirm it fails to compile (no `LocationService` yet)**

Run: `cd backend && ./gradlew test --tests "com.smarthome.service.LocationServiceTest"`
Expected: FAIL — compilation error, `LocationService` not found.

- [ ] **Step 6: Implement `LocationService`**

```java
package com.smarthome.service;

import com.smarthome.domain.Location;
import com.smarthome.domain.Zone;
import com.smarthome.persistence.LocationRepository;
import com.smarthome.persistence.ZoneRepository;
import com.smarthome.persistence.entity.LocationEntity;
import com.smarthome.persistence.entity.ZoneEntity;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class LocationService {

    private final LocationRepository locationRepository;
    private final ZoneRepository zoneRepository;

    public LocationService(LocationRepository locationRepository, ZoneRepository zoneRepository) {
        this.locationRepository = locationRepository;
        this.zoneRepository = zoneRepository;
    }

    public List<Location> listLocations() {
        return locationRepository.findAll().stream().map(LocationService::toDomain).toList();
    }

    public List<Zone> listZones(Long locationId) {
        return zoneRepository.findByLocationId(locationId).stream().map(LocationService::toDomain).toList();
    }

    private static Location toDomain(LocationEntity e) {
        return new Location(e.getId(), e.getName());
    }

    private static Zone toDomain(ZoneEntity e) {
        return new Zone(e.getId(), e.getLocationId(), e.getExternalRoomId(), e.getName());
    }
}
```

- [ ] **Step 7: Run, confirm pass**

Run: `cd backend && ./gradlew test --tests "com.smarthome.service.LocationServiceTest"`
Expected: PASS.

- [ ] **Step 8: Write the failing controller test**

```java
package com.smarthome.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.domain.Location;
import com.smarthome.service.LocationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(LocationController.class)
class LocationControllerTest {

    @Autowired MockMvc mockMvc;
    @MockBean LocationService locationService;

    @Test
    void getLocationsReturnsJsonArray() throws Exception {
        when(locationService.listLocations()).thenReturn(List.of(new Location(1L, "Maria Enzersdorf")));

        mockMvc.perform(get("/api/v1/locations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].name").value("Maria Enzersdorf"));
    }
}
```

- [ ] **Step 9: Run, confirm it fails (no controller)**

Run: `cd backend && ./gradlew test --tests "com.smarthome.web.LocationControllerTest"`
Expected: FAIL — compilation error.

- [ ] **Step 10: Implement `LocationController`**

```java
package com.smarthome.web;

import com.smarthome.domain.Location;
import com.smarthome.domain.Zone;
import com.smarthome.service.LocationService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class LocationController {

    private final LocationService locationService;

    public LocationController(LocationService locationService) {
        this.locationService = locationService;
    }

    @GetMapping("/locations")
    public List<Location> getLocations() {
        return locationService.listLocations();
    }

    @GetMapping("/locations/{locationId}/zones")
    public List<Zone> getZones(@PathVariable Long locationId) {
        return locationService.listZones(locationId);
    }
}
```

- [ ] **Step 11: Run tests, confirm pass**

Run: `cd backend && ./gradlew test`
Expected: PASS (all tests so far).

- [ ] **Step 12: Commit**

```bash
git add backend/src/main/java/com/smarthome/domain/Location.java backend/src/main/java/com/smarthome/domain/Zone.java backend/src/main/java/com/smarthome/persistence backend/src/main/java/com/smarthome/service/LocationService.java backend/src/main/java/com/smarthome/web/LocationController.java backend/src/test/java/com/smarthome/service/LocationServiceTest.java backend/src/test/java/com/smarthome/web/LocationControllerTest.java
git commit -m "Add Location/Zone domain, persistence, service and REST endpoints"
```

---

### Task 4: WifiNetwork schema, domain, CRUD service, REST

**Files:**
- Create: `backend/src/main/resources/db/migration/V2__wifi_network.sql`
- Create: `backend/src/main/java/com/smarthome/domain/WifiNetwork.java`
- Create: `backend/src/main/java/com/smarthome/persistence/entity/WifiNetworkEntity.java`
- Create: `backend/src/main/java/com/smarthome/persistence/WifiNetworkRepository.java`
- Create: `backend/src/main/java/com/smarthome/web/dto/WifiNetworkRequest.java`
- Create: `backend/src/main/java/com/smarthome/service/WifiNetworkService.java`
- Create: `backend/src/main/java/com/smarthome/web/WifiNetworkController.java`
- Test: `backend/src/test/java/com/smarthome/service/WifiNetworkServiceTest.java`

**Interfaces:**
- Consumes: `LocationRepository` (Task 3, to validate `locationId` exists).
- Produces: `WifiNetworkService.list(Long locationId)`, `.create(Long locationId, WifiNetworkRequest)`, `.update(Long wifiNetworkId, WifiNetworkRequest)`; `WifiNetworkRepository.findById`, `.findByLocationId` (consumed by Task 11's bulk-update service).

- [ ] **Step 1: Write the migration**

```sql
-- V2__wifi_network.sql
CREATE TABLE wifi_network (
    id          BIGSERIAL PRIMARY KEY,
    location_id BIGINT NOT NULL REFERENCES location(id),
    ssid        VARCHAR(255) NOT NULL,
    password    VARCHAR(255) NOT NULL,
    is_default  BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX idx_wifi_network_location_id ON wifi_network(location_id);
```

- [ ] **Step 2: Write domain record and request DTO**

```java
package com.smarthome.domain;

public record WifiNetwork(Long id, Long locationId, String ssid, String password, boolean isDefault) {}
```

```java
package com.smarthome.web.dto;

import jakarta.validation.constraints.NotBlank;

public record WifiNetworkRequest(@NotBlank String ssid, @NotBlank String password, boolean isDefault) {}
```

- [ ] **Step 3: Write the JPA entity and repository**

```java
package com.smarthome.persistence.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "wifi_network")
public class WifiNetworkEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "location_id", nullable = false)
    private Long locationId;

    @Column(nullable = false)
    private String ssid;

    @Column(nullable = false)
    private String password;

    @Column(name = "is_default", nullable = false)
    private boolean isDefault;

    protected WifiNetworkEntity() {}

    public WifiNetworkEntity(Long locationId, String ssid, String password, boolean isDefault) {
        this.locationId = locationId;
        this.ssid = ssid;
        this.password = password;
        this.isDefault = isDefault;
    }

    public Long getId() { return id; }
    public Long getLocationId() { return locationId; }
    public String getSsid() { return ssid; }
    public void setSsid(String ssid) { this.ssid = ssid; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public boolean isDefault() { return isDefault; }
    public void setDefault(boolean isDefault) { this.isDefault = isDefault; }
}
```

```java
package com.smarthome.persistence;

import com.smarthome.persistence.entity.WifiNetworkEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface WifiNetworkRepository extends JpaRepository<WifiNetworkEntity, Long> {
    List<WifiNetworkEntity> findByLocationId(Long locationId);
}
```

- [ ] **Step 4: Write the failing service test**

```java
package com.smarthome.service;

import com.smarthome.AbstractIntegrationTest;
import com.smarthome.domain.WifiNetwork;
import com.smarthome.persistence.LocationRepository;
import com.smarthome.persistence.entity.LocationEntity;
import com.smarthome.web.dto.WifiNetworkRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

class WifiNetworkServiceTest extends AbstractIntegrationTest {

    @Autowired WifiNetworkService wifiNetworkService;
    @Autowired LocationRepository locationRepository;

    @Test
    void createAndUpdateWifiNetwork() {
        LocationEntity location = locationRepository.save(new LocationEntity("Maria Enzersdorf"));

        WifiNetwork created = wifiNetworkService.create(location.getId(),
                new WifiNetworkRequest("LINNET", "wrongpass", true));

        assertThat(created.ssid()).isEqualTo("LINNET");
        assertThat(wifiNetworkService.list(location.getId())).containsExactly(created);

        WifiNetwork updated = wifiNetworkService.update(created.id(),
                new WifiNetworkRequest("LINNET", "correctpass", true));

        assertThat(updated.password()).isEqualTo("correctpass");
    }

    @Test
    void sameSsidAllowedAtDifferentLocations() {
        LocationEntity locationA = locationRepository.save(new LocationEntity("Maria Enzersdorf"));
        LocationEntity locationB = locationRepository.save(new LocationEntity("Bad Kleinkirchheim"));

        WifiNetwork a = wifiNetworkService.create(locationA.getId(), new WifiNetworkRequest("LINNET", "passA", true));
        WifiNetwork b = wifiNetworkService.create(locationB.getId(), new WifiNetworkRequest("LINNET", "passB", true));

        assertThat(a.ssid()).isEqualTo(b.ssid());
        assertThat(a.password()).isNotEqualTo(b.password());
    }
}
```

- [ ] **Step 5: Run, confirm it fails to compile**

Run: `cd backend && ./gradlew test --tests "com.smarthome.service.WifiNetworkServiceTest"`
Expected: FAIL — `WifiNetworkService` not found.

- [ ] **Step 6: Implement `WifiNetworkService`**

```java
package com.smarthome.service;

import com.smarthome.domain.WifiNetwork;
import com.smarthome.persistence.WifiNetworkRepository;
import com.smarthome.persistence.entity.WifiNetworkEntity;
import com.smarthome.web.dto.WifiNetworkRequest;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.NoSuchElementException;

@Service
public class WifiNetworkService {

    private final WifiNetworkRepository wifiNetworkRepository;

    public WifiNetworkService(WifiNetworkRepository wifiNetworkRepository) {
        this.wifiNetworkRepository = wifiNetworkRepository;
    }

    public List<WifiNetwork> list(Long locationId) {
        return wifiNetworkRepository.findByLocationId(locationId).stream().map(WifiNetworkService::toDomain).toList();
    }

    public WifiNetwork create(Long locationId, WifiNetworkRequest request) {
        WifiNetworkEntity saved = wifiNetworkRepository.save(
                new WifiNetworkEntity(locationId, request.ssid(), request.password(), request.isDefault()));
        return toDomain(saved);
    }

    public WifiNetwork update(Long wifiNetworkId, WifiNetworkRequest request) {
        WifiNetworkEntity entity = wifiNetworkRepository.findById(wifiNetworkId)
                .orElseThrow(() -> new NoSuchElementException("WifiNetwork " + wifiNetworkId + " not found"));
        entity.setSsid(request.ssid());
        entity.setPassword(request.password());
        entity.setDefault(request.isDefault());
        return toDomain(wifiNetworkRepository.save(entity));
    }

    private static WifiNetwork toDomain(WifiNetworkEntity e) {
        return new WifiNetwork(e.getId(), e.getLocationId(), e.getSsid(), e.getPassword(), e.isDefault());
    }
}
```

- [ ] **Step 7: Run, confirm pass**

Run: `cd backend && ./gradlew test --tests "com.smarthome.service.WifiNetworkServiceTest"`
Expected: PASS.

- [ ] **Step 8: Implement the controller (no separate test — covered by service test + Task 15 coverage pass)**

```java
package com.smarthome.web;

import com.smarthome.domain.WifiNetwork;
import com.smarthome.service.WifiNetworkService;
import com.smarthome.web.dto.WifiNetworkRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class WifiNetworkController {

    private final WifiNetworkService wifiNetworkService;

    public WifiNetworkController(WifiNetworkService wifiNetworkService) {
        this.wifiNetworkService = wifiNetworkService;
    }

    @GetMapping("/locations/{locationId}/wifi-networks")
    public List<WifiNetwork> getWifiNetworks(@PathVariable Long locationId) {
        return wifiNetworkService.list(locationId);
    }

    @PostMapping("/locations/{locationId}/wifi-networks")
    public WifiNetwork createWifiNetwork(@PathVariable Long locationId, @Valid @RequestBody WifiNetworkRequest request) {
        return wifiNetworkService.create(locationId, request);
    }

    @PutMapping("/wifi-networks/{wifiNetworkId}")
    public WifiNetwork updateWifiNetwork(@PathVariable Long wifiNetworkId, @Valid @RequestBody WifiNetworkRequest request) {
        return wifiNetworkService.update(wifiNetworkId, request);
    }
}
```

- [ ] **Step 9: Run full test suite, confirm pass**

Run: `cd backend && ./gradlew test`
Expected: PASS.

- [ ] **Step 10: Commit**

```bash
git add backend/src/main/resources/db/migration/V2__wifi_network.sql backend/src/main/java/com/smarthome/domain/WifiNetwork.java backend/src/main/java/com/smarthome/persistence/entity/WifiNetworkEntity.java backend/src/main/java/com/smarthome/persistence/WifiNetworkRepository.java backend/src/main/java/com/smarthome/web/dto/WifiNetworkRequest.java backend/src/main/java/com/smarthome/service/WifiNetworkService.java backend/src/main/java/com/smarthome/web/WifiNetworkController.java backend/src/test/java/com/smarthome/service/WifiNetworkServiceTest.java
git commit -m "Add WifiNetwork CRUD (per-location, same-SSID-different-password support)"
```

---

### Task 5: Device schema, domain, repository, list endpoint

**Files:**
- Create: `backend/src/main/resources/db/migration/V3__device.sql`
- Create: `backend/src/main/java/com/smarthome/domain/DeviceVendor.java`
- Create: `backend/src/main/java/com/smarthome/domain/Device.java`
- Create: `backend/src/main/java/com/smarthome/persistence/entity/DeviceEntity.java`
- Create: `backend/src/main/java/com/smarthome/persistence/DeviceRepository.java`
- Create: `backend/src/main/java/com/smarthome/service/DeviceService.java`
- Create: `backend/src/main/java/com/smarthome/web/DeviceController.java`
- Test: `backend/src/test/java/com/smarthome/service/DeviceServiceTest.java`

**Interfaces:**
- Produces: `DeviceRepository` (consumed by Task 8's sync service and Task 12's bulk-update service), `DeviceService.list(Long locationId, Long zoneId, DeviceVendor vendor): List<Device>`.

- [ ] **Step 1: Write the migration**

```sql
-- V3__device.sql
CREATE TABLE device (
    vendor_device_id VARCHAR(255) PRIMARY KEY,
    vendor           VARCHAR(50) NOT NULL,
    name             VARCHAR(255) NOT NULL,
    location_id      BIGINT REFERENCES location(id),
    zone_id          BIGINT REFERENCES zone(id),
    device_type      VARCHAR(100),
    is_online        BOOLEAN NOT NULL DEFAULT FALSE,
    last_synced_at   TIMESTAMPTZ
);

CREATE INDEX idx_device_location_id ON device(location_id);
CREATE INDEX idx_device_zone_id ON device(zone_id);
CREATE INDEX idx_device_vendor ON device(vendor);
```

- [ ] **Step 2: Write domain enum and record**

```java
package com.smarthome.domain;

public enum DeviceVendor { SHELLY }
```

```java
package com.smarthome.domain;

import java.time.Instant;

public record Device(
        String vendorDeviceId,
        DeviceVendor vendor,
        String name,
        Long locationId,
        Long zoneId,
        String deviceType,
        boolean isOnline,
        Instant lastSyncedAt
) {}
```

- [ ] **Step 3: Write the JPA entity and repository**

```java
package com.smarthome.persistence.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "device")
public class DeviceEntity {

    @Id
    @Column(name = "vendor_device_id")
    private String vendorDeviceId;

    @Column(nullable = false)
    private String vendor;

    @Column(nullable = false)
    private String name;

    @Column(name = "location_id")
    private Long locationId;

    @Column(name = "zone_id")
    private Long zoneId;

    @Column(name = "device_type")
    private String deviceType;

    @Column(name = "is_online", nullable = false)
    private boolean isOnline;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    protected DeviceEntity() {}

    public DeviceEntity(String vendorDeviceId, String vendor, String name, Long locationId, Long zoneId,
                         String deviceType, boolean isOnline, Instant lastSyncedAt) {
        this.vendorDeviceId = vendorDeviceId;
        this.vendor = vendor;
        this.name = name;
        this.locationId = locationId;
        this.zoneId = zoneId;
        this.deviceType = deviceType;
        this.isOnline = isOnline;
        this.lastSyncedAt = lastSyncedAt;
    }

    public String getVendorDeviceId() { return vendorDeviceId; }
    public String getVendor() { return vendor; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Long getLocationId() { return locationId; }
    public void setLocationId(Long locationId) { this.locationId = locationId; }
    public Long getZoneId() { return zoneId; }
    public void setZoneId(Long zoneId) { this.zoneId = zoneId; }
    public String getDeviceType() { return deviceType; }
    public boolean isOnline() { return isOnline; }
    public void setOnline(boolean online) { isOnline = online; }
    public Instant getLastSyncedAt() { return lastSyncedAt; }
    public void setLastSyncedAt(Instant lastSyncedAt) { this.lastSyncedAt = lastSyncedAt; }
}
```

```java
package com.smarthome.persistence;

import com.smarthome.persistence.entity.DeviceEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface DeviceRepository extends JpaRepository<DeviceEntity, String> {

    @Query("""
        SELECT d FROM DeviceEntity d
        WHERE (:locationId IS NULL OR d.locationId = :locationId)
          AND (:zoneId IS NULL OR d.zoneId = :zoneId)
          AND (:vendor IS NULL OR d.vendor = :vendor)
        """)
    List<DeviceEntity> findByFilters(@Param("locationId") Long locationId,
                                      @Param("zoneId") Long zoneId,
                                      @Param("vendor") String vendor);
}
```

- [ ] **Step 4: Write the failing service test**

```java
package com.smarthome.service;

import com.smarthome.AbstractIntegrationTest;
import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.persistence.DeviceRepository;
import com.smarthome.persistence.entity.DeviceEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DeviceServiceTest extends AbstractIntegrationTest {

    @Autowired DeviceService deviceService;
    @Autowired DeviceRepository deviceRepository;

    @Test
    void listFiltersByVendor() {
        deviceRepository.save(new DeviceEntity("shelly-1", "SHELLY", "Plug 1", null, null, "PLUS_1PM", true, Instant.now()));

        List<Device> result = deviceService.list(null, null, DeviceVendor.SHELLY);

        assertThat(result).extracting(Device::vendorDeviceId).contains("shelly-1");
    }
}
```

- [ ] **Step 5: Run, confirm it fails to compile**

Run: `cd backend && ./gradlew test --tests "com.smarthome.service.DeviceServiceTest"`
Expected: FAIL — `DeviceService` not found.

- [ ] **Step 6: Implement `DeviceService` and `DeviceController`**

```java
package com.smarthome.service;

import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.persistence.DeviceRepository;
import com.smarthome.persistence.entity.DeviceEntity;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class DeviceService {

    private final DeviceRepository deviceRepository;

    public DeviceService(DeviceRepository deviceRepository) {
        this.deviceRepository = deviceRepository;
    }

    public List<Device> list(Long locationId, Long zoneId, DeviceVendor vendor) {
        String vendorName = vendor == null ? null : vendor.name();
        return deviceRepository.findByFilters(locationId, zoneId, vendorName).stream()
                .map(DeviceService::toDomain)
                .toList();
    }

    static Device toDomain(DeviceEntity e) {
        return new Device(e.getVendorDeviceId(), DeviceVendor.valueOf(e.getVendor()), e.getName(),
                e.getLocationId(), e.getZoneId(), e.getDeviceType(), e.isOnline(), e.getLastSyncedAt());
    }
}
```

```java
package com.smarthome.web;

import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.service.DeviceService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class DeviceController {

    private final DeviceService deviceService;

    public DeviceController(DeviceService deviceService) {
        this.deviceService = deviceService;
    }

    @GetMapping("/devices")
    public List<Device> getDevices(@RequestParam(required = false) Long locationId,
                                    @RequestParam(required = false) Long zoneId,
                                    @RequestParam(required = false) DeviceVendor vendor) {
        return deviceService.list(locationId, zoneId, vendor);
    }
}
```

- [ ] **Step 7: Run full suite, confirm pass**

Run: `cd backend && ./gradlew test`
Expected: PASS.

- [ ] **Step 8: Commit**

```bash
git add backend/src/main/resources/db/migration/V3__device.sql backend/src/main/java/com/smarthome/domain/DeviceVendor.java backend/src/main/java/com/smarthome/domain/Device.java backend/src/main/java/com/smarthome/persistence/entity/DeviceEntity.java backend/src/main/java/com/smarthome/persistence/DeviceRepository.java backend/src/main/java/com/smarthome/service/DeviceService.java backend/src/main/java/com/smarthome/web/DeviceController.java backend/src/test/java/com/smarthome/service/DeviceServiceTest.java
git commit -m "Add vendor-neutral Device model, repository and /devices endpoint"
```

---

### Task 6: DeviceGateway / ShellyWifiCapableGateway interfaces + WifiConfig DTO

**Files:**
- Create: `backend/src/main/java/com/smarthome/gateway/DeviceGateway.java`
- Create: `backend/src/main/java/com/smarthome/gateway/ShellyWifiCapableGateway.java`
- Create: `backend/src/main/java/com/smarthome/gateway/WifiConfig.java`
- Create: `backend/src/main/java/com/smarthome/gateway/WifiStationConfig.java`

**Interfaces:**
- Produces: `DeviceGateway { DeviceVendor vendor(); List<Device> listDevices(); }`, `ShellyWifiCapableGateway extends DeviceGateway { WifiConfig getWifiConfig(String vendorDeviceId); void setWifiConfig(String vendorDeviceId, WifiConfig config); }`, `WifiConfig(WifiStationConfig primary, WifiStationConfig backup)`, `WifiStationConfig(boolean enabled, String ssid, String password)`. Consumed by Task 7 (`ShellyCloudGateway`), Task 8/9 (sync job), Task 12 (bulk update).

No test for this task — it's pure interface/DTO definition with no behavior; correctness is verified by the compiler once Task 7 implements it.

- [ ] **Step 1: Write the interfaces and DTOs**

```java
package com.smarthome.gateway;

import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;

import java.util.List;

public interface DeviceGateway {
    DeviceVendor vendor();
    List<Device> listDevices();
}
```

```java
package com.smarthome.gateway;

public interface ShellyWifiCapableGateway extends DeviceGateway {
    WifiConfig getWifiConfig(String vendorDeviceId);
    void setWifiConfig(String vendorDeviceId, WifiConfig config);
}
```

```java
package com.smarthome.gateway;

public record WifiConfig(WifiStationConfig primary, WifiStationConfig backup) {}
```

```java
package com.smarthome.gateway;

public record WifiStationConfig(boolean enabled, String ssid, String password) {}
```

- [ ] **Step 2: Compile the module**

Run: `cd backend && ./gradlew compileJava`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add backend/src/main/java/com/smarthome/gateway/DeviceGateway.java backend/src/main/java/com/smarthome/gateway/ShellyWifiCapableGateway.java backend/src/main/java/com/smarthome/gateway/WifiConfig.java backend/src/main/java/com/smarthome/gateway/WifiStationConfig.java
git commit -m "Define vendor-neutral DeviceGateway and Shelly WiFi capability interfaces"
```

---

### Task 7: ShellyCloudGateway — device listing

**Files:**
- Create: `backend/src/main/java/com/smarthome/gateway/shelly/ShellyCloudProperties.java`
- Create: `backend/src/main/java/com/smarthome/gateway/shelly/ShellyApiClient.java`
- Create: `backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyDeviceStatusDto.java`
- Create: `backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyAllStatusResponse.java`
- Create: `backend/src/main/java/com/smarthome/gateway/shelly/ShellyCloudGateway.java`
- Create: `backend/src/main/java/com/smarthome/config/RestClientConfig.java`
- Test: `backend/src/test/java/com/smarthome/gateway/shelly/ShellyApiClientTest.java`
- Test: `backend/src/test/java/com/smarthome/gateway/shelly/ShellyCloudGatewayTest.java`

**Interfaces:**
- Consumes: `DeviceGateway`, `ShellyWifiCapableGateway` (Task 6).
- Produces: `ShellyApiClient.getAllStatus(): Map<String, ShellyDeviceStatusDto>` (consumed by `ShellyCloudGateway` here and reused as-is in Task 8 for RPC calls), `ShellyCloudGateway implements ShellyWifiCapableGateway`.

- [ ] **Step 1: Write `ShellyCloudProperties`**

```java
package com.smarthome.gateway.shelly;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "shelly.cloud")
public class ShellyCloudProperties {

    private String serverUri;
    private String authKey;
    private String devicesStatusPath = "/device/all_status";
    private String rpcPath = "/device/rpc";

    public String getServerUri() { return serverUri; }
    public void setServerUri(String serverUri) { this.serverUri = serverUri; }
    public String getAuthKey() { return authKey; }
    public void setAuthKey(String authKey) { this.authKey = authKey; }
    public String getDevicesStatusPath() { return devicesStatusPath; }
    public void setDevicesStatusPath(String devicesStatusPath) { this.devicesStatusPath = devicesStatusPath; }
    public String getRpcPath() { return rpcPath; }
    public void setRpcPath(String rpcPath) { this.rpcPath = rpcPath; }
}
```

```java
package com.smarthome.config;

import com.smarthome.gateway.shelly.ShellyCloudProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(ShellyCloudProperties.class)
public class RestClientConfig {

    @Bean
    public RestClient shellyRestClient(ShellyCloudProperties properties) {
        return RestClient.builder().baseUrl(properties.getServerUri()).build();
    }
}
```

- [ ] **Step 2: Write DTOs**

```java
package com.smarthome.gateway.shelly.dto;

public record ShellyDeviceStatusDto(String id, String name, String type, Long roomId, String roomName, boolean online) {}
```

```java
package com.smarthome.gateway.shelly.dto;

import java.util.Map;

public record ShellyAllStatusResponse(boolean isok, Data data) {
    public record Data(Map<String, ShellyDeviceStatusDto> devicesStatus) {}
}
```

- [ ] **Step 3: Write the failing `ShellyApiClient` test**

```java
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
```

- [ ] **Step 4: Run, confirm it fails to compile**

Run: `cd backend && ./gradlew test --tests "com.smarthome.gateway.shelly.ShellyApiClientTest"`
Expected: FAIL — `ShellyApiClient` not found.

- [ ] **Step 5: Implement `ShellyApiClient`**

```java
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
```

Register it as a bean:

```java
// add to RestClientConfig
    @Bean
    public ShellyApiClient shellyApiClient(RestClient shellyRestClient, ShellyCloudProperties properties) {
        return new ShellyApiClient(shellyRestClient, properties);
    }
```

- [ ] **Step 6: Run, confirm pass**

Run: `cd backend && ./gradlew test --tests "com.smarthome.gateway.shelly.ShellyApiClientTest"`
Expected: PASS.

- [ ] **Step 7: Write the failing `ShellyCloudGateway` listDevices test**

```java
package com.smarthome.gateway.shelly;

import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.gateway.shelly.dto.ShellyDeviceStatusDto;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ShellyCloudGatewayTest {

    @Test
    void listDevicesMapsShellyStatusToDomainDevices() {
        ShellyApiClient apiClient = Mockito.mock(ShellyApiClient.class);
        Mockito.when(apiClient.getAllStatus()).thenReturn(Map.of(
                "shellyplus1pm-abc123",
                new ShellyDeviceStatusDto("shellyplus1pm-abc123", "Plug 1", "PLUS_1PM", 42L, "Wohnzimmer", true)
        ));

        ShellyCloudGateway gateway = new ShellyCloudGateway(apiClient);

        List<Device> devices = gateway.listDevices();

        assertThat(devices).hasSize(1);
        Device device = devices.get(0);
        assertThat(device.vendorDeviceId()).isEqualTo("shellyplus1pm-abc123");
        assertThat(device.vendor()).isEqualTo(DeviceVendor.SHELLY);
        assertThat(device.deviceType()).isEqualTo("PLUS_1PM");
        assertThat(device.isOnline()).isTrue();
        assertThat(device.locationId()).isNull();
        assertThat(device.zoneId()).isNull();
        assertThat(gateway.vendor()).isEqualTo(DeviceVendor.SHELLY);
    }
}
```

Note: `Device.zoneId`/`locationId` are always `null` straight out of the gateway — the gateway only knows the Shelly *room id/name*, not our internal `Zone`/`Location` rows. Task 8's sync service resolves room → zone via `externalRoomId`.

- [ ] **Step 8: Run, confirm it fails to compile**

Run: `cd backend && ./gradlew test --tests "com.smarthome.gateway.shelly.ShellyCloudGatewayTest"`
Expected: FAIL — `ShellyCloudGateway` not found.

- [ ] **Step 9: Implement `ShellyCloudGateway`**

```java
package com.smarthome.gateway.shelly;

import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.gateway.ShellyWifiCapableGateway;
import com.smarthome.gateway.WifiConfig;
import com.smarthome.gateway.shelly.dto.ShellyDeviceStatusDto;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

@Component
public class ShellyCloudGateway implements ShellyWifiCapableGateway {

    private final ShellyApiClient apiClient;

    public ShellyCloudGateway(ShellyApiClient apiClient) {
        this.apiClient = apiClient;
    }

    @Override
    public DeviceVendor vendor() {
        return DeviceVendor.SHELLY;
    }

    @Override
    public List<Device> listDevices() {
        return apiClient.getAllStatus().values().stream()
                .map(this::toDevice)
                .toList();
    }

    private Device toDevice(ShellyDeviceStatusDto dto) {
        return new Device(dto.id(), DeviceVendor.SHELLY, dto.name(), null, null, dto.type(), dto.online(), Instant.now());
    }

    @Override
    public WifiConfig getWifiConfig(String vendorDeviceId) {
        throw new UnsupportedOperationException("implemented in Task 8");
    }

    @Override
    public void setWifiConfig(String vendorDeviceId, WifiConfig config) {
        throw new UnsupportedOperationException("implemented in Task 8");
    }
}
```

Also expose the Shelly room info (`roomId`/`roomName`) the sync job needs — add a package-private accessor rather than changing the `Device` record:

```java
// add to ShellyCloudGateway
    public java.util.Map<String, ShellyDeviceStatusDto> currentDeviceStatuses() {
        return apiClient.getAllStatus();
    }
```

- [ ] **Step 10: Run, confirm pass**

Run: `cd backend && ./gradlew test --tests "com.smarthome.gateway.shelly.ShellyCloudGatewayTest"`
Expected: PASS.

- [ ] **Step 11: Run full suite, commit**

Run: `cd backend && ./gradlew test`

```bash
git add backend/src/main/java/com/smarthome/gateway/shelly backend/src/main/java/com/smarthome/config/RestClientConfig.java backend/src/test/java/com/smarthome/gateway/shelly
git commit -m "Add ShellyCloudGateway device listing via Shelly Cloud API"
```

---

### Task 8: ShellyCloudGateway — WiFi.GetConfig / WiFi.SetConfig RPC passthrough

**Files:**
- Modify: `backend/src/main/java/com/smarthome/gateway/shelly/ShellyCloudGateway.java`
- Create: `backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyWifiConfigDto.java`
- Create: `backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyStationConfigDto.java`
- Test: `backend/src/test/java/com/smarthome/gateway/shelly/ShellyCloudGatewayWifiTest.java`

**Interfaces:**
- Consumes: `ShellyApiClient.callRpc` (Task 7).
- Produces: `ShellyCloudGateway.getWifiConfig(String)`/`.setWifiConfig(String, WifiConfig)` fully implemented (consumed by Task 9's sync job and Task 12's bulk-update service).

- [ ] **Step 1: Write RPC DTOs**

```java
package com.smarthome.gateway.shelly.dto;

public record ShellyWifiConfigDto(ShellyStationConfigDto sta, ShellyStationConfigDto sta1) {}
```

```java
package com.smarthome.gateway.shelly.dto;

public record ShellyStationConfigDto(boolean enable, String ssid) {}
```

- [ ] **Step 2: Write the failing test**

```java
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

        ShellyCloudGateway gateway = new ShellyCloudGateway(apiClient);

        WifiConfig config = gateway.getWifiConfig("shellyplus1pm-abc123");

        assertThat(config.primary()).isEqualTo(new WifiStationConfig(true, "LINNET", null));
        assertThat(config.backup()).isEqualTo(new WifiStationConfig(false, "Backup-Net", null));
    }

    @Test
    void setWifiConfigSendsStaOrSta1BasedOnGivenSlotConfig() {
        ShellyApiClient apiClient = Mockito.mock(ShellyApiClient.class);
        ShellyCloudGateway gateway = new ShellyCloudGateway(apiClient);

        WifiConfig config = new WifiConfig(
                new WifiStationConfig(true, "LINNET", "correct-pass"),
                null);

        gateway.setWifiConfig("shellyplus1pm-abc123", config);

        ArgumentCaptor<Object> paramsCaptor = ArgumentCaptor.forClass(Object.class);
        verify(apiClient).callRpc(eq("shellyplus1pm-abc123"), eq("WiFi.SetConfig"), paramsCaptor.capture());
        assertThat(paramsCaptor.getValue().toString()).contains("LINNET").contains("correct-pass");
    }
}
```

- [ ] **Step 3: Run, confirm it fails**

Run: `cd backend && ./gradlew test --tests "com.smarthome.gateway.shelly.ShellyCloudGatewayWifiTest"`
Expected: FAIL — `UnsupportedOperationException` thrown, and `WifiStationConfig` currently has no `password` field (2-arg constructor), so this also fails to compile until Task 6's DTO is used with 3 args (it already is — `WifiStationConfig(boolean, String, String)` was defined in Task 6 to include `password`, so no change needed there; only `ShellyCloudGateway` needs updating).

- [ ] **Step 4: Implement the RPC-backed methods**

```java
// replace the two UnsupportedOperationException methods in ShellyCloudGateway.java
    @Override
    public WifiConfig getWifiConfig(String vendorDeviceId) {
        var dto = (com.smarthome.gateway.shelly.dto.ShellyWifiConfigDto)
                apiClient.callRpc(vendorDeviceId, "WiFi.GetConfig", null);
        return new WifiConfig(toStationConfig(dto.sta()), toStationConfig(dto.sta1()));
    }

    @Override
    public void setWifiConfig(String vendorDeviceId, WifiConfig config) {
        java.util.Map<String, Object> params = new java.util.HashMap<>();
        if (config.primary() != null) {
            params.put("sta", toRpcParams(config.primary()));
        }
        if (config.backup() != null) {
            params.put("sta1", toRpcParams(config.backup()));
        }
        apiClient.callRpc(vendorDeviceId, "WiFi.SetConfig", params);
    }

    private static WifiStationConfig toStationConfig(com.smarthome.gateway.shelly.dto.ShellyStationConfigDto dto) {
        if (dto == null) return null;
        return new WifiStationConfig(dto.enable(), dto.ssid(), null);
    }

    private static java.util.Map<String, Object> toRpcParams(WifiStationConfig station) {
        java.util.Map<String, Object> map = new java.util.HashMap<>();
        map.put("enable", station.enabled());
        map.put("ssid", station.ssid());
        map.put("pass", station.password());
        return map;
    }
```

- [ ] **Step 5: Run, confirm pass**

Run: `cd backend && ./gradlew test --tests "com.smarthome.gateway.shelly.ShellyCloudGatewayWifiTest"`
Expected: PASS.

- [ ] **Step 6: Run full suite, commit**

Run: `cd backend && ./gradlew test`

```bash
git add backend/src/main/java/com/smarthome/gateway/shelly/ShellyCloudGateway.java backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyWifiConfigDto.java backend/src/main/java/com/smarthome/gateway/shelly/dto/ShellyStationConfigDto.java backend/src/test/java/com/smarthome/gateway/shelly/ShellyCloudGatewayWifiTest.java
git commit -m "Implement WiFi.GetConfig/WiFi.SetConfig RPC passthrough in ShellyCloudGateway"
```

**Note:** go back and add `WifiStationConfig(boolean enabled, String ssid, String password)` (3-arg) to Task 6's file if it was written with only 2 args — the plan defines it with `password` from the start, so Task 6 and this task are already consistent; no rework needed if Task 6 was implemented exactly as specified above.

---

### Task 9: DeviceWifiAssignment schema, domain, repository, GET endpoint

**Files:**
- Create: `backend/src/main/resources/db/migration/V4__device_wifi_assignment.sql`
- Create: `backend/src/main/java/com/smarthome/domain/WifiSlot.java`
- Create: `backend/src/main/java/com/smarthome/domain/WifiSyncStatus.java`
- Create: `backend/src/main/java/com/smarthome/domain/DeviceWifiAssignment.java`
- Create: `backend/src/main/java/com/smarthome/persistence/entity/DeviceWifiAssignmentEntity.java`
- Create: `backend/src/main/java/com/smarthome/persistence/entity/DeviceWifiAssignmentId.java`
- Create: `backend/src/main/java/com/smarthome/persistence/DeviceWifiAssignmentRepository.java`
- Create: `backend/src/main/java/com/smarthome/service/DeviceWifiService.java`
- Create: `backend/src/main/java/com/smarthome/web/DeviceWifiController.java`
- Test: `backend/src/test/java/com/smarthome/service/DeviceWifiServiceTest.java`

**Interfaces:**
- Produces: `DeviceWifiAssignmentRepository` (consumed by Task 10's sync job and Task 12's bulk update), `DeviceWifiService.list(String vendorDeviceId): List<DeviceWifiAssignment>`.

- [ ] **Step 1: Write the migration**

```sql
-- V4__device_wifi_assignment.sql
CREATE TABLE device_wifi_assignment (
    vendor_device_id VARCHAR(255) NOT NULL REFERENCES device(vendor_device_id),
    slot              VARCHAR(20) NOT NULL,
    wifi_network_id   BIGINT REFERENCES wifi_network(id),
    enabled           BOOLEAN NOT NULL DEFAULT FALSE,
    sync_status       VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    last_synced_at    TIMESTAMPTZ,
    PRIMARY KEY (vendor_device_id, slot)
);
```

- [ ] **Step 2: Write domain enums/record**

```java
package com.smarthome.domain;

public enum WifiSlot { PRIMARY, BACKUP }
```

```java
package com.smarthome.domain;

public enum WifiSyncStatus { IN_SYNC, PENDING, MISMATCH, FAILED }
```

```java
package com.smarthome.domain;

import java.time.Instant;

public record DeviceWifiAssignment(
        String vendorDeviceId,
        WifiSlot slot,
        Long wifiNetworkId,
        boolean enabled,
        WifiSyncStatus syncStatus,
        Instant lastSyncedAt
) {}
```

- [ ] **Step 3: Write the JPA entity (composite key) and repository**

```java
package com.smarthome.persistence.entity;

import java.io.Serializable;
import java.util.Objects;

public class DeviceWifiAssignmentId implements Serializable {
    private String vendorDeviceId;
    private String slot;

    public DeviceWifiAssignmentId() {}

    public DeviceWifiAssignmentId(String vendorDeviceId, String slot) {
        this.vendorDeviceId = vendorDeviceId;
        this.slot = slot;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof DeviceWifiAssignmentId that)) return false;
        return Objects.equals(vendorDeviceId, that.vendorDeviceId) && Objects.equals(slot, that.slot);
    }

    @Override
    public int hashCode() { return Objects.hash(vendorDeviceId, slot); }
}
```

```java
package com.smarthome.persistence.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "device_wifi_assignment")
@IdClass(DeviceWifiAssignmentId.class)
public class DeviceWifiAssignmentEntity {

    @Id
    @Column(name = "vendor_device_id")
    private String vendorDeviceId;

    @Id
    private String slot;

    @Column(name = "wifi_network_id")
    private Long wifiNetworkId;

    private boolean enabled;

    @Column(name = "sync_status", nullable = false)
    private String syncStatus;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    protected DeviceWifiAssignmentEntity() {}

    public DeviceWifiAssignmentEntity(String vendorDeviceId, String slot, Long wifiNetworkId, boolean enabled,
                                       String syncStatus, Instant lastSyncedAt) {
        this.vendorDeviceId = vendorDeviceId;
        this.slot = slot;
        this.wifiNetworkId = wifiNetworkId;
        this.enabled = enabled;
        this.syncStatus = syncStatus;
        this.lastSyncedAt = lastSyncedAt;
    }

    public String getVendorDeviceId() { return vendorDeviceId; }
    public String getSlot() { return slot; }
    public Long getWifiNetworkId() { return wifiNetworkId; }
    public void setWifiNetworkId(Long wifiNetworkId) { this.wifiNetworkId = wifiNetworkId; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getSyncStatus() { return syncStatus; }
    public void setSyncStatus(String syncStatus) { this.syncStatus = syncStatus; }
    public Instant getLastSyncedAt() { return lastSyncedAt; }
    public void setLastSyncedAt(Instant lastSyncedAt) { this.lastSyncedAt = lastSyncedAt; }
}
```

```java
package com.smarthome.persistence;

import com.smarthome.persistence.entity.DeviceWifiAssignmentEntity;
import com.smarthome.persistence.entity.DeviceWifiAssignmentId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DeviceWifiAssignmentRepository extends JpaRepository<DeviceWifiAssignmentEntity, DeviceWifiAssignmentId> {
    List<DeviceWifiAssignmentEntity> findByVendorDeviceId(String vendorDeviceId);
}
```

- [ ] **Step 4: Write the failing service test**

```java
package com.smarthome.service;

import com.smarthome.AbstractIntegrationTest;
import com.smarthome.domain.DeviceWifiAssignment;
import com.smarthome.domain.WifiSlot;
import com.smarthome.persistence.DeviceRepository;
import com.smarthome.persistence.DeviceWifiAssignmentRepository;
import com.smarthome.persistence.entity.DeviceEntity;
import com.smarthome.persistence.entity.DeviceWifiAssignmentEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DeviceWifiServiceTest extends AbstractIntegrationTest {

    @Autowired DeviceWifiService deviceWifiService;
    @Autowired DeviceWifiAssignmentRepository assignmentRepository;
    @Autowired DeviceRepository deviceRepository;

    @Test
    void listReturnsAssignmentsForDevice() {
        deviceRepository.save(new DeviceEntity("shelly-1", "SHELLY", "Plug 1", null, null, "PLUS_1PM", true, Instant.now()));
        assignmentRepository.save(new DeviceWifiAssignmentEntity("shelly-1", "PRIMARY", null, true, "PENDING", null));

        List<DeviceWifiAssignment> result = deviceWifiService.list("shelly-1");

        assertThat(result).extracting(DeviceWifiAssignment::slot).containsExactly(WifiSlot.PRIMARY);
    }
}
```

- [ ] **Step 5: Run, confirm it fails to compile**

Run: `cd backend && ./gradlew test --tests "com.smarthome.service.DeviceWifiServiceTest"`
Expected: FAIL — `DeviceWifiService` not found.

- [ ] **Step 6: Implement service and controller**

```java
package com.smarthome.service;

import com.smarthome.domain.DeviceWifiAssignment;
import com.smarthome.domain.WifiSlot;
import com.smarthome.domain.WifiSyncStatus;
import com.smarthome.persistence.DeviceWifiAssignmentRepository;
import com.smarthome.persistence.entity.DeviceWifiAssignmentEntity;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class DeviceWifiService {

    private final DeviceWifiAssignmentRepository assignmentRepository;

    public DeviceWifiService(DeviceWifiAssignmentRepository assignmentRepository) {
        this.assignmentRepository = assignmentRepository;
    }

    public List<DeviceWifiAssignment> list(String vendorDeviceId) {
        return assignmentRepository.findByVendorDeviceId(vendorDeviceId).stream()
                .map(DeviceWifiService::toDomain)
                .toList();
    }

    static DeviceWifiAssignment toDomain(DeviceWifiAssignmentEntity e) {
        return new DeviceWifiAssignment(e.getVendorDeviceId(), WifiSlot.valueOf(e.getSlot()), e.getWifiNetworkId(),
                e.isEnabled(), WifiSyncStatus.valueOf(e.getSyncStatus()), e.getLastSyncedAt());
    }
}
```

```java
package com.smarthome.web;

import com.smarthome.domain.DeviceWifiAssignment;
import com.smarthome.service.DeviceWifiService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class DeviceWifiController {

    private final DeviceWifiService deviceWifiService;

    public DeviceWifiController(DeviceWifiService deviceWifiService) {
        this.deviceWifiService = deviceWifiService;
    }

    @GetMapping("/devices/{vendorDeviceId}/wifi")
    public List<DeviceWifiAssignment> getDeviceWifi(@PathVariable String vendorDeviceId) {
        return deviceWifiService.list(vendorDeviceId);
    }
}
```

- [ ] **Step 7: Run full suite, confirm pass, commit**

Run: `cd backend && ./gradlew test`

```bash
git add backend/src/main/resources/db/migration/V4__device_wifi_assignment.sql backend/src/main/java/com/smarthome/domain/WifiSlot.java backend/src/main/java/com/smarthome/domain/WifiSyncStatus.java backend/src/main/java/com/smarthome/domain/DeviceWifiAssignment.java backend/src/main/java/com/smarthome/persistence/entity/DeviceWifiAssignmentEntity.java backend/src/main/java/com/smarthome/persistence/entity/DeviceWifiAssignmentId.java backend/src/main/java/com/smarthome/persistence/DeviceWifiAssignmentRepository.java backend/src/main/java/com/smarthome/service/DeviceWifiService.java backend/src/main/java/com/smarthome/web/DeviceWifiController.java backend/src/test/java/com/smarthome/service/DeviceWifiServiceTest.java
git commit -m "Add DeviceWifiAssignment model and GET /devices/{id}/wifi endpoint"
```

---

### Task 10: Device/zone sync (device + zone upsert, cloud-wins conflict rule)

**Files:**
- Create: `backend/src/main/java/com/smarthome/service/DeviceSyncService.java`
- Create: `backend/src/main/java/com/smarthome/web/dto/SyncReport.java`
- Create: `backend/src/main/java/com/smarthome/web/SyncController.java`
- Test: `backend/src/test/java/com/smarthome/service/DeviceSyncServiceTest.java`

**Interfaces:**
- Consumes: `DeviceGateway` (Task 6), `DeviceRepository` (Task 5), `ZoneRepository` (Task 3), `ShellyCloudGateway.currentDeviceStatuses()` (Task 7) for room name/id.
- Produces: `DeviceSyncService.syncAll(): List<SyncReport>`, `DeviceSyncService.sync(DeviceVendor vendor): SyncReport` (consumed by Task 11's scheduler and this task's manual-trigger controller).

- [ ] **Step 1: Write `SyncReport`**

```java
package com.smarthome.web.dto;

import com.smarthome.domain.DeviceVendor;

public record SyncReport(DeviceVendor vendor, int devicesCreated, int devicesUpdated, int zonesCreated) {}
```

- [ ] **Step 2: Write the failing test**

```java
package com.smarthome.service;

import com.smarthome.AbstractIntegrationTest;
import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.gateway.DeviceGateway;
import com.smarthome.gateway.shelly.ShellyCloudGateway;
import com.smarthome.gateway.shelly.dto.ShellyDeviceStatusDto;
import com.smarthome.persistence.DeviceRepository;
import com.smarthome.persistence.ZoneRepository;
import com.smarthome.web.dto.SyncReport;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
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
                new Device("shelly-1", DeviceVendor.SHELLY, "Plug 1", null, null, "PLUS_1PM", true, Instant.now())));
        when(shellyCloudGateway.currentDeviceStatuses()).thenReturn(Map.of(
                "shelly-1", new ShellyDeviceStatusDto("shelly-1", "Plug 1", "PLUS_1PM", 42L, "Wohnzimmer", true)));

        SyncReport report = deviceSyncService.sync(DeviceVendor.SHELLY);

        assertThat(report.devicesCreated()).isEqualTo(1);
        assertThat(report.zonesCreated()).isEqualTo(1);
        assertThat(deviceRepository.findById("shelly-1")).isPresent();
        assertThat(zoneRepository.findByExternalRoomId("42")).isPresent();
        assertThat(zoneRepository.findByExternalRoomId("42").get().getLocationId()).isNull();
    }

    @Test
    void syncUpdatesExistingDeviceNameFromCloud() {
        when(shellyCloudGateway.vendor()).thenReturn(DeviceVendor.SHELLY);
        when(shellyCloudGateway.listDevices()).thenReturn(List.of(
                new Device("shelly-1", DeviceVendor.SHELLY, "Renamed In Cloud", null, null, "PLUS_1PM", true, Instant.now())));
        when(shellyCloudGateway.currentDeviceStatuses()).thenReturn(Map.of(
                "shelly-1", new ShellyDeviceStatusDto("shelly-1", "Renamed In Cloud", "PLUS_1PM", null, null, true)));

        deviceSyncService.sync(DeviceVendor.SHELLY);
        SyncReport secondReport = deviceSyncService.sync(DeviceVendor.SHELLY);

        assertThat(secondReport.devicesCreated()).isZero();
        assertThat(secondReport.devicesUpdated()).isEqualTo(1);
        assertThat(deviceRepository.findById("shelly-1").get().getName()).isEqualTo("Renamed In Cloud");
    }
}
```

- [ ] **Step 3: Run, confirm it fails to compile**

Run: `cd backend && ./gradlew test --tests "com.smarthome.service.DeviceSyncServiceTest"`
Expected: FAIL — `DeviceSyncService` not found.

- [ ] **Step 4: Implement `DeviceSyncService`**

```java
package com.smarthome.service;

import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.gateway.DeviceGateway;
import com.smarthome.gateway.shelly.ShellyCloudGateway;
import com.smarthome.gateway.shelly.dto.ShellyDeviceStatusDto;
import com.smarthome.persistence.DeviceRepository;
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

    public DeviceSyncService(List<DeviceGateway> gateways, ShellyCloudGateway shellyCloudGateway,
                              DeviceRepository deviceRepository, ZoneRepository zoneRepository) {
        this.gateways = gateways;
        this.shellyCloudGateway = shellyCloudGateway;
        this.deviceRepository = deviceRepository;
        this.zoneRepository = zoneRepository;
    }

    public List<SyncReport> syncAll() {
        return gateways.stream().map(gateway -> sync(gateway.vendor())).toList();
    }

    public SyncReport sync(DeviceVendor vendor) {
        DeviceGateway gateway = gateways.stream()
                .filter(g -> g.vendor() == vendor)
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("No gateway registered for vendor " + vendor));

        Map<String, ShellyDeviceStatusDto> statuses = vendor == DeviceVendor.SHELLY
                ? shellyCloudGateway.currentDeviceStatuses()
                : Map.of();

        int created = 0;
        int updated = 0;
        int zonesCreated = 0;

        for (Device device : gateway.listDevices()) {
            Long zoneId = null;
            ShellyDeviceStatusDto status = statuses.get(device.vendorDeviceId());
            if (status != null && status.roomId() != null) {
                String externalRoomId = String.valueOf(status.roomId());
                ZoneEntity zone = zoneRepository.findByExternalRoomId(externalRoomId).orElse(null);
                if (zone == null) {
                    zone = zoneRepository.save(new ZoneEntity(null, externalRoomId, status.roomName()));
                    zonesCreated++;
                } else if (!zone.getName().equals(status.roomName())) {
                    zone.setName(status.roomName());
                    zoneRepository.save(zone);
                }
                zoneId = zone.getId();
            }

            DeviceEntity existing = deviceRepository.findById(device.vendorDeviceId()).orElse(null);
            if (existing == null) {
                deviceRepository.save(new DeviceEntity(device.vendorDeviceId(), vendor.name(), device.name(),
                        null, zoneId, device.deviceType(), device.isOnline(), Instant.now()));
                created++;
            } else {
                existing.setName(device.name());
                existing.setZoneId(zoneId);
                existing.setOnline(device.isOnline());
                existing.setLastSyncedAt(Instant.now());
                deviceRepository.save(existing);
                updated++;
            }
        }

        return new SyncReport(vendor, created, updated, zonesCreated);
    }
}
```

- [ ] **Step 5: Run, confirm pass**

Run: `cd backend && ./gradlew test --tests "com.smarthome.service.DeviceSyncServiceTest"`
Expected: PASS.

- [ ] **Step 6: Add the manual sync-trigger controller**

```java
package com.smarthome.web;

import com.smarthome.domain.DeviceVendor;
import com.smarthome.service.DeviceSyncService;
import com.smarthome.web.dto.SyncReport;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class SyncController {

    private final DeviceSyncService deviceSyncService;

    public SyncController(DeviceSyncService deviceSyncService) {
        this.deviceSyncService = deviceSyncService;
    }

    @PostMapping("/sync/{vendor}")
    public SyncReport triggerSync(@PathVariable DeviceVendor vendor) {
        return deviceSyncService.sync(vendor);
    }
}
```

- [ ] **Step 7: Run full suite, commit**

Run: `cd backend && ./gradlew test`

```bash
git add backend/src/main/java/com/smarthome/service/DeviceSyncService.java backend/src/main/java/com/smarthome/web/dto/SyncReport.java backend/src/main/java/com/smarthome/web/SyncController.java backend/src/test/java/com/smarthome/service/DeviceSyncServiceTest.java
git commit -m "Add device/zone sync service with cloud-wins conflict rule and manual sync trigger"
```

---

### Task 11: WLAN status comparison in sync + scheduled job

**Files:**
- Modify: `backend/src/main/java/com/smarthome/service/DeviceSyncService.java`
- Create: `backend/src/main/java/com/smarthome/scheduling/DeviceSyncScheduler.java`
- Test: `backend/src/test/java/com/smarthome/service/DeviceSyncServiceWifiTest.java`

**Interfaces:**
- Consumes: `ShellyWifiCapableGateway.getWifiConfig` (Task 8), `DeviceWifiAssignmentRepository` (Task 9), `WifiNetworkRepository` (Task 4).
- Produces: `DeviceSyncService.sync(...)` now also updates `DeviceWifiAssignment.syncStatus`.

- [ ] **Step 1: Write the failing test**

```java
package com.smarthome.service;

import com.smarthome.AbstractIntegrationTest;
import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.domain.WifiSlot;
import com.smarthome.domain.WifiSyncStatus;
import com.smarthome.gateway.WifiConfig;
import com.smarthome.gateway.WifiStationConfig;
import com.smarthome.gateway.shelly.ShellyCloudGateway;
import com.smarthome.persistence.*;
import com.smarthome.persistence.entity.DeviceWifiAssignmentEntity;
import com.smarthome.persistence.entity.LocationEntity;
import com.smarthome.persistence.entity.WifiNetworkEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

class DeviceSyncServiceWifiTest extends AbstractIntegrationTest {

    @Autowired DeviceSyncService deviceSyncService;
    @Autowired LocationRepository locationRepository;
    @Autowired WifiNetworkRepository wifiNetworkRepository;
    @Autowired DeviceWifiAssignmentRepository assignmentRepository;

    @MockBean ShellyCloudGateway shellyCloudGateway;

    @Test
    void marksAssignmentMismatchWhenDeviceSsidDiffersFromExpectedNetwork() {
        LocationEntity location = locationRepository.save(new LocationEntity("Maria Enzersdorf"));
        WifiNetworkEntity expectedNetwork = wifiNetworkRepository.save(
                new WifiNetworkEntity(location.getId(), "LINNET", "correct-pass", true));
        assignmentRepository.save(new DeviceWifiAssignmentEntity(
                "shelly-1", "PRIMARY", expectedNetwork.getId(), true, "PENDING", null));

        when(shellyCloudGateway.vendor()).thenReturn(DeviceVendor.SHELLY);
        when(shellyCloudGateway.listDevices()).thenReturn(List.of(
                new Device("shelly-1", DeviceVendor.SHELLY, "Plug 1", null, null, "PLUS_1PM", true, Instant.now())));
        when(shellyCloudGateway.currentDeviceStatuses()).thenReturn(Map.of());
        when(shellyCloudGateway.getWifiConfig("shelly-1")).thenReturn(new WifiConfig(
                new WifiStationConfig(true, "SomeOtherNetwork", null), null));

        deviceSyncService.sync(DeviceVendor.SHELLY);

        DeviceWifiAssignmentEntity updated = assignmentRepository.findByVendorDeviceId("shelly-1").get(0);
        assertThat(updated.getSyncStatus()).isEqualTo(WifiSyncStatus.MISMATCH.name());
    }
}
```

- [ ] **Step 2: Run, confirm it fails**

Run: `cd backend && ./gradlew test --tests "com.smarthome.service.DeviceSyncServiceWifiTest"`
Expected: FAIL — assignment stays `PENDING`, sync doesn't touch WiFi status yet.

- [ ] **Step 3: Extend `DeviceSyncService`**

Add these fields/constructor params and call the new method from `sync(...)`:

```java
// add fields
    private final WifiNetworkRepository wifiNetworkRepository;
    private final DeviceWifiAssignmentRepository assignmentRepository;

// extend constructor signature to also accept WifiNetworkRepository and DeviceWifiAssignmentRepository,
// assign them to the new fields (Spring autowires by type; only one bean of each type exists)

// call at the end of the per-device loop body in sync(...), after the device upsert:
            if (gateway instanceof com.smarthome.gateway.ShellyWifiCapableGateway wifiGateway) {
                reconcileWifiStatus(wifiGateway, device.vendorDeviceId());
            }

// new private method
    private void reconcileWifiStatus(com.smarthome.gateway.ShellyWifiCapableGateway wifiGateway, String vendorDeviceId) {
        var config = wifiGateway.getWifiConfig(vendorDeviceId);
        for (var assignment : assignmentRepository.findByVendorDeviceId(vendorDeviceId)) {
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
```

- [ ] **Step 4: Run, confirm pass**

Run: `cd backend && ./gradlew test --tests "com.smarthome.service.DeviceSyncServiceWifiTest"`
Expected: PASS.

- [ ] **Step 5: Add the `@Scheduled` job**

```java
package com.smarthome.scheduling;

import com.smarthome.service.DeviceSyncService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class DeviceSyncScheduler {

    private final DeviceSyncService deviceSyncService;

    public DeviceSyncScheduler(DeviceSyncService deviceSyncService) {
        this.deviceSyncService = deviceSyncService;
    }

    @Scheduled(fixedDelayString = "${smarthome.sync.interval-ms:300000}")
    public void syncAllGateways() {
        deviceSyncService.syncAll();
    }
}
```

- [ ] **Step 6: Run full suite, commit**

Run: `cd backend && ./gradlew test`

```bash
git add backend/src/main/java/com/smarthome/service/DeviceSyncService.java backend/src/main/java/com/smarthome/scheduling/DeviceSyncScheduler.java backend/src/test/java/com/smarthome/service/DeviceSyncServiceWifiTest.java
git commit -m "Add WLAN status reconciliation (IN_SYNC/MISMATCH) and scheduled sync job"
```

---

### Task 12: WifiUpdateLog schema, domain, repository

**Files:**
- Create: `backend/src/main/resources/db/migration/V5__wifi_update_log.sql`
- Create: `backend/src/main/java/com/smarthome/domain/WifiUpdateLog.java`
- Create: `backend/src/main/java/com/smarthome/persistence/entity/WifiUpdateLogEntity.java`
- Create: `backend/src/main/java/com/smarthome/persistence/WifiUpdateLogRepository.java`
- Test: `backend/src/test/java/com/smarthome/persistence/WifiUpdateLogRepositoryTest.java`

**Interfaces:**
- Produces: `WifiUpdateLogRepository.save(WifiUpdateLogEntity)` (consumed by Task 14's bulk-update service).

- [ ] **Step 1: Write the migration**

```sql
-- V5__wifi_update_log.sql
CREATE TABLE wifi_update_log (
    id                BIGSERIAL PRIMARY KEY,
    vendor_device_id  VARCHAR(255) NOT NULL,
    slot              VARCHAR(20) NOT NULL,
    previous_ssid     VARCHAR(255),
    new_ssid          VARCHAR(255),
    status            VARCHAR(20) NOT NULL,
    error_message     VARCHAR(1000),
    triggered_by      VARCHAR(255) NOT NULL,
    timestamp         TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_wifi_update_log_device ON wifi_update_log(vendor_device_id);
```

- [ ] **Step 2: Write domain record**

```java
package com.smarthome.domain;

import java.time.Instant;

public record WifiUpdateLog(
        Long id, String vendorDeviceId, WifiSlot slot, String previousSsid, String newSsid,
        String status, String errorMessage, String triggeredBy, Instant timestamp
) {}
```

- [ ] **Step 3: Write the failing repository test**

```java
package com.smarthome.persistence;

import com.smarthome.AbstractIntegrationTest;
import com.smarthome.persistence.entity.WifiUpdateLogEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class WifiUpdateLogRepositoryTest extends AbstractIntegrationTest {

    @Autowired WifiUpdateLogRepository repository;

    @Test
    void savesAndFindsLogEntry() {
        WifiUpdateLogEntity saved = repository.save(new WifiUpdateLogEntity(
                "shelly-1", "PRIMARY", "OldNet", "LINNET", "SUCCESS", null, "christian.lintner@icloud.com", Instant.now()));

        assertThat(repository.findById(saved.getId())).isPresent();
    }
}
```

- [ ] **Step 4: Run, confirm it fails to compile**

Run: `cd backend && ./gradlew test --tests "com.smarthome.persistence.WifiUpdateLogRepositoryTest"`
Expected: FAIL — `WifiUpdateLogEntity` not found.

- [ ] **Step 5: Implement entity and repository**

```java
package com.smarthome.persistence.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "wifi_update_log")
public class WifiUpdateLogEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "vendor_device_id", nullable = false)
    private String vendorDeviceId;

    @Column(nullable = false)
    private String slot;

    @Column(name = "previous_ssid")
    private String previousSsid;

    @Column(name = "new_ssid")
    private String newSsid;

    @Column(nullable = false)
    private String status;

    @Column(name = "error_message")
    private String errorMessage;

    @Column(name = "triggered_by", nullable = false)
    private String triggeredBy;

    @Column(nullable = false)
    private Instant timestamp;

    protected WifiUpdateLogEntity() {}

    public WifiUpdateLogEntity(String vendorDeviceId, String slot, String previousSsid, String newSsid,
                                String status, String errorMessage, String triggeredBy, Instant timestamp) {
        this.vendorDeviceId = vendorDeviceId;
        this.slot = slot;
        this.previousSsid = previousSsid;
        this.newSsid = newSsid;
        this.status = status;
        this.errorMessage = errorMessage;
        this.triggeredBy = triggeredBy;
        this.timestamp = timestamp;
    }

    public Long getId() { return id; }
    public String getVendorDeviceId() { return vendorDeviceId; }
    public String getSlot() { return slot; }
    public String getPreviousSsid() { return previousSsid; }
    public String getNewSsid() { return newSsid; }
    public String getStatus() { return status; }
    public String getErrorMessage() { return errorMessage; }
    public String getTriggeredBy() { return triggeredBy; }
    public Instant getTimestamp() { return timestamp; }
}
```

```java
package com.smarthome.persistence;

import com.smarthome.persistence.entity.WifiUpdateLogEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WifiUpdateLogRepository extends JpaRepository<WifiUpdateLogEntity, Long> {}
```

- [ ] **Step 6: Run, confirm pass, commit**

Run: `cd backend && ./gradlew test`

```bash
git add backend/src/main/resources/db/migration/V5__wifi_update_log.sql backend/src/main/java/com/smarthome/domain/WifiUpdateLog.java backend/src/main/java/com/smarthome/persistence/entity/WifiUpdateLogEntity.java backend/src/main/java/com/smarthome/persistence/WifiUpdateLogRepository.java backend/src/test/java/com/smarthome/persistence/WifiUpdateLogRepositoryTest.java
git commit -m "Add WifiUpdateLog audit trail table"
```

---

### Task 13: BulkUpdateJob/BulkUpdateJobItem schema, domain, repositories

**Files:**
- Create: `backend/src/main/resources/db/migration/V6__bulk_update_job.sql`
- Create: `backend/src/main/java/com/smarthome/domain/BulkUpdateJobStatus.java`
- Create: `backend/src/main/java/com/smarthome/domain/BulkUpdateJob.java`
- Create: `backend/src/main/java/com/smarthome/domain/BulkUpdateJobItem.java`
- Create: `backend/src/main/java/com/smarthome/persistence/entity/BulkUpdateJobEntity.java`
- Create: `backend/src/main/java/com/smarthome/persistence/entity/BulkUpdateJobItemEntity.java`
- Create: `backend/src/main/java/com/smarthome/persistence/entity/BulkUpdateJobItemId.java`
- Create: `backend/src/main/java/com/smarthome/persistence/BulkUpdateJobRepository.java`
- Create: `backend/src/main/java/com/smarthome/persistence/BulkUpdateJobItemRepository.java`
- Test: `backend/src/test/java/com/smarthome/persistence/BulkUpdateJobRepositoryTest.java`

**Interfaces:**
- Produces: `BulkUpdateJobRepository`, `BulkUpdateJobItemRepository` (consumed by Task 14).

- [ ] **Step 1: Write the migration**

```sql
-- V6__bulk_update_job.sql
CREATE TABLE bulk_update_job (
    job_id       UUID PRIMARY KEY,
    status       VARCHAR(20) NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ
);

CREATE TABLE bulk_update_job_item (
    job_id            UUID NOT NULL REFERENCES bulk_update_job(job_id),
    vendor_device_id  VARCHAR(255) NOT NULL,
    previous_ssid     VARCHAR(255),
    new_ssid          VARCHAR(255),
    status            VARCHAR(20) NOT NULL,
    error_message     VARCHAR(1000),
    PRIMARY KEY (job_id, vendor_device_id)
);
```

- [ ] **Step 2: Write domain types**

```java
package com.smarthome.domain;

public enum BulkUpdateJobStatus { RUNNING, COMPLETED }
```

```java
package com.smarthome.domain;

import java.time.Instant;

public record BulkUpdateJob(String jobId, BulkUpdateJobStatus status, Instant createdAt, Instant completedAt) {}
```

```java
package com.smarthome.domain;

public record BulkUpdateJobItem(
        String jobId, String vendorDeviceId, String previousSsid, String newSsid, String status, String errorMessage
) {}
```

- [ ] **Step 3: Write the failing repository test**

```java
package com.smarthome.persistence;

import com.smarthome.AbstractIntegrationTest;
import com.smarthome.persistence.entity.BulkUpdateJobEntity;
import com.smarthome.persistence.entity.BulkUpdateJobItemEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class BulkUpdateJobRepositoryTest extends AbstractIntegrationTest {

    @Autowired BulkUpdateJobRepository jobRepository;
    @Autowired BulkUpdateJobItemRepository jobItemRepository;

    @Test
    void savesJobWithItems() {
        String jobId = UUID.randomUUID().toString();
        jobRepository.save(new BulkUpdateJobEntity(jobId, "RUNNING", Instant.now(), null));
        jobItemRepository.save(new BulkUpdateJobItemEntity(jobId, "shelly-1", "OldNet", "LINNET", "PENDING", null));

        assertThat(jobRepository.findById(jobId)).isPresent();
        assertThat(jobItemRepository.findByJobId(jobId)).hasSize(1);
    }
}
```

- [ ] **Step 4: Run, confirm it fails to compile**

Run: `cd backend && ./gradlew test --tests "com.smarthome.persistence.BulkUpdateJobRepositoryTest"`
Expected: FAIL — entities not found.

- [ ] **Step 5: Implement entities and repositories**

```java
package com.smarthome.persistence.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "bulk_update_job")
public class BulkUpdateJobEntity {

    @Id
    @Column(name = "job_id")
    private String jobId;

    @Column(nullable = false)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected BulkUpdateJobEntity() {}

    public BulkUpdateJobEntity(String jobId, String status, Instant createdAt, Instant completedAt) {
        this.jobId = jobId;
        this.status = status;
        this.createdAt = createdAt;
        this.completedAt = completedAt;
    }

    public String getJobId() { return jobId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
}
```

```java
package com.smarthome.persistence.entity;

import java.io.Serializable;
import java.util.Objects;

public class BulkUpdateJobItemId implements Serializable {
    private String jobId;
    private String vendorDeviceId;

    public BulkUpdateJobItemId() {}

    public BulkUpdateJobItemId(String jobId, String vendorDeviceId) {
        this.jobId = jobId;
        this.vendorDeviceId = vendorDeviceId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof BulkUpdateJobItemId that)) return false;
        return Objects.equals(jobId, that.jobId) && Objects.equals(vendorDeviceId, that.vendorDeviceId);
    }

    @Override
    public int hashCode() { return Objects.hash(jobId, vendorDeviceId); }
}
```

```java
package com.smarthome.persistence.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "bulk_update_job_item")
@IdClass(BulkUpdateJobItemId.class)
public class BulkUpdateJobItemEntity {

    @Id
    @Column(name = "job_id")
    private String jobId;

    @Id
    @Column(name = "vendor_device_id")
    private String vendorDeviceId;

    @Column(name = "previous_ssid")
    private String previousSsid;

    @Column(name = "new_ssid")
    private String newSsid;

    @Column(nullable = false)
    private String status;

    @Column(name = "error_message")
    private String errorMessage;

    protected BulkUpdateJobItemEntity() {}

    public BulkUpdateJobItemEntity(String jobId, String vendorDeviceId, String previousSsid, String newSsid,
                                    String status, String errorMessage) {
        this.jobId = jobId;
        this.vendorDeviceId = vendorDeviceId;
        this.previousSsid = previousSsid;
        this.newSsid = newSsid;
        this.status = status;
        this.errorMessage = errorMessage;
    }

    public String getJobId() { return jobId; }
    public String getVendorDeviceId() { return vendorDeviceId; }
    public String getPreviousSsid() { return previousSsid; }
    public String getNewSsid() { return newSsid; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
}
```

```java
package com.smarthome.persistence;

import com.smarthome.persistence.entity.BulkUpdateJobEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BulkUpdateJobRepository extends JpaRepository<BulkUpdateJobEntity, String> {}
```

```java
package com.smarthome.persistence;

import com.smarthome.persistence.entity.BulkUpdateJobItemEntity;
import com.smarthome.persistence.entity.BulkUpdateJobItemId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BulkUpdateJobItemRepository extends JpaRepository<BulkUpdateJobItemEntity, BulkUpdateJobItemId> {
    List<BulkUpdateJobItemEntity> findByJobId(String jobId);
}
```

- [ ] **Step 6: Run, confirm pass, commit**

Run: `cd backend && ./gradlew test`

```bash
git add backend/src/main/resources/db/migration/V6__bulk_update_job.sql backend/src/main/java/com/smarthome/domain/BulkUpdateJobStatus.java backend/src/main/java/com/smarthome/domain/BulkUpdateJob.java backend/src/main/java/com/smarthome/domain/BulkUpdateJobItem.java backend/src/main/java/com/smarthome/persistence/entity/BulkUpdateJobEntity.java backend/src/main/java/com/smarthome/persistence/entity/BulkUpdateJobItemEntity.java backend/src/main/java/com/smarthome/persistence/entity/BulkUpdateJobItemId.java backend/src/main/java/com/smarthome/persistence/BulkUpdateJobRepository.java backend/src/main/java/com/smarthome/persistence/BulkUpdateJobItemRepository.java backend/src/test/java/com/smarthome/persistence/BulkUpdateJobRepositoryTest.java
git commit -m "Add persisted BulkUpdateJob/BulkUpdateJobItem tables"
```

---

### Task 14: BulkWifiUpdateService — async rollout, offline handling, logging

**Files:**
- Create: `backend/src/main/java/com/smarthome/config/AsyncConfig.java`
- Create: `backend/src/main/java/com/smarthome/web/dto/BulkWifiUpdateRequest.java`
- Create: `backend/src/main/java/com/smarthome/web/dto/BulkUpdateReport.java`
- Create: `backend/src/main/java/com/smarthome/service/BulkWifiUpdateService.java`
- Test: `backend/src/test/java/com/smarthome/service/BulkWifiUpdateServiceTest.java`

**Interfaces:**
- Consumes: `DeviceRepository`, `WifiNetworkRepository`, `DeviceWifiAssignmentRepository`, `ShellyWifiCapableGateway`, `WifiUpdateLogRepository`, `BulkUpdateJobRepository`, `BulkUpdateJobItemRepository`.
- Produces: `BulkWifiUpdateService.startBulkUpdate(BulkWifiUpdateRequest, String triggeredBy): String jobId`, `.getReport(String jobId): BulkUpdateReport` (consumed by Task 15's controller).

- [ ] **Step 1: Enable async processing**

```java
package com.smarthome.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

@Configuration
@EnableAsync
public class AsyncConfig {
}
```

- [ ] **Step 2: Write request/response DTOs**

```java
package com.smarthome.web.dto;

import com.smarthome.domain.WifiSlot;

import java.util.List;

public record BulkWifiUpdateRequest(List<String> vendorDeviceIds, Long locationId, Long zoneId,
                                     WifiSlot slot, Long wifiNetworkId) {}
```

```java
package com.smarthome.web.dto;

import java.util.List;

public record BulkUpdateReport(String jobId, String status, List<Item> items) {
    public record Item(String deviceId, String previousSsid, String newSsid, String status, String errorMessage) {}
}
```

- [ ] **Step 3: Write the failing test (synchronous path — async disabled via `@SpringBootTest` property for determinism)**

```java
package com.smarthome.service;

import com.smarthome.AbstractIntegrationTest;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.domain.WifiSlot;
import com.smarthome.gateway.WifiConfig;
import com.smarthome.gateway.WifiStationConfig;
import com.smarthome.gateway.shelly.ShellyCloudGateway;
import com.smarthome.persistence.*;
import com.smarthome.persistence.entity.DeviceEntity;
import com.smarthome.persistence.entity.LocationEntity;
import com.smarthome.persistence.entity.WifiNetworkEntity;
import com.smarthome.web.dto.BulkUpdateReport;
import com.smarthome.web.dto.BulkWifiUpdateRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.*;

class BulkWifiUpdateServiceTest extends AbstractIntegrationTest {

    @Autowired BulkWifiUpdateService bulkWifiUpdateService;
    @Autowired DeviceRepository deviceRepository;
    @Autowired LocationRepository locationRepository;
    @Autowired WifiNetworkRepository wifiNetworkRepository;

    @MockBean ShellyCloudGateway shellyCloudGateway;

    @Test
    void updatesOnlineDeviceAndSkipsOfflineDevice() {
        when(shellyCloudGateway.vendor()).thenReturn(DeviceVendor.SHELLY);
        LocationEntity location = locationRepository.save(new LocationEntity("Maria Enzersdorf"));
        WifiNetworkEntity network = wifiNetworkRepository.save(new WifiNetworkEntity(location.getId(), "LINNET", "correct-pass", true));
        deviceRepository.save(new DeviceEntity("shelly-online", "SHELLY", "Plug 1", location.getId(), null, "PLUS_1PM", true, Instant.now()));
        deviceRepository.save(new DeviceEntity("shelly-offline", "SHELLY", "Plug 2", location.getId(), null, "PLUS_1PM", false, Instant.now()));

        when(shellyCloudGateway.getWifiConfig("shelly-online")).thenReturn(
                new WifiConfig(new WifiStationConfig(true, "OldSsid", null), null));

        String jobId = bulkWifiUpdateService.startBulkUpdate(
                new BulkWifiUpdateRequest(List.of("shelly-online", "shelly-offline"), null, null, WifiSlot.PRIMARY, network.getId()),
                "christian.lintner@icloud.com");

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            BulkUpdateReport report = bulkWifiUpdateService.getReport(jobId);
            assertThat(report.status()).isEqualTo("COMPLETED");
        });

        BulkUpdateReport report = bulkWifiUpdateService.getReport(jobId);
        var online = report.items().stream().filter(i -> i.deviceId().equals("shelly-online")).findFirst().orElseThrow();
        var offline = report.items().stream().filter(i -> i.deviceId().equals("shelly-offline")).findFirst().orElseThrow();

        assertThat(online.status()).isEqualTo("SUCCESS");
        assertThat(online.previousSsid()).isEqualTo("OldSsid");
        assertThat(online.newSsid()).isEqualTo("LINNET");
        assertThat(offline.status()).isEqualTo("SKIPPED_OFFLINE");

        verify(shellyCloudGateway).setWifiConfig(eq("shelly-online"), any());
        verify(shellyCloudGateway, never()).setWifiConfig(eq("shelly-offline"), any());
    }
}
```

Add the `awaitility` test dependency (Task 1's `build.gradle.kts` needs one line added):

```kotlin
// add to dependencies block in backend/build.gradle.kts
    testImplementation("org.awaitility:awaitility:4.2.2")
```

- [ ] **Step 4: Run, confirm it fails to compile**

Run: `cd backend && ./gradlew test --tests "com.smarthome.service.BulkWifiUpdateServiceTest"`
Expected: FAIL — `BulkWifiUpdateService` not found.

- [ ] **Step 5: Implement `BulkWifiUpdateService`**

```java
package com.smarthome.service;

import com.smarthome.domain.WifiSlot;
import com.smarthome.gateway.WifiConfig;
import com.smarthome.gateway.WifiStationConfig;
import com.smarthome.gateway.shelly.ShellyCloudGateway;
import com.smarthome.persistence.*;
import com.smarthome.persistence.entity.*;
import com.smarthome.web.dto.BulkUpdateReport;
import com.smarthome.web.dto.BulkWifiUpdateRequest;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

@Service
public class BulkWifiUpdateService {

    private final DeviceRepository deviceRepository;
    private final WifiNetworkRepository wifiNetworkRepository;
    private final DeviceWifiAssignmentRepository assignmentRepository;
    private final ShellyCloudGateway shellyCloudGateway;
    private final WifiUpdateLogRepository wifiUpdateLogRepository;
    private final BulkUpdateJobRepository jobRepository;
    private final BulkUpdateJobItemRepository jobItemRepository;

    public BulkWifiUpdateService(DeviceRepository deviceRepository, WifiNetworkRepository wifiNetworkRepository,
                                  DeviceWifiAssignmentRepository assignmentRepository, ShellyCloudGateway shellyCloudGateway,
                                  WifiUpdateLogRepository wifiUpdateLogRepository, BulkUpdateJobRepository jobRepository,
                                  BulkUpdateJobItemRepository jobItemRepository) {
        this.deviceRepository = deviceRepository;
        this.wifiNetworkRepository = wifiNetworkRepository;
        this.assignmentRepository = assignmentRepository;
        this.shellyCloudGateway = shellyCloudGateway;
        this.wifiUpdateLogRepository = wifiUpdateLogRepository;
        this.jobRepository = jobRepository;
        this.jobItemRepository = jobItemRepository;
    }

    public String startBulkUpdate(BulkWifiUpdateRequest request, String triggeredBy) {
        String jobId = UUID.randomUUID().toString();
        jobRepository.save(new BulkUpdateJobEntity(jobId, "RUNNING", Instant.now(), null));

        List<DeviceEntity> targetDevices = resolveTargetDevices(request);
        String expectedSsid = wifiNetworkRepository.findById(request.wifiNetworkId())
                .map(WifiNetworkEntity::getSsid)
                .orElseThrow(() -> new NoSuchElementException("WifiNetwork " + request.wifiNetworkId() + " not found"));

        for (DeviceEntity device : targetDevices) {
            jobItemRepository.save(new BulkUpdateJobItemEntity(jobId, device.getVendorDeviceId(), null, expectedSsid, "PENDING", null));
        }

        runRollout(jobId, targetDevices, request.slot(), request.wifiNetworkId(), expectedSsid, triggeredBy);
        return jobId;
    }

    @Async
    void runRollout(String jobId, List<DeviceEntity> devices, WifiSlot slot, Long wifiNetworkId, String newSsid, String triggeredBy) {
        for (DeviceEntity device : devices) {
            processDevice(jobId, device, slot, wifiNetworkId, newSsid, triggeredBy);
        }
        BulkUpdateJobEntity job = jobRepository.findById(jobId).orElseThrow();
        job.setStatus("COMPLETED");
        job.setCompletedAt(Instant.now());
        jobRepository.save(job);
    }

    private void processDevice(String jobId, DeviceEntity device, WifiSlot slot, Long wifiNetworkId, String newSsid, String triggeredBy) {
        BulkUpdateJobItemEntity item = jobItemRepository.findByJobId(jobId).stream()
                .filter(i -> i.getVendorDeviceId().equals(device.getVendorDeviceId()))
                .findFirst().orElseThrow();

        if (!device.isOnline()) {
            item.setStatus("SKIPPED_OFFLINE");
            jobItemRepository.save(item);
            logUpdate(device.getVendorDeviceId(), slot, null, newSsid, "SKIPPED_OFFLINE", null, triggeredBy);
            return;
        }

        try {
            WifiConfig current = shellyCloudGateway.getWifiConfig(device.getVendorDeviceId());
            String previousSsid = slot == WifiSlot.PRIMARY
                    ? (current.primary() == null ? null : current.primary().ssid())
                    : (current.backup() == null ? null : current.backup().ssid());

            WifiStationConfig newStation = new WifiStationConfig(true, newSsid, wifiNetworkRepository.findById(wifiNetworkId).orElseThrow().getPassword());
            WifiConfig newConfig = slot == WifiSlot.PRIMARY
                    ? new WifiConfig(newStation, current.backup())
                    : new WifiConfig(current.primary(), newStation);
            shellyCloudGateway.setWifiConfig(device.getVendorDeviceId(), newConfig);

            item.setPreviousSsid(previousSsid);
            item.setStatus("SUCCESS");
            jobItemRepository.save(item);
            upsertAssignment(device.getVendorDeviceId(), slot, wifiNetworkId);
            logUpdate(device.getVendorDeviceId(), slot, previousSsid, newSsid, "SUCCESS", null, triggeredBy);
        } catch (Exception e) {
            item.setStatus("FAILED");
            item.setErrorMessage(e.getMessage());
            jobItemRepository.save(item);
            logUpdate(device.getVendorDeviceId(), slot, null, newSsid, "FAILED", e.getMessage(), triggeredBy);
        }
    }

    private void upsertAssignment(String vendorDeviceId, WifiSlot slot, Long wifiNetworkId) {
        DeviceWifiAssignmentEntity assignment = assignmentRepository
                .findByVendorDeviceId(vendorDeviceId).stream()
                .filter(a -> a.getSlot().equals(slot.name()))
                .findFirst()
                .orElse(new DeviceWifiAssignmentEntity(vendorDeviceId, slot.name(), null, true, "PENDING", null));
        assignment.setWifiNetworkId(wifiNetworkId);
        assignment.setEnabled(true);
        assignment.setSyncStatus("IN_SYNC");
        assignment.setLastSyncedAt(Instant.now());
        assignmentRepository.save(assignment);
    }

    private void logUpdate(String vendorDeviceId, WifiSlot slot, String previousSsid, String newSsid,
                            String status, String errorMessage, String triggeredBy) {
        wifiUpdateLogRepository.save(new WifiUpdateLogEntity(
                vendorDeviceId, slot.name(), previousSsid, newSsid, status, errorMessage, triggeredBy, Instant.now()));
    }

    private List<DeviceEntity> resolveTargetDevices(BulkWifiUpdateRequest request) {
        if (request.vendorDeviceIds() != null && !request.vendorDeviceIds().isEmpty()) {
            return deviceRepository.findAllById(request.vendorDeviceIds());
        }
        return deviceRepository.findByFilters(request.locationId(), request.zoneId(), "SHELLY");
    }

    public BulkUpdateReport getReport(String jobId) {
        BulkUpdateJobEntity job = jobRepository.findById(jobId)
                .orElseThrow(() -> new NoSuchElementException("Job " + jobId + " not found"));
        List<BulkUpdateReport.Item> items = jobItemRepository.findByJobId(jobId).stream()
                .map(i -> new BulkUpdateReport.Item(i.getVendorDeviceId(), i.getPreviousSsid(), i.getNewSsid(), i.getStatus(), i.getErrorMessage()))
                .toList();
        return new BulkUpdateReport(jobId, job.getStatus(), items);
    }
}
```

- [ ] **Step 6: Run, confirm pass**

Run: `cd backend && ./gradlew test --tests "com.smarthome.service.BulkWifiUpdateServiceTest"`
Expected: PASS.

- [ ] **Step 7: Run full suite, commit**

Run: `cd backend && ./gradlew test`

```bash
git add backend/build.gradle.kts backend/src/main/java/com/smarthome/config/AsyncConfig.java backend/src/main/java/com/smarthome/web/dto/BulkWifiUpdateRequest.java backend/src/main/java/com/smarthome/web/dto/BulkUpdateReport.java backend/src/main/java/com/smarthome/service/BulkWifiUpdateService.java backend/src/test/java/com/smarthome/service/BulkWifiUpdateServiceTest.java
git commit -m "Add async bulk WLAN rollout with offline handling and audit logging"
```

---

### Task 15: Bulk-update REST endpoints + full SmartHomeApi coverage pass

**Files:**
- Create: `backend/src/main/java/com/smarthome/web/BulkWifiUpdateController.java`
- Test: `backend/src/test/java/com/smarthome/web/BulkWifiUpdateControllerTest.java`

**Interfaces:**
- Consumes: `BulkWifiUpdateService` (Task 14).

- [ ] **Step 1: Write the failing controller test**

```java
package com.smarthome.web;

import com.smarthome.domain.WifiSlot;
import com.smarthome.service.BulkWifiUpdateService;
import com.smarthome.web.dto.BulkUpdateReport;
import com.smarthome.web.dto.BulkWifiUpdateRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(BulkWifiUpdateController.class)
class BulkWifiUpdateControllerTest {

    @Autowired MockMvc mockMvc;
    @MockBean BulkWifiUpdateService bulkWifiUpdateService;

    @Test
    void postStartsJobAndReturnsJobId() throws Exception {
        when(bulkWifiUpdateService.startBulkUpdate(any(), anyString())).thenReturn("job-123");
        when(bulkWifiUpdateService.getReport("job-123")).thenReturn(new BulkUpdateReport("job-123", "RUNNING", List.of()));

        mockMvc.perform(post("/api/v1/devices/wifi/bulk-update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"vendorDeviceIds":["shelly-1"],"slot":"PRIMARY","wifiNetworkId":1}
                            """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobId").value("job-123"));
    }

    @Test
    void getReturnsJobStatus() throws Exception {
        when(bulkWifiUpdateService.getReport("job-123"))
                .thenReturn(new BulkUpdateReport("job-123", "COMPLETED", List.of()));

        mockMvc.perform(get("/api/v1/devices/wifi/bulk-update/job-123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }
}
```

- [ ] **Step 2: Run, confirm it fails to compile**

Run: `cd backend && ./gradlew test --tests "com.smarthome.web.BulkWifiUpdateControllerTest"`
Expected: FAIL — `BulkWifiUpdateController` not found.

- [ ] **Step 3: Implement the controller**

```java
package com.smarthome.web;

import com.smarthome.service.BulkWifiUpdateService;
import com.smarthome.web.dto.BulkUpdateReport;
import com.smarthome.web.dto.BulkWifiUpdateRequest;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class BulkWifiUpdateController {

    private final BulkWifiUpdateService bulkWifiUpdateService;

    public BulkWifiUpdateController(BulkWifiUpdateService bulkWifiUpdateService) {
        this.bulkWifiUpdateService = bulkWifiUpdateService;
    }

    @PostMapping("/devices/wifi/bulk-update")
    public BulkUpdateReport bulkUpdateWifi(@RequestBody BulkWifiUpdateRequest request) {
        String jobId = bulkWifiUpdateService.startBulkUpdate(request, "api-user");
        return bulkWifiUpdateService.getReport(jobId);
    }

    @GetMapping("/devices/wifi/bulk-update/{jobId}")
    public BulkUpdateReport getBulkUpdateStatus(@PathVariable String jobId) {
        return bulkWifiUpdateService.getReport(jobId);
    }
}
```

- [ ] **Step 4: Run, confirm pass**

Run: `cd backend && ./gradlew test --tests "com.smarthome.web.BulkWifiUpdateControllerTest"`
Expected: PASS.

- [ ] **Step 5: SmartHomeApi coverage pass**

Cross-check every endpoint in the spec's `SmartHomeApi` interface against implemented controllers:

| Endpoint | Controller |
|---|---|
| `GET /locations` | `LocationController` (Task 3) |
| `GET /locations/{id}/zones` | `LocationController` (Task 3) |
| `GET /locations/{id}/wifi-networks` | `WifiNetworkController` (Task 4) |
| `POST /locations/{id}/wifi-networks` | `WifiNetworkController` (Task 4) |
| `PUT /wifi-networks/{id}` | `WifiNetworkController` (Task 4) |
| `GET /devices` | `DeviceController` (Task 5) |
| `GET /devices/{id}/wifi` | `DeviceWifiController` (Task 9) |
| `POST /devices/wifi/bulk-update` | `BulkWifiUpdateController` (this task) |
| `GET /devices/wifi/bulk-update/{jobId}` | `BulkWifiUpdateController` (this task) |
| `POST /sync/{vendor}` | `SyncController` (Task 10) |

All ten endpoints are covered — no gaps.

- [ ] **Step 6: Run full suite, commit**

Run: `cd backend && ./gradlew test`

```bash
git add backend/src/main/java/com/smarthome/web/BulkWifiUpdateController.java backend/src/test/java/com/smarthome/web/BulkWifiUpdateControllerTest.java
git commit -m "Add bulk WLAN update REST endpoints, completing SmartHomeApi surface"
```

---

### Task 16: Dockerfile + deployment env var documentation

**Files:**
- Create: `backend/Dockerfile`
- Create: `backend/.dockerignore`
- Create: `backend/README.md`

**Interfaces:**
- None — deployment packaging only. Wiring into the `wordpress-appartment-morgensonne` podman-compose stack (as `smarthome`/`smarthomedb` containers) is an explicit follow-up, out of scope here.

- [ ] **Step 1: Write the Dockerfile**

```dockerfile
# backend/Dockerfile
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /app
COPY gradlew .
COPY gradle gradle
COPY build.gradle.kts settings.gradle.kts ./
COPY src src
RUN ./gradlew bootJar --no-daemon

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /app/build/libs/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
```

```
# backend/.dockerignore
build/
.gradle/
```

- [ ] **Step 2: Document required env vars**

```markdown
# backend/README.md

## Running

Build: `./gradlew bootJar`
Run: `java -jar build/libs/smart-home-backend-0.0.1-SNAPSHOT.jar`
Docker: `docker build -t smarthome-backend .`

## Required environment variables

| Variable | Description | Default |
|---|---|---|
| `DB_URL` | JDBC URL of the PostgreSQL database | `jdbc:postgresql://localhost:5432/smarthome` |
| `DB_USERNAME` | Database user | `smarthome` |
| `DB_PASSWORD` | Database password | `smarthome` |
| `SHELLY_SERVER_URI` | Shelly Cloud API base URL for the account's data center | none — must be set |
| `SHELLY_AUTH_KEY` | Shelly Cloud API auth key | none — must be set |
| `SYNC_INTERVAL_MS` | Device/zone/WLAN sync interval in milliseconds | `300000` (5 min) |

## Deployment (follow-up, out of scope for this issue)

This app is intended to run as a `smarthome` container alongside a `smarthomedb`
Postgres container in the existing `wordpress-appartment-morgensonne`
podman-compose stack (analogous to the `booking`/`bookingdb` pair already
running there). That wiring — the compose service definitions, network,
volumes, and secrets — happens in that stack's own repo, not here.
```

- [ ] **Step 3: Build the image locally to confirm the Dockerfile works**

Run: `cd backend && docker build -t smarthome-backend .`
Expected: image builds successfully (no test execution required — this is a packaging check, not app logic).

- [ ] **Step 4: Commit**

```bash
git add backend/Dockerfile backend/.dockerignore backend/README.md
git commit -m "Add Dockerfile and deployment env var documentation"
```

---

## Plan self-review notes

- **Spec coverage:** all data model entities, both gateway interfaces, the scheduled sync job (device/zone + WLAN status), WifiNetwork CRUD (including same-SSID-different-location case), the bulk update endpoint with slot selection and device/location/zone filtering, `WifiUpdateLog`, offline-device handling, the manual sync trigger, and vendor-neutral `/devices` are each covered by a task above. Job persistence (this plan's addendum) is Tasks 13–14.
- **Known scope note carried into the plan:** the Zone→Location resolution gap (see Global Constraints) is a genuine hole in the spec, resolved here via nullable `locationId` rather than left as a TODO — flagged to the user in the design doc addendum already approved.
- **Type consistency:** `WifiStationConfig(boolean, String, String)` (Task 6) is used identically in Tasks 7, 8, and 14. `DeviceGateway`/`ShellyWifiCapableGateway` signatures (Task 6) match their implementation in Tasks 7–8 and their consumers in Tasks 10, 11, 14.
