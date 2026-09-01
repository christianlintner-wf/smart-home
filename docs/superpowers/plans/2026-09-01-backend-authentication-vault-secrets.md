# Backend-Authentifizierung & Vault-Secrets Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Secure all `/api/v1/**` endpoints with HTTP Basic Auth, derive the bulk-WLAN-update audit trail (`triggeredBy`) from the real authenticated user, and move all backend secrets (DB password, Shelly Cloud auth key, new API credentials) from plaintext env-var defaults to HashiCorp Vault.

**Architecture:** Spring Security adds a single stateless `SecurityFilterChain` requiring HTTP Basic Auth on every request, backed by one `InMemoryUserDetailsManager` user. Spring Cloud Vault (`spring.config.import=vault://`) loads secrets from Vault's `secret/smarthome` KV path directly into the Spring `Environment` at startup, using property names that exactly match the existing Spring property paths (`spring.datasource.password`, `shelly.cloud.auth-key`, `api.username`, `api.password`) so no extra indirection/placeholders are needed in `application.yml`.

**Tech Stack:** Spring Boot 3.3.4, Spring Security 6.x, Spring Cloud Vault Config (`spring-cloud-dependencies:2023.0.3` BOM — the release train matching Boot 3.3.x), Gradle Kotlin DSL, Java 21.

**Spec:** `docs/superpowers/specs/2026-09-01-backend-authentication-vault-secrets-design.md`

## Global Constraints

- Fail-fast on startup if Vault is unreachable or a required secret key is missing — do **not** prefix `spring.config.import` with `optional:vault://`.
- Tests must never contact a real Vault instance — `spring.cloud.vault.config.enabled=false` in the test-only config, with fixed dummy credentials.
- Single trusted user, no role/authority differentiation (`authorizeHttpRequests` only checks `authenticated()`, not roles).
- **This sandbox has no Docker installed**, so Testcontainers-based tests (`AbstractIntegrationTest` and its subclasses: `SmartHomeApplicationTests`, `BulkUpdateJobRepositoryTest`, `FlywayMigrationTest`, `WifiUpdateLogRepositoryTest`, and the `@SpringBootTest`-based service tests that extend it) cannot be run here and already fail in this environment before this plan's changes (verified: `DockerClientProviderStrategy` init error). Every task in this plan verifies via `@WebMvcTest` slices, unit tests, and `compileJava`/`compileTestJava`, none of which need Docker. The final task calls this out explicitly — a human (or an agent in an environment with Docker) must run the full `./gradlew test` suite before merging to confirm the Testcontainers-based tests still pass.
- Existing behavior/property names to preserve exactly: `DB_URL`, `DB_USERNAME`, `SHELLY_SERVER_URI`, `SYNC_INTERVAL_MS`, `BULK_UPDATE_DELAY_MS` stay env-var-configured (unchanged, not secrets).

---

### Task 1: Add Spring Security and Vault dependencies

**Files:**
- Modify: `backend/build.gradle.kts`

**Interfaces:**
- Produces: `spring-boot-starter-security`, `spring-security-test`, and `spring-cloud-starter-vault-config` become available on the compile/test classpath for later tasks.

- [ ] **Step 1: Add the Spring Cloud BOM and the new dependencies**

Edit `backend/build.gradle.kts`. Add a `springCloudVersion` extra property right after the `version` line, add the two new `implementation`/`testImplementation` dependencies, and add a `dependencyManagement` block importing the BOM:

```kotlin
plugins {
    java
    id("org.springframework.boot") version "3.3.4"
    id("io.spring.dependency-management") version "1.1.6"
}

group = "com.smarthome"
version = "0.0.1-SNAPSHOT"

extra["springCloudVersion"] = "2023.0.3"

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
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.cloud:spring-cloud-starter-vault-config")
    implementation("org.flywaydb:flyway-core")
    implementation("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.security:spring-security-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:junit-jupiter")
    testImplementation("org.testcontainers:postgresql")
    testImplementation("org.awaitility:awaitility:4.2.2")
}

dependencyManagement {
    imports {
        mavenBom("org.springframework.cloud:spring-cloud-dependencies:${property("springCloudVersion")}")
    }
}

tasks.withType<Test> {
    useJUnitPlatform()
}
```

- [ ] **Step 2: Verify dependency resolution and that the existing code still compiles**

Run: `cd backend && ./gradlew compileJava compileTestJava --console=plain`
Expected: `BUILD SUCCESSFUL` (no code references the new dependencies yet, so this only proves the versions resolve and nothing existing broke).

- [ ] **Step 3: Commit**

```bash
cd backend
git add build.gradle.kts
git commit -m "Add Spring Security and Vault config dependencies"
```

---

### Task 2: Wire up Vault-backed configuration, with a Vault-free test profile

**Files:**
- Modify: `backend/src/main/resources/application.yml`
- Create: `backend/src/test/resources/application.yml`
- Test: run existing `LocationControllerTest` (no Docker needed) as the verification signal

**Interfaces:**
- Produces: at runtime, the properties `spring.datasource.password`, `shelly.cloud.auth-key`, `api.username`, `api.password` are populated exclusively from Vault (`secret/smarthome`), with no plaintext default anywhere in `application.yml`. In tests, the same four properties are populated with fixed dummy values from `src/test/resources/application.yml`, and Vault is never contacted.

- [ ] **Step 1: Update the main `application.yml`**

Replace `backend/src/main/resources/application.yml` with:

```yaml
spring:
  application:
    name: smart-home-backend
  config:
    import: "vault://"
  cloud:
    vault:
      uri: ${VAULT_URI}
      authentication: TOKEN
      token: ${VAULT_TOKEN}
      ssl:
        verify: ${VAULT_VERIFY_SSL:true}
      kv:
        enabled: true
        backend: secret
        default-context: smarthome
  datasource:
    url: ${DB_URL:jdbc:postgresql://localhost:5432/smarthome}
    username: ${DB_USERNAME:smarthome}
  jpa:
    hibernate:
      ddl-auto: validate
    open-in-view: false
  flyway:
    enabled: true

shelly:
  cloud:
    server-uri: ${SHELLY_SERVER_URI:https://shelly-api.example.com}
    devices-status-path: /device/all_status
    rpc-path: /device/rpc

smarthome:
  sync:
    interval-ms: ${SYNC_INTERVAL_MS:300000}
  bulk-update:
    delay-ms: ${BULK_UPDATE_DELAY_MS:200}
```

Note what's gone versus before: the `spring.datasource.password` line and the `shelly.cloud.auth-key` line no longer appear at all. Both are now supplied exclusively by Vault, under property names that match exactly (`spring.datasource.password`, `shelly.cloud.auth-key`), so Spring's normal environment property resolution picks them up with no `${...}` placeholder needed. The new `api.username`/`api.password` properties (consumed in Task 3) are likewise not declared here — Vault-only.

- [ ] **Step 2: Create the test-only `application.yml`**

Create `backend/src/test/resources/application.yml`:

```yaml
spring:
  cloud:
    vault:
      config:
        enabled: false
  datasource:
    username: test
    password: test
  jpa:
    hibernate:
      ddl-auto: validate
    open-in-view: false
  flyway:
    enabled: true

shelly:
  cloud:
    server-uri: https://shelly-api.example.com
    auth-key: test-shelly-key
    devices-status-path: /device/all_status
    rpc-path: /device/rpc

smarthome:
  sync:
    interval-ms: 300000
  bulk-update:
    delay-ms: 200

api:
  username: test-user
  password: test-pass
```

This file fully self-contains every property the app needs to start in tests (it does not rely on merging with `src/main/resources/application.yml` — Gradle's test classpath may or may not shadow the main one depending on classpath ordering, so this file is written to work either way). `spring.cloud.vault.config.enabled=false` and the absence of `spring.config.import: "vault://"` here together guarantee no test ever contacts a real Vault instance.

- [ ] **Step 3: Verify a Docker-free test still passes with the new config**

Run: `cd backend && ./gradlew test --tests "com.smarthome.web.LocationControllerTest" --console=plain`
Expected: `BUILD SUCCESSFUL`, 1 test passed. This is a `@WebMvcTest` slice — it doesn't touch the datasource but it does load the `Environment`/config-data phase, so a pass here proves both YAML files are valid and that no Vault network call happens during tests.

- [ ] **Step 4: Commit**

```bash
cd backend
git add src/main/resources/application.yml src/test/resources/application.yml
git commit -m "Load DB/Shelly secrets from Vault, add Vault-free test config"
```

---

### Task 3: Require HTTP Basic Auth on every endpoint

**Files:**
- Create: `backend/src/main/java/com/smarthome/config/SecurityConfig.java`
- Modify: `backend/src/test/java/com/smarthome/web/LocationControllerTest.java`
- Modify: `backend/src/test/java/com/smarthome/web/BulkWifiUpdateControllerTest.java`

**Interfaces:**
- Consumes: properties `api.username` (String), `api.password` (String) — from Task 2's Vault wiring (real deployments) / test `application.yml` (tests, values `test-user`/`test-pass`).
- Produces: a `SecurityFilterChain` bean that rejects any unauthenticated request with `401`, and accepts HTTP Basic credentials matching `api.username`/`api.password`. Later `@WebMvcTest` classes must add `.with(httpBasic("test-user", "test-pass"))` to every request they perform.

- [ ] **Step 1: Write a failing test proving unauthenticated requests are rejected**

Add this test to `backend/src/test/java/com/smarthome/web/LocationControllerTest.java` (keep the existing `getLocationsReturnsJsonArray` test as-is for now):

```java
    @Test
    void getLocationsWithoutAuthReturnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/locations"))
                .andExpect(status().isUnauthorized());
    }
```

- [ ] **Step 2: Run the test to verify it currently fails**

Run: `cd backend && ./gradlew test --tests "com.smarthome.web.LocationControllerTest" --console=plain`
Expected: `getLocationsWithoutAuthReturnsUnauthorized` FAILS (actual status is `200`, no security exists yet). `getLocationsReturnsJsonArray` still passes.

- [ ] **Step 3: Implement `SecurityConfig`**

Create `backend/src/main/java/com/smarthome/config/SecurityConfig.java`:

```java
package com.smarthome.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public UserDetailsService userDetailsService(
            @Value("${api.username}") String apiUsername,
            @Value("${api.password}") String apiPassword,
            PasswordEncoder passwordEncoder) {
        return new InMemoryUserDetailsManager(
                User.withUsername(apiUsername)
                        .password(passwordEncoder.encode(apiPassword))
                        .roles("API")
                        .build());
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .httpBasic(Customizer.withDefaults());
        return http.build();
    }
}
```

All three beans live in one `@Configuration` class deliberately: `@WebMvcTest` includes an entire user `@Configuration` class in its slice context when that class declares a `SecurityFilterChain` bean, so keeping `userDetailsService`/`passwordEncoder` in the same file guarantees they're picked up too — a separate file risks the slice falling back to Spring Boot's autogenerated random-password default user.

(Correction, found during implementation: this claim is inaccurate — `@WebMvcTest` slices exclude arbitrary user `@Configuration` classes entirely, regardless of what beans they declare. Co-locating the beans in `SecurityConfig` did not make `@WebMvcTest` pick them up; an explicit `@Import(SecurityConfig.class)` was required on the test classes to fix it.)

- [ ] **Step 4: Run the test again to verify the new test passes (and see the old one break)**

Run: `cd backend && ./gradlew test --tests "com.smarthome.web.LocationControllerTest" --console=plain`
Expected: `getLocationsWithoutAuthReturnsUnauthorized` PASSES. `getLocationsReturnsJsonArray` now FAILS with `401` instead of `200` (it sends no credentials).

- [ ] **Step 5: Fix the now-broken existing test by adding Basic Auth credentials**

Edit `backend/src/test/java/com/smarthome/web/LocationControllerTest.java`. Add the import:

```java
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
```

Update `getLocationsReturnsJsonArray`:

```java
    @Test
    void getLocationsReturnsJsonArray() throws Exception {
        when(locationService.listLocations()).thenReturn(List.of(new Location(1L, "Maria Enzersdorf")));

        mockMvc.perform(get("/api/v1/locations").with(httpBasic("test-user", "test-pass")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].name").value("Maria Enzersdorf"));
    }
```

- [ ] **Step 6: Apply the same fix to `BulkWifiUpdateControllerTest`**

Edit `backend/src/test/java/com/smarthome/web/BulkWifiUpdateControllerTest.java`. Add the import:

```java
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
```

Update both existing tests to add `.with(httpBasic("test-user", "test-pass"))`:

```java
    @Test
    void postStartsJobAndReturnsJobId() throws Exception {
        when(bulkWifiUpdateService.startBulkUpdate(any(), anyString())).thenReturn("job-123");
        when(bulkWifiUpdateService.getReport("job-123")).thenReturn(new BulkUpdateReport("job-123", "RUNNING", List.of()));

        mockMvc.perform(post("/api/v1/devices/wifi/bulk-update")
                        .with(httpBasic("test-user", "test-pass"))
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

        mockMvc.perform(get("/api/v1/devices/wifi/bulk-update/job-123").with(httpBasic("test-user", "test-pass")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }
```

- [ ] **Step 7: Run both test classes to verify everything passes**

Run: `cd backend && ./gradlew test --tests "com.smarthome.web.LocationControllerTest" --tests "com.smarthome.web.BulkWifiUpdateControllerTest" --console=plain`
Expected: `BUILD SUCCESSFUL`, all 4 tests pass.

- [ ] **Step 8: Commit**

```bash
cd backend
git add src/main/java/com/smarthome/config/SecurityConfig.java src/test/java/com/smarthome/web/LocationControllerTest.java src/test/java/com/smarthome/web/BulkWifiUpdateControllerTest.java
git commit -m "Require HTTP Basic Auth on all endpoints"
```

---

### Task 4: Derive `triggeredBy` from the authenticated user

**Files:**
- Modify: `backend/src/main/java/com/smarthome/web/BulkWifiUpdateController.java`
- Modify: `backend/src/test/java/com/smarthome/web/BulkWifiUpdateControllerTest.java`

**Interfaces:**
- Consumes: `BulkWifiUpdateService.startBulkUpdate(BulkWifiUpdateRequest request, String triggeredBy)` (unchanged signature, from `backend/src/main/java/com/smarthome/service/BulkWifiUpdateService.java:33`).
- Produces: `bulkUpdateWifi` now passes the authenticated principal's username instead of the literal string `"api-user"`.

- [ ] **Step 1: Write a failing test asserting the real username is passed through**

Add this test to `backend/src/test/java/com/smarthome/web/BulkWifiUpdateControllerTest.java` (add `import static org.mockito.Mockito.verify;` and `import static org.mockito.ArgumentMatchers.eq;` alongside the existing static imports):

```java
    @Test
    void postUsesAuthenticatedUserAsTriggeredBy() throws Exception {
        when(bulkWifiUpdateService.startBulkUpdate(any(), anyString())).thenReturn("job-123");
        when(bulkWifiUpdateService.getReport("job-123")).thenReturn(new BulkUpdateReport("job-123", "RUNNING", List.of()));

        mockMvc.perform(post("/api/v1/devices/wifi/bulk-update")
                        .with(httpBasic("test-user", "test-pass"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"vendorDeviceIds":["shelly-1"],"slot":"PRIMARY","wifiNetworkId":1}
                            """))
                .andExpect(status().isOk());

        verify(bulkWifiUpdateService).startBulkUpdate(any(), eq("test-user"));
    }
```

- [ ] **Step 2: Run the test to verify it currently fails**

Run: `cd backend && ./gradlew test --tests "com.smarthome.web.BulkWifiUpdateControllerTest" --console=plain`
Expected: `postUsesAuthenticatedUserAsTriggeredBy` FAILS — `startBulkUpdate` was called with `"api-user"`, not `"test-user"`.

- [ ] **Step 3: Update `BulkWifiUpdateController` to use the authenticated principal**

Edit `backend/src/main/java/com/smarthome/web/BulkWifiUpdateController.java`:

```java
package com.smarthome.web;

import com.smarthome.service.BulkWifiUpdateService;
import com.smarthome.web.dto.BulkUpdateReport;
import com.smarthome.web.dto.BulkWifiUpdateRequest;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class BulkWifiUpdateController {

    private final BulkWifiUpdateService bulkWifiUpdateService;

    public BulkWifiUpdateController(BulkWifiUpdateService bulkWifiUpdateService) {
        this.bulkWifiUpdateService = bulkWifiUpdateService;
    }

    @PostMapping("/devices/wifi/bulk-update")
    public BulkUpdateReport bulkUpdateWifi(@RequestBody BulkWifiUpdateRequest request, Authentication authentication) {
        String jobId = bulkWifiUpdateService.startBulkUpdate(request, authentication.getName());
        return bulkWifiUpdateService.getReport(jobId);
    }

    @GetMapping("/devices/wifi/bulk-update/{jobId}")
    public BulkUpdateReport getBulkUpdateStatus(@PathVariable String jobId) {
        return bulkWifiUpdateService.getReport(jobId);
    }
}
```

- [ ] **Step 4: Run the test again to verify it passes**

Run: `cd backend && ./gradlew test --tests "com.smarthome.web.BulkWifiUpdateControllerTest" --console=plain`
Expected: `BUILD SUCCESSFUL`, all 3 tests in this class pass.

- [ ] **Step 5: Commit**

```bash
cd backend
git add src/main/java/com/smarthome/web/BulkWifiUpdateController.java src/test/java/com/smarthome/web/BulkWifiUpdateControllerTest.java
git commit -m "Derive bulk-update triggeredBy from the authenticated user"
```

---

### Task 5: Update deployment documentation

**Files:**
- Modify: `backend/README.md`

**Interfaces:** none (documentation-only).

- [ ] **Step 1: Rewrite the environment variables section**

Edit `backend/README.md`. Replace the "Required environment variables" section:

```markdown
## Required environment variables

| Variable | Description | Default |
|---|---|---|
| `DB_URL` | JDBC URL of the PostgreSQL database | `jdbc:postgresql://localhost:5432/smarthome` |
| `DB_USERNAME` | Database user | `smarthome` |
| `SHELLY_SERVER_URI` | Shelly Cloud API base URL for the account's data center | none — must be set |
| `SYNC_INTERVAL_MS` | Device/zone/WLAN sync interval in milliseconds | `300000` (5 min) |
| `VAULT_URI` | Address of the Vault instance | none — must be set |
| `VAULT_TOKEN` | Vault token used for authentication | none — must be set |
| `VAULT_VERIFY_SSL` | Whether to verify Vault's TLS certificate | `true` |

## Secrets in Vault

The following secrets are read from Vault's `secret/smarthome` KV path at
startup and are **not** configurable via environment variable. The app
fails to start if any are missing:

| Vault key | Used for |
|---|---|
| `spring.datasource.password` | PostgreSQL password |
| `shelly.cloud.auth-key` | Shelly Cloud API auth key |
| `api.username` | HTTP Basic Auth username for `/api/v1/**` |
| `api.password` | HTTP Basic Auth password for `/api/v1/**` |
```

Keep the rest of the file (`## Running`, `## Deployment (follow-up...)`) unchanged.

- [ ] **Step 2: Review the diff**

Run: `cd backend && git diff README.md`
Expected: only the "Required environment variables" section changed plus the new "Secrets in Vault" section added; nothing else touched.

- [ ] **Step 3: Commit**

```bash
cd backend
git add README.md
git commit -m "Document Vault-backed secrets and new required env vars"
```

---

### Task 6: Full-suite verification note (manual, requires Docker)

**Files:** none.

**Interfaces:** none.

- [ ] **Step 1: Run the complete test suite in an environment with Docker available**

This plan's tasks were verified in a sandbox without Docker, using only `@WebMvcTest` slices and `compileJava`/`compileTestJava`. Before merging, run the full suite where Docker is available:

Run: `cd backend && ./gradlew test --console=plain`
Expected: `BUILD SUCCESSFUL`, all tests pass — including the Testcontainers-based `SmartHomeApplicationTests`, `BulkUpdateJobRepositoryTest`, `FlywayMigrationTest`, `WifiUpdateLogRepositoryTest`, and the `@SpringBootTest`-based service tests, confirming the full application context (not just the web slices) starts correctly with the new security and Vault-free test configuration.

If any of those fail in a way unrelated to Docker availability, treat it as a real regression from this plan's changes and fix before merging.
