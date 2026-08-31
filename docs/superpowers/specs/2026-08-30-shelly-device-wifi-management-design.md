# Device Inventory & WLAN Management – Design

**Datum:** 2026-08-30
**Status:** Approved für Issue-Erstellung (Issue 1 von N)

## Kontext & Ziel

Smart-Home-System zur Verwaltung aller Geräte über zwei physische Standorte
hinweg (Maria Enzersdorf, Bad Kleinkirchheim). Backend: Spring Boot. Client:
SwiftUI (folgt in einem späteren Issue, sobald die Backend-API steht).
Persistenz: PostgreSQL.

Der ganz überwiegende Teil der aktuellen Hardware sind **Shelly**-Komponenten
(Gen 2/3), und Issue 1 deckt ausschließlich diese ab. Das System soll aber
langfristig auch Geräte anderer Hersteller einbinden können (z.B. Gardena-
Rasenroboter, Roborock-Saugroboter), ohne dass dafür das Domain-Modell oder
bestehende API-Consumer umgebaut werden müssen. Das Datenmodell und die
Gateway-Schicht sind deshalb von Anfang an herstellerneutral (`Device`,
`DeviceGateway`, `DeviceVendor`) angelegt – Shelly-spezifische Funktionalität
(WLAN-Verwaltung via `sta`/`sta1`-RPC) hängt an einem separaten Capability-
Interface, das nur die Shelly-Implementierung erfüllt.

Anlass für Issue 1: Aktuell ist an mehreren Shelly-Geräten das WLAN "LINNET"
mit einem falschen Passwort konfiguriert (an beiden Standorten existiert ein
Netzwerk namens "LINNET", aber mit unterschiedlichen, teils falschen
Passwörtern). Ziel ist ein verwaltbarer, auditierbarer Weg, um WLAN-Zugangsdaten
pro Ort zu pflegen und gezielt auf Geräte auszurollen.

Die Shelly-Geräte werden **nicht** per lokalem RPC/Discovery angesprochen,
sondern ausschließlich über die **Shelly Cloud API** (ein gemeinsamer Account
für beide Standorte). Das erlaubt Zugriff unabhängig davon, in welchem
lokalen Netz das Backend läuft. Andere Hersteller (Gardena, Roborock, …)
werden in späteren Issues ebenfalls über ihre jeweilige Cloud-API angebunden
und bringen dann eigene, herstellerspezifische Capability-Interfaces mit
(z.B. Mäh-/Saug-Steuerung statt WLAN-Verwaltung).

## Architektur

Schichtenarchitektur mit Cloud-Gateway-Adapter pro Hersteller:

- **`DeviceGateway`** (herstellerneutrales Interface): definiert den
  gemeinsamen Nenner aller Hersteller-Integrationen – Geräteliste inkl.
  Zonen-Zuordnung, Online-Status. Die Domain-Schicht kennt nur dieses
  Interface, keine Cloud-API-Details eines konkreten Herstellers.
- **`ShellyCloudGateway`** (Implementierung von `DeviceGateway` +
  `ShellyWifiCapableGateway`): kapselt sämtliche Shelly-Cloud-API-Aufrufe –
  Geräteliste inkl. Room-Zuordnung, RPC-Passthrough (`WiFi.GetConfig`,
  `WiFi.SetConfig`). Ermöglicht späteren Wechsel auf Websocket/Realtime, ohne
  Domain-Modell oder REST-API anzufassen. Gut mockbar für Tests. Künftige
  Hersteller-Gateways (`GardenaCloudGateway`, `RoborockCloudGateway`, …)
  implementieren ebenfalls `DeviceGateway` plus ihre eigenen,
  herstellerspezifischen Capability-Interfaces – ohne dass `DeviceGateway`
  selbst oder die Domain-Services angepasst werden müssen.
- **Domain-Services** (Location/Zone/Device/WifiNetwork) arbeiten gegen die
  `DeviceGateway`-Interfaces (in Issue 1: nur die Shelly-Implementierung) und
  die PostgreSQL-DB (Spring Data JPA).
- **`@Scheduled` Sync-Job** (Polling, z.B. alle 5 Minuten): gleicht Geräte,
  Zonen (Shelly "Room") und WLAN-Ist-Zustand ab. Läuft pro registriertem
  `DeviceGateway`.
- **Bulk-Rollout** läuft asynchron (Hintergrund-Job mit `jobId` zum Status-Polling).

## Hierarchie

```
Ort (Location)            – nur lokal gepflegt, kein Hersteller kennt das
  └─ Bereich (Zone)        – entspricht z.B. Shelly "Room", bidirektional gesynct
       └─ Gerät (Device)   – vendor-neutral, mit DeviceVendor-Diskriminator
```

- **Ort**: "Maria Enzersdorf", "Bad Kleinkirchheim" – rein lokales Konzept.
- **Bereich**: bei Shelly-Geräten entspricht das der Shelly-Cloud
  "Room"-Zuordnung. Bidirektionaler Sync: Änderungen in der Shelly-App landen
  bei uns, Änderungen bei uns werden an Shelly geschrieben. **Bei Konflikt
  gewinnt immer der Stand des jeweiligen Hersteller-Systems.** Andere
  Hersteller können eigene Zonen-Konzepte mitbringen oder (falls sie keins
  haben) rein lokal in unsere Zone einsortiert werden.

## Datenmodell

Herstellerneutrales Kernmodell (`Location`, `Zone`, `Device`) plus
Shelly-spezifische Erweiterung für WLAN-Verwaltung. Beim Datenmodell für
WLAN an Shellys eigenem Modell orientiert (`sta`/`sta1`), aber mit
sprechenden Bezeichnern, wo sinnvoll.

```java
public record Location(
    Long id,
    String name                    // "Maria Enzersdorf", "Bad Kleinkirchheim"
) {}

public record Zone(
    Long id,
    Long locationId,
    String externalRoomId,         // Referenz auf Room/Zone im Hersteller-System, falls vorhanden
    String name                    // ggf. aus Hersteller-System gesynct
) {}

public enum DeviceVendor { SHELLY }   // künftig z.B. + GARDENA, ROBOROCK

public record Device(
    String vendorDeviceId,          // ID im jeweiligen Hersteller-System
    DeviceVendor vendor,
    String name,
    Long locationId,
    Long zoneId,
    String deviceType,              // vendor-spezifisch, z.B. PRO_3EM, PLUS_2PM, BLU_DW, ...
    boolean isOnline,
    Instant lastSyncedAt
) {}

// --- Shelly-spezifisch: WLAN-Verwaltung (nur für DeviceVendor.SHELLY relevant) ---

public record WifiNetwork(
    Long id,
    Long locationId,                // gehört zu genau einem Ort
    String ssid,                    // z.B. "LINNET" – kann pro Ort gleich heißen
    String password,
    boolean isDefault               // Standard-Netzwerk für neue Geräte an diesem Ort
) {}

public enum WifiSlot { PRIMARY, BACKUP }   // mappt auf Shelly sta / sta1

public enum WifiSyncStatus { IN_SYNC, PENDING, MISMATCH, FAILED }

public record DeviceWifiAssignment(
    String vendorDeviceId,
    WifiSlot slot,                  // PRIMARY -> sta, BACKUP -> sta1
    Long wifiNetworkId,             // welches WifiNetwork SOLL hier aktiv sein
    boolean enabled,                // sta.enable / sta1.enable
    WifiSyncStatus syncStatus,
    Instant lastSyncedAt
) {}

public record WifiUpdateLog(
    Long id,
    String vendorDeviceId,
    WifiSlot slot,
    String previousSsid,
    String newSsid,
    String status,                  // SUCCESS, FAILED, SKIPPED_OFFLINE
    String errorMessage,
    String triggeredBy,
    Instant timestamp
) {}
```

## Gateway-Abstraktion

```java
public interface DeviceGateway {
    DeviceVendor vendor();
    List<Device> listDevices();     // inkl. Zonen-Zuordnung, sofern vorhanden
}

// Shelly-spezifisch, kein Teil des generischen Interfaces – künftige
// Hersteller (Gardena, Roborock, ...) bringen ihre eigenen
// Capability-Interfaces mit (z.B. MowerControlGateway, VacuumControlGateway).
public interface ShellyWifiCapableGateway extends DeviceGateway {
    WifiConfig getWifiConfig(String vendorDeviceId);
    void setWifiConfig(String vendorDeviceId, WifiConfig config);
}

public class ShellyCloudGateway implements ShellyWifiCapableGateway {
    // Auth-Key + Server-URL konfigurierbar, RPC-Passthrough via Shelly Cloud API
}
```

Domain-Services halten eine `Map<DeviceVendor, DeviceGateway>` (bzw. eine
Liste), iterieren für vendor-neutrale Operationen (Sync von Geräten/Zonen)
über alle registrierten Gateways, und casten gezielt auf das jeweilige
Capability-Interface (z.B. `ShellyWifiCapableGateway`) für Shelly-spezifische
Operationen wie WLAN-Rollout. In Issue 1 ist genau ein Gateway registriert
(Shelly); das Interface-Design verhindert aber, dass ein zweiter Hersteller
später eine Änderung an `Device`, `DeviceGateway` oder den bestehenden
REST-Endpunkten erzwingt.

## API-Endpunkte

```java
@RestController
@RequestMapping("/api/v1")
public interface SmartHomeApi {

    // --- Locations & Zones ---
    @GetMapping("/locations")
    List<Location> getLocations();

    @GetMapping("/locations/{locationId}/zones")
    List<Zone> getZones(@PathVariable Long locationId);

    // --- WiFi Networks ---
    @GetMapping("/locations/{locationId}/wifi-networks")
    List<WifiNetwork> getWifiNetworks(@PathVariable Long locationId);

    @PostMapping("/locations/{locationId}/wifi-networks")
    WifiNetwork createWifiNetwork(@PathVariable Long locationId, @RequestBody WifiNetworkRequest request);

    @PutMapping("/wifi-networks/{wifiNetworkId}")
    WifiNetwork updateWifiNetwork(@PathVariable Long wifiNetworkId, @RequestBody WifiNetworkRequest request);

    // --- Devices (vendor-neutral) ---
    @GetMapping("/devices")
    List<Device> getDevices(@RequestParam(required = false) Long locationId,
                             @RequestParam(required = false) Long zoneId,
                             @RequestParam(required = false) DeviceVendor vendor);

    // --- WiFi (Shelly-spezifisch) ---
    @GetMapping("/devices/{vendorDeviceId}/wifi")
    List<DeviceWifiAssignment> getDeviceWifi(@PathVariable String vendorDeviceId);

    // --- Bulk Rollout (Shelly-spezifisch) ---
    @PostMapping("/devices/wifi/bulk-update")
    BulkUpdateReport bulkUpdateWifi(@RequestBody BulkWifiUpdateRequest request);

    @GetMapping("/devices/wifi/bulk-update/{jobId}")
    BulkUpdateReport getBulkUpdateStatus(@PathVariable String jobId);

    // --- Manual Sync Trigger (zusätzlich zum Scheduled Job, pro Vendor) ---
    @PostMapping("/sync/{vendor}")
    SyncReport triggerSync(@PathVariable DeviceVendor vendor);
}

public record BulkWifiUpdateRequest(
    List<String> vendorDeviceIds,  // oder leer + locationId/zoneId als Filter
    WifiSlot slot,                 // PRIMARY oder BACKUP -> nur dieser Slot wird geändert
    Long wifiNetworkId
) {}
```

Alle Endpunkte außer `/locations`, `/locations/{id}/zones` und `/devices`
sind bewusst Shelly-spezifisch benannt (`wifi`, `sync/{vendor}` mit
Shelly als einzigem aktuell unterstützten Wert) statt vorschnell generisch
zu abstrahieren – die konkrete Form einer Gardena/Roborock-Integration
(z.B. Mäh-Zeitpläne vs. WLAN-Rollout) ist noch nicht bekannt und wird erst
im jeweiligen Folge-Issue festgelegt.

## Sync-Job (Details)

Läuft periodisch (`@Scheduled`, Standardintervall 5 Min, konfigurierbar) pro
registriertem `DeviceGateway`:

1. `DeviceGateway.listDevices()` abrufen (inkl. Zonen-Zuordnung, bei Shelly
   die Room-Zuordnung).
2. Neue Geräte/Zonen anlegen, bestehende aktualisieren.
   **Konfliktregel:** bei Zone/Name gewinnt immer der Stand des jeweiligen
   Hersteller-Systems (bei Shelly: die Shelly Cloud).
3. Für Gateways, die `ShellyWifiCapableGateway` implementieren, zusätzlich
   pro Gerät `WiFi.GetConfig` lesen, `sta`/`sta1` gegen unser zugeordnetes
   `WifiNetwork` vergleichen (SSID-Vergleich innerhalb des Location-Scope) →
   `DeviceWifiAssignment.syncStatus` setzen (`IN_SYNC` / `MISMATCH`, z.B. wenn
   das WLAN manuell in der Shelly-App geändert wurde).

**Wichtige Invariante:** Der Sync-Job überschreibt niemals selbstständig
WLAN-Zugangsdaten am Gerät – er erkennt nur Abweichungen (`MISMATCH`). Das
tatsächliche Setzen des WLANs passiert ausschließlich über den
Bulk-Update-Endpunkt (explizite Nutzeraktion). Die "Cloud gewinnt"-Regel gilt
nur für Ort/Bereich-Zuordnung, nicht für WLAN-Zugangsdaten.

## Bulk-Update-Ablauf & Fehlerbehandlung

- `BulkUpdateReport` enthält pro Gerät: `deviceId`, `previousSsid`, `newSsid`,
  `status` (`SUCCESS`/`FAILED`/`SKIPPED_OFFLINE`), `errorMessage`.
- Rollout läuft asynchron im Hintergrund, sequenziell mit kurzer Verzögerung
  zwischen Geräten (Shelly-Cloud-Rate-Limits); `jobId` erlaubt Status-Polling
  über `GET /devices/wifi/bulk-update/{jobId}`.
- Gerät offline → `SKIPPED_OFFLINE`, kein automatischer Retry, aber im Report
  sichtbar für manuellen erneuten Versuch.
- Kein automatisches Rollback (altes Passwort ist nach Änderung nicht mehr
  bekannt) – stattdessen vollständiges Logging in `WifiUpdateLog`
  (Vorher/Nachher-SSID, Zeitstempel, Auslöser).

## Bulk-Update-Job-Persistenz

Der `jobId` aus `POST /devices/wifi/bulk-update` wird in einer eigenen Tabelle
persistiert (nicht nur In-Memory), damit `GET
/devices/wifi/bulk-update/{jobId}` auch nach einem Neustart des Backends
noch den letzten bekannten Stand liefern kann:

```java
public enum BulkUpdateJobStatus { RUNNING, COMPLETED }

public record BulkUpdateJob(
    String jobId,              // UUID
    BulkUpdateJobStatus status,
    Instant createdAt,
    Instant completedAt        // null solange RUNNING
) {}

public record BulkUpdateJobItem(
    String jobId,
    String vendorDeviceId,
    String previousSsid,
    String newSsid,
    String status,             // PENDING, SUCCESS, FAILED, SKIPPED_OFFLINE
    String errorMessage
) {}
```

`GET /devices/wifi/bulk-update/{jobId}` baut den `BulkUpdateReport` aus
`BulkUpdateJob` + den zugehörigen `BulkUpdateJobItem`-Zeilen zusammen. Der
Rollout läuft über Spring `@Async`; pro Gerät wird die entsprechende
`BulkUpdateJobItem`-Zeile aktualisiert, sobald das Ergebnis feststeht. Diese
Zeilen sind der Job-Status-Snapshot und können später bereinigt werden;
`WifiUpdateLog` bleibt davon unabhängig die dauerhafte Audit-Historie.

## Technische Rahmenbedingungen (Scaffolding)

- **Build:** Gradle (Kotlin DSL).
- **Java:** 21 (LTS).
- **Tests:** Testcontainers für Integrationstests gegen PostgreSQL; kein
  docker-compose in diesem Repo nötig.
- **Deployment:** Dockerfile für die Spring-Boot-App plus dokumentierte
  Umgebungsvariablen (DB-Verbindung, Shelly-Cloud-Auth-Key/Server-URL) sind
  Teil von Issue 1. Die tatsächliche Einbindung als `smarthome`/`smarthomedb`
  Container in den bestehenden `wordpress-appartment-morgensonne`
  podman-compose-Stack (analog zu `booking`/`bookingdb`) ist ein separates
  Folge-Issue, da dieser Stack in einem anderen lokalen Repo liegt.

## Akzeptanzkriterien (Definition of Done)

- [ ] PostgreSQL-Schema für `Location`, `Zone`, `Device` (mit
      `vendor`-Diskriminator), `WifiNetwork`, `DeviceWifiAssignment`,
      `WifiUpdateLog`, `BulkUpdateJob`, `BulkUpdateJobItem` (Spring Data JPA +
      Flyway-Migration).
- [ ] `DeviceGateway`-Interface (vendor-neutral: `vendor()`, `listDevices()`)
      und `ShellyWifiCapableGateway`-Interface (WLAN-Capability) definiert.
- [ ] `ShellyCloudGateway`: implementiert beide Interfaces; Integration mit
      Shelly Cloud API (Auth-Key + Server-URL konfigurierbar), Methoden für
      Geräteliste/Room-Info, `WiFi.GetConfig`, `WiFi.SetConfig` via
      RPC-Passthrough.
- [ ] Scheduled Sync-Job: Geräte/Zonen-Abgleich über alle registrierten
      `DeviceGateway`s, WLAN-Status-Abgleich (`IN_SYNC`/`MISMATCH`) für
      Gateways mit WLAN-Capability, Cloud-gewinnt-Konfliktregel für
      Ort/Bereich.
- [ ] CRUD für `WifiNetwork` pro Ort (inkl. Fall: gleiche SSID "LINNET" an
      zwei Orten mit unterschiedlichem Passwort).
- [ ] Bulk-Update-Endpoint inkl. Slot-Auswahl (`PRIMARY`/`BACKUP`),
      Filterung nach Device-IDs/Ort/Zone, asynchrone Ausführung mit
      Status-Abfrage.
- [ ] `WifiUpdateLog` protokolliert jede Änderung (Vorher/Nachher, Status,
      Zeitstempel, Auslöser).
- [ ] Fehlerbehandlung: Offline-Geräte werden übersprungen und im Report
      markiert, kein Abbruch des gesamten Bulk-Jobs bei Einzelfehlern.
- [ ] Manueller Sync-Trigger-Endpoint zusätzlich zum Scheduled Job.
- [ ] Domain-Modell (`Device`, `DeviceGateway`) und `/devices`-Endpoint sind
      herstellerneutral; kein Shelly-Bezug in Typnamen außerhalb der
      WLAN-spezifischen Typen und `ShellyCloudGateway` selbst.

## Out of Scope (für spätere Issues)

- SwiftUI-Client (eigenes Folge-Issue, sobald Backend-API steht).
- Automatische Geräte-Discovery/-Onboarding über die Shelly Cloud (Geräte
  werden zunächst über den Sync-Job aus bestehenden Cloud-Geräten übernommen,
  keine Ersteinrichtung neuer Hardware in Issue 1).
- Echtzeit-Sync via Shelly-Cloud-Websocket (Issue 1 nutzt Polling).
- Mehrere Shelly-Cloud-Accounts.
- Anbindung weiterer Hersteller (Gardena, Roborock, ...) selbst – Issue 1
  liefert nur die Abstraktion (`DeviceGateway`, `DeviceVendor`), damit
  spätere Hersteller-Issues keine Breaking Changes am bestehenden
  Domain-Modell/API benötigen.
