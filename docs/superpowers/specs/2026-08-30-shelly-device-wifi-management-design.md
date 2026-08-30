# Shelly Device Inventory & WLAN Management – Design

**Datum:** 2026-08-30
**Status:** Approved für Issue-Erstellung (Issue 1 von N)

## Kontext & Ziel

Smart-Home-System zur Verwaltung aller Shelly-Komponenten (Gen 2/3) über zwei
physische Standorte hinweg (Maria Enzersdorf, Bad Kleinkirchheim). Backend:
Spring Boot. Client: SwiftUI (folgt in einem späteren Issue, sobald die
Backend-API steht). Persistenz: PostgreSQL.

Anlass für Issue 1: Aktuell ist an mehreren Geräten das WLAN "LINNET" mit
einem falschen Passwort konfiguriert (an beiden Standorten existiert ein
Netzwerk namens "LINNET", aber mit unterschiedlichen, teils falschen
Passwörtern). Ziel ist ein verwaltbarer, auditierbarer Weg, um WLAN-Zugangsdaten
pro Ort zu pflegen und gezielt auf Geräte auszurollen.

Die Geräte werden **nicht** per lokalem RPC/Discovery angesprochen, sondern
ausschließlich über die **Shelly Cloud API** (ein gemeinsamer Account für
beide Standorte). Das erlaubt Zugriff unabhängig davon, in welchem lokalen
Netz das Backend läuft.

## Architektur

Schichtenarchitektur mit Cloud-Gateway-Adapter:

- **`ShellyCloudGateway`** (Interface + Implementierung): kapselt sämtliche
  Shelly-Cloud-API-Aufrufe – Geräteliste inkl. Room-Zuordnung, RPC-Passthrough
  (`WiFi.GetConfig`, `WiFi.SetConfig`). Die Domain-Schicht kennt nur dieses
  Interface, keine Cloud-API-Details. Ermöglicht späteren Wechsel auf
  Websocket/Realtime, ohne Domain-Modell oder REST-API anzufassen. Gut
  mockbar für Tests.
- **Domain-Services** (Location/Zone/Device/WifiNetwork) arbeiten gegen das
  Gateway-Interface und die PostgreSQL-DB (Spring Data JPA).
- **`@Scheduled` Sync-Job** (Polling, z.B. alle 5 Minuten): gleicht Geräte,
  Zonen (Shelly "Room") und WLAN-Ist-Zustand ab.
- **Bulk-Rollout** läuft asynchron (Hintergrund-Job mit `jobId` zum Status-Polling).

## Hierarchie

```
Ort (Location)            – nur lokal gepflegt, Shelly kennt das nicht
  └─ Bereich (Zone)        – entspricht Shelly "Room", bidirektional gesynct
       └─ Gerät (ShellyDevice)
```

- **Ort**: "Maria Enzersdorf", "Bad Kleinkirchheim" – rein lokales Konzept.
- **Bereich**: entspricht der Shelly-Cloud "Room"-Zuordnung. Bidirektionaler
  Sync: Änderungen in der Shelly-App landen bei uns, Änderungen bei uns werden
  an Shelly geschrieben. **Bei Konflikt gewinnt immer der Shelly-Cloud-Stand.**

## Datenmodell

Angelehnt an Shellys eigenes Modell (`sta`/`sta1` für WLAN), aber mit
sprechenden Bezeichnern, wo sinnvoll.

```java
public record Location(
    Long id,
    String name                    // "Maria Enzersdorf", "Bad Kleinkirchheim"
) {}

public record Zone(
    Long id,
    Long locationId,
    String shellyRoomId,           // Referenz auf Shelly-Cloud Room
    String name                    // gesynct aus Shelly Room-Name
) {}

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
    Long deviceId,
    WifiSlot slot,                  // PRIMARY -> sta, BACKUP -> sta1
    Long wifiNetworkId,             // welches WifiNetwork SOLL hier aktiv sein
    boolean enabled,                // sta.enable / sta1.enable
    WifiSyncStatus syncStatus,
    Instant lastSyncedAt
) {}

public record ShellyDevice(
    String cloudDeviceId,           // ID aus Shelly Cloud
    String name,
    Long locationId,
    Long zoneId,
    String deviceType,              // PRO_3EM, PLUS_2PM, PLUS_1PM, BLU_DW, ...
    boolean isOnline,
    Instant lastSyncedAt
    // primary/backup WLAN-Zuordnung liegt in DeviceWifiAssignment (1 Gerät -> bis zu 2 Assignments)
) {}

public record WifiUpdateLog(
    Long id,
    Long deviceId,
    WifiSlot slot,
    String previousSsid,
    String newSsid,
    String status,                  // SUCCESS, FAILED, SKIPPED_OFFLINE
    String errorMessage,
    String triggeredBy,
    Instant timestamp
) {}
```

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

    // --- Devices ---
    @GetMapping("/devices")
    List<ShellyDevice> getDevices(@RequestParam(required = false) Long locationId,
                                   @RequestParam(required = false) Long zoneId);

    @GetMapping("/devices/{deviceId}/wifi")
    List<DeviceWifiAssignment> getDeviceWifi(@PathVariable String deviceId);

    // --- Bulk Rollout ---
    @PostMapping("/devices/wifi/bulk-update")
    BulkUpdateReport bulkUpdateWifi(@RequestBody BulkWifiUpdateRequest request);

    @GetMapping("/devices/wifi/bulk-update/{jobId}")
    BulkUpdateReport getBulkUpdateStatus(@PathVariable String jobId);

    // --- Manual Sync Trigger (zusätzlich zum Scheduled Job) ---
    @PostMapping("/sync/shelly-cloud")
    SyncReport triggerSync();
}

public record BulkWifiUpdateRequest(
    List<String> deviceIds,        // oder leer + locationId/zoneId als Filter
    WifiSlot slot,                 // PRIMARY oder BACKUP -> nur dieser Slot wird geändert
    Long wifiNetworkId
) {}
```

## Sync-Job (Details)

Läuft periodisch (`@Scheduled`, Standardintervall 5 Min, konfigurierbar):

1. `ShellyCloudGateway.listDevices()` abrufen (inkl. Room-Zuordnung).
2. Neue Geräte/Zonen (Rooms) anlegen, bestehende aktualisieren.
   **Konfliktregel:** bei Zone/Name gewinnt immer der Shelly-Cloud-Stand.
3. Pro Gerät `WiFi.GetConfig` lesen, `sta`/`sta1` gegen unser zugeordnetes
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

## Akzeptanzkriterien (Definition of Done)

- [ ] PostgreSQL-Schema für `Location`, `Zone`, `WifiNetwork`, `ShellyDevice`,
      `DeviceWifiAssignment`, `WifiUpdateLog` (Spring Data JPA + Migration,
      z.B. Flyway).
- [ ] `ShellyCloudGateway`: Integration mit Shelly Cloud API (Auth-Key +
      Server-URL konfigurierbar), Methoden für Geräteliste/Room-Info,
      `WiFi.GetConfig`, `WiFi.SetConfig` via RPC-Passthrough.
- [ ] Scheduled Sync-Job: Geräte/Zonen-Abgleich, WLAN-Status-Abgleich
      (`IN_SYNC`/`MISMATCH`), Cloud-gewinnt-Konfliktregel für Ort/Bereich.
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

## Out of Scope (für spätere Issues)

- SwiftUI-Client (eigenes Folge-Issue, sobald Backend-API steht).
- Automatische Geräte-Discovery/-Onboarding über die Shelly Cloud (Geräte
  werden zunächst über den Sync-Job aus bestehenden Cloud-Geräten übernommen,
  keine Ersteinrichtung neuer Hardware in Issue 1).
- Echtzeit-Sync via Shelly-Cloud-Websocket (Issue 1 nutzt Polling).
- Mehrere Shelly-Cloud-Accounts.
