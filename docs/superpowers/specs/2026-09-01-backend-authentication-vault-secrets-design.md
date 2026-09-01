# Backend-Authentifizierung & Vault-Secrets-Verwaltung – Design

**Datum:** 2026-09-01
**Status:** Approved für Implementierungsplanung (Issue #2)

## Kontext & Ziel

Das in Issue #1 implementierte Backend (`docs/superpowers/plans/2026-08-31-device-inventory-shelly-wifi.md`)
hat aktuell keinerlei Authentifizierung. Im finalen Review des Issue-1-Branches
wurde das als Sicherheitslücke identifiziert:

- `GET /api/v1/locations/{locationId}/wifi-networks` liefert `WifiNetwork`-
  Objekte inkl. Klartext-`password` an jeden unauthentifizierten Aufrufer.
- `POST /api/v1/devices/wifi/bulk-update` kann von jedem ausgelöst werden und
  schreibt WLAN-Zugangsdaten auf reale Shelly-Geräte – nicht rückgängig
  machbar.
- `BulkWifiUpdateController` setzt `triggeredBy` hart auf `"api-user"`, es
  gibt keinen echten Nutzerkontext fürs Audit-Log (`WifiUpdateLog.triggeredBy`).

Zusätzlich zur reinen API-Absicherung soll im Zuge dieses Issues die gesamte
Secrets-Verwaltung des Backends (aktuell Klartext-Defaults/Env-Vars in
`application.yml`) auf HashiCorp Vault umgestellt werden – analog zum
bestehenden Muster der `bookingapp` im selben Deployment (`podman-compose`-
Stack `wordpress-appartment-morgensonne`), die ebenfalls Token-Auth gegen eine
bereits laufende Vault-Instanz nutzt (`vault.appartement-morgensonne.cloud`).

Dieses Issue blockiert keinen produktiven Testbetrieb im lokalen Netz, sollte
aber vor jeder Exposition außerhalb eines vertrauenswürdigen Netzwerks
behoben sein.

## Architektur

Zwei orthogonale, aber im gleichen Schnitt umgesetzte Änderungen:

1. **API-Absicherung via Spring Security (HTTP Basic Auth).** Ein einzelner
   vertrauenswürdiger Nutzer reicht für ein privates Home-Backend – keine
   Rollen-/Berechtigungsdifferenzierung. Alle `/api/v1/**`-Pfade (und der
   Rest der App, da kein öffentlicher Health-Endpoint im Einsatz ist)
   verlangen Basic Auth. Session-Policy: stateless. CSRF: deaktiviert (reine
   API, keine Browser-/Cookie-Clients).
2. **Secrets-Verwaltung via Vault.** Alle bestehenden Secrets (`DB_PASSWORD`,
   `SHELLY_AUTH_KEY`) sowie die neuen Basic-Auth-Credentials werden aus Vault
   geladen statt aus Env-Var-Defaults in `application.yml`. Vault-Zugriff
   selbst (Adresse, Token) bleibt weiterhin über Env-Vars konfiguriert – das
   ist der einzige verbleibende Secret-Eintrittspunkt von außen.

Beide Änderungen sind unabhängig voneinander testbar, werden aber in einem
Zug umgesetzt, da die neuen Basic-Auth-Credentials von Anfang an aus Vault
kommen sollen (kein Zwischenschritt mit Klartext-Credentials).

## Komponenten

### Abhängigkeiten (`build.gradle.kts`)

- `org.springframework.boot:spring-boot-starter-security`
- `org.springframework.cloud:spring-cloud-starter-vault-config`
- Import der `spring-cloud-dependencies`-BOM (passend zur Spring-Boot-Version
  3.3.4) im `dependencyManagement`-Block, da Spring Boot selbst keine
  Cloud-BOM mitbringt.

### Vault-Konfiguration (`application.yml`)

```yaml
spring:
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
```

Vault füllt die Spring-Environment vor der Auflösung aller `${...}`-
Platzhalter. Bestehende Properties (`spring.datasource.password`,
`shelly.cloud.auth-key`, …) bleiben strukturell unverändert – nur ohne
Klartext-Default mehr, da der Wert jetzt zwingend aus Vault kommt. Neue
Properties `api.username` / `api.password` für die Basic-Auth-Credentials.

Erwartete Keys unter `secret/smarthome` (KV-Engine, Version wird von Spring
Cloud Vault automatisch erkannt):

| Key | Ersetzt |
|---|---|
| `spring.datasource.password` | bisheriger `DB_PASSWORD`-Default |
| `shelly.cloud.auth-key` | bisheriger `SHELLY_AUTH_KEY`-Default |
| `api.username` | neu |
| `api.password` | neu |

`DB_URL`, `DB_USERNAME`, `SHELLY_SERVER_URI`, `SYNC_INTERVAL_MS`,
`BULK_UPDATE_DELAY_MS` bleiben unverändert Env-Var-konfiguriert (keine
Secrets).

### `SecurityConfig` (`com.smarthome.config`)

Neue `@Configuration`-Klasse: `SecurityFilterChain`-Bean mit stateless
Session-Management, CSRF aus, `authorizeHttpRequests` verlangt Authentifizierung
für alle Requests, HTTP Basic aktiviert. `InMemoryUserDetailsManager` mit
einem Nutzer, dessen Name/Passwort aus `api.username`/`api.password`
(`@Value`-injiziert) kommen, Passwort mit `BCryptPasswordEncoder` gehasht
(Hashing beim Bean-Aufbau, nicht der Vault-Wert selbst).

### `BulkWifiUpdateController`

`bulkUpdateWifi` bekommt zusätzlich einen `Authentication`-Parameter (von
Spring injiziert) und übergibt `authentication.getName()` statt des
hartcodierten Strings `"api-user"` an `bulkWifiUpdateService.startBulkUpdate`.

## Datenfluss & Fehlerbehandlung

- **Start:** Spring lädt `secret/smarthome` aus Vault in die Environment,
  bevor irgendein Bean erzeugt wird (Config-Import-Phase). Ist Vault nicht
  erreichbar oder fehlt ein benötigter Key, bricht der Anwendungsstart mit
  Fehler ab (fail-fast) – kein stiller Fallback auf schwächere Defaults.
- **Laufzeit:** Jeder Request gegen einen beliebigen Pfad durchläuft den
  Security-Filter und muss gültige Basic-Auth-Credentials mitbringen (gegen
  den einen in-memory geladenen Nutzer geprüft), sonst `401 Unauthorized`.
- **Bulk-Update:** `triggeredBy` im Audit-Log (`WifiUpdateLog`) spiegelt ab
  sofort den tatsächlich authentifizierten Nutzernamen wider.

## Testing

- Neues Spring-Profil `test`: `spring.cloud.vault.config.enabled=false` (kein
  Kontakt zu einer echten Vault-Instanz in Tests).
- `src/test/resources/application.yml` (bzw. `application-test.yml` mit
  `spring.profiles.active=test` global für die Test-Suite) liefert feste
  Test-Werte für `api.username`/`api.password` (z.B. `test-user`/`test-pass`).
- Alle bestehenden `@WebMvcTest`-Controllertests (`BulkWifiUpdateControllerTest`,
  `LocationControllerTest`, ggf. weitere) werden angepasst: Requests erhalten
  `.with(httpBasic("test-user", "test-pass"))`, da `@WebMvcTest` die reale
  Security-Filter-Chain mit auflädt.
- Neuer Test für `BulkWifiUpdateController`: verifiziert, dass `triggeredBy`
  aus dem authentifizierten Principal-Namen abgeleitet wird, nicht mehr
  hartcodiert ist.
- Kein Test hängt von einer erreichbaren echten Vault-Instanz ab.
- Testcontainers-basierte Integrationstests (`FlywayMigrationTest`,
  Repository-Tests) sind von diesem Issue inhaltlich nicht betroffen, laufen
  aber ebenfalls unter dem `test`-Profil ohne Vault-Kontakt.

## Doku/Deployment

`backend/README.md`, Abschnitt "Required environment variables":

- `DB_PASSWORD` und `SHELLY_AUTH_KEY` werden aus der Tabelle entfernt (kommen
  jetzt aus Vault, Pfad `secret/smarthome`).
- Neu, als Pflicht-Variablen für den Start:
  - `VAULT_URI` – Adresse der Vault-Instanz
  - `VAULT_TOKEN` – Vault-Token für Token-Auth
  - `VAULT_VERIFY_SSL` – optional, Default `true`
- Kurzer neuer Abschnitt "Secrets in Vault", der die erwarteten Keys unter
  `secret/smarthome` auflistet (Tabelle aus dem Komponenten-Abschnitt oben).

## Out of Scope

- Vault-Server-Setup selbst (läuft bereits, wird nur als Client angebunden).
- Rollen-/Berechtigungsmodell jenseits eines einzelnen Nutzers.
- AppRole- oder andere Vault-Auth-Methoden (Token-Auth, analog zur
  bookingapp).
- Migration bestehender Klartext-Secrets aus laufenden Deployments nach
  Vault – das Anlegen der Werte unter `secret/smarthome` erfolgt manuell
  durch den Nutzer außerhalb dieses Codebase-Changes.
