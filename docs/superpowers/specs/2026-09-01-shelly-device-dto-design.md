# Shelly Device DTO & Fleet-Scoping – Design

**Datum:** 2026-09-01
**Status:** Approved für Implementierung (Issue #4)

## Kontext & Ziel

Im Rahmen der Live-Verifikation aus Issue #3 wurde `ShellyApiClient.getAllStatus()`
gegen einen echten Shelly-Cloud-Account getestet. Die reale Antwort von
`device/all_status` hat pro Gerät eine komplett andere und je nach Gerätetyp
unterschiedliche Struktur als das bisherige
`ShellyDeviceStatusDto(String id, String name, String type, Long roomId, String
roomName, boolean online)` annimmt. Konkret existiert in keinem realen Eintrag
ein `name`-Feld (`ShellyCloudGateway.toDevice()` setzt also für jedes
synchronisierte Gerät `name = null`), und `roomId`/`roomName` werden in
`toDevice()` gar nicht verwendet (hartcodiert `null`, toter Code) — obwohl
`DeviceSyncService.sync()` an anderer Stelle versucht, genau diese Felder für
die Zonen-Zuordnung zu lesen.

Beobachtete Gerätekategorien in der realen Cloud-Antwort (siehe Issue #4 für
vollständige anonymisierte Beispiel-Payloads):

1. **Gen2/Gen3 WiFi-Switches/Plugs** — eigenes `wifi`-Objekt (`sta_ip`, `ssid`,
   `rssi`), `code` als Modell-Bezeichnung, `sys.mac`, `cloud.connected`.
2. **BLE-Sensoren, über Gateway relayed** — eigenes `wifi_sta`-Feld (anderes
   Schema als 1.), `bat`/`tmp`/`sensor`-Objekte, `_sleeping`-Flag.
3. **BLU-Bewegungsmelder u.ä.** — `id`/`online` verschachtelt in `_dev_info`,
   kein WLAN, reines BLE.
4. **Virtuelle Gruppen** (z.B. Thermostat-Gruppen) — kein physisches Gerät,
   eigenes Schema (`family`, `thermostat[]`).

**Scoping-Entscheidung:** Die tatsächlich eingesetzte Hardware besteht
ausschließlich aus Kategorie 1 (Gen2/Gen3 WiFi-Switches/Plugs). Für die
WLAN-Passwort-Rotation (Issue #1) sind ohnehin nur Geräte mit eigener
WLAN-Verbindung relevant. Dieses Issue beschränkt die Unterstützung deshalb
bewusst auf Kategorie 1; Kategorien 2–4 werden beim Sync erkannt und
übersprungen, nicht als Fehler behandelt (falls später doch ein BLE-Sensor o.ä.
angeschafft wird, taucht er einfach nicht in `/devices` auf, bis eine
Folge-Issue explizite Unterstützung dafür ergänzt).

## DTO-Struktur (nur Kategorie 1)

```java
public record ShellyDeviceStatusDto(
    String id,
    String code,                 // Modell-Code, ersetzt das bisherige "type"
    SysDto sys,
    WifiDto wifi,                // Vorhandensein dieses Felds = Filterkriterium "WiFi-fähig"
    CloudDto cloud
) {
    public record SysDto(String mac) {}
    public record WifiDto(String ssid, @JsonProperty("sta_ip") String staIp) {}
    public record CloudDto(boolean connected) {}
}
```

Mapping-Änderungen gegenüber dem alten DTO:

- `online` (existierte nie in der realen API) → ersetzt durch `cloud.connected`.
- `type` → ersetzt durch `code` (Modell-Bezeichnung, z.B. `"SNSW-001P16EU"`).
- `roomId`/`roomName` → entfernt aus diesem DTO (siehe Abschnitt "Zonen-Sync").
- `name` → entfernt aus diesem DTO, kommt künftig aus dem Metadaten-Endpoint
  (siehe unten), nicht aus `device/all_status`.

## Robuste Filterung statt strikter Deserialisierung

Da die vier Gerätekategorien strukturell zu unterschiedlich sind (teils
numerische statt String-IDs, tief verschachtelte Felder), wird
`ShellyAllStatusResponse.Data.devicesStatus` von `Map<String,
ShellyDeviceStatusDto>` auf `Map<String, JsonNode>` (roh) umgestellt:

```java
public record ShellyAllStatusResponse(boolean isok, Data data) {
    public record Data(@JsonProperty("devices_status") Map<String, JsonNode> devicesStatus) {}
}
```

`ShellyCloudGateway.listDevices()` iteriert die rohen Knoten:

- Enthält ein Eintrag ein `"wifi"`-Feld → per
  `objectMapper.convertValue(node, ShellyDeviceStatusDto.class)` in unser DTO
  konvertieren und als `Device` mappen.
- Andernfalls → überspringen, `log.debug("skipping non-WiFi device entry, id={}, keys={}", ...)`
  mit der Knoten-ID und den Top-Level-Feldnamen (hilft später, wenn eine neue
  Kategorie unterstützt werden soll, ohne dass dafür ein Fehler/Crash nötig
  war, um sie zu entdecken).

Kein Eintrag führt zu einem harten Fehler beim Parsen — unbekannte/zukünftige
Shelly-Kategorien brechen den Sync nicht.

## Name + Zonen-Zuordnung über separaten Metadaten-Endpoint

Die Shelly Cloud API bietet neben `device/all_status` (Live-Status) einen
separaten Endpunkt für die Geräteliste inkl. Name und Raum-Zuordnung. Der
exakte Pfad und das exakte Response-Format sind aus dem bestehenden Code nicht
bekannt — bisher live verifiziert sind nur `device/all_status` (Auth-Format)
und `device/rpc` (Auth-Format, Methodenname offen, Issue #5). Analog zu diesem
etablierten Muster wird der Metadaten-Endpoint **vor der finalen Verdrahtung
live gegen den echten Account verifiziert**:

- Neue konfigurierbare Property `shelly.cloud.device-list-path`
  (Default-Annahme, z.B. `/interface/device/list` — wird durch den Live-Test
  bestätigt oder korrigiert).
- Neuer DTO `ShellyDeviceListEntryDto(String id, String name, RoomDto room)`
  mit `RoomDto(String id, String name)`.
- `ShellyApiClient.getDeviceList()` ruft den Endpunkt ab und liefert
  `Map<String, ShellyDeviceListEntryDto>` (keyed by `id`).
- `ShellyCloudGateway.listDevices()` joint beide Antworten über `id`:
  Status-Map (bereits gefiltert auf WiFi-Geräte) liefert Typ/Online/MAC,
  Metadaten-Map liefert Name/Room.

**Resilienz:** Schlägt der Metadaten-Call fehl (falscher Pfad, 404,
Netzwerkfehler), bricht das **nicht** den gesamten Sync ab — betroffene
Geräte werden mit `name = null` und ohne Zonen-Zuordnung angelegt/aktualisiert,
ein WARN-Log wird geschrieben. Die WLAN-Rotation (das eigentliche Ziel aus
Issue #1) bleibt damit unabhängig vom Status dieses noch unverifizierten
Endpunkts funktionsfähig.

Ein neuer Live-Test (`@Tag("live")`, analog zu
`ShellyLiveApiVerificationTest`) probiert den Endpunkt gegen den echten
Account; Pfad und DTO-Felder werden dort ggf. korrigiert, sobald das reale
Format bekannt ist.

## Zonen-Sync

`DeviceSyncService.sync()` liest Room-Info künftig ausschließlich aus der
Metadaten-Map (nicht mehr aus `ShellyDeviceStatusDto`, das `roomId`/`roomName`
komplett verliert). Bisher lief die Zonen-Zuordnung im Live-Betrieb
vermutlich bereits komplett leer, da `device/all_status` auch für
WiFi-Switches/Plugs kein Room-Feld liefert — nach diesem Fix bleibt das
Verhalten so lange unverändert (leer), bis der Metadaten-Endpoint live
verifiziert ist, funktioniert danach aber korrekt über eine tatsächlich
existierende Datenquelle statt über ein nie befülltes Feld.

## Referenz: Gen2 WiFi-Component (Geräte-RPC)

Der Gen2-`WiFi`-Component
(https://shelly-api-docs.shelly.cloud/gen2/ComponentsAndServices/WiFi,
`WiFi.SetConfig` mit `sta`/`sta1`) ist Geräte-RPC, nicht Teil der Cloud-API.
Das ist bereits korrekt in `ShellyCloudGateway.setWifiConfig()` /
`ShellyWifiConfigDto` als RPC-Passthrough über `device/rpc` umgesetzt. Dieses
Issue ändert daran nichts; die Referenz bestätigt lediglich, dass das
bestehende `sta`/`sta1`-Mapping korrekt ist.

## Testing

- Unit-Tests für `ShellyCloudGateway.listDevices()` mit den vier anonymisierten
  Payload-Beispielen aus Issue #4 als Fixtures:
  - Gen2/3-WiFi-Switch → wird zu `Device` gemappt.
  - BLE-Sensor (Gateway-relayed), BLU-Bewegungsmelder, virtuelle Gruppe →
    werden übersprungen (nicht in der Ergebnisliste, kein Fehler).
- Unit-Test für den Join-Fehlerfall: Metadaten-Call wirft Exception →
  Devices werden trotzdem mit `name = null`, ohne Zone erzeugt/aktualisiert,
  kein Fehler propagiert aus `listDevices()`/`sync()`.
- Bestehende Tests (`ShellyCloudGatewayTest`, `ShellyCloudGatewayWifiTest`,
  `DeviceSyncServiceTest`, `DeviceSyncServiceWifiTest`) werden an die neue
  DTO-Struktur angepasst.
- Neuer `@Tag("live")`-Test für den Metadaten-Endpoint, analog zu
  `ShellyLiveApiVerificationTest` — nicht Teil des Standard-`test`-Tasks.

## Akzeptanzkriterien (Definition of Done)

- [ ] `ShellyDeviceStatusDto` bildet nur noch die reale Struktur der
      Kategorie "Gen2/Gen3 WiFi-Switches/Plugs" ab (`id`, `code`, `sys.mac`,
      `wifi.ssid`/`wifi.sta_ip`, `cloud.connected`); `online`/`type`/`roomId`/
      `roomName`/`name` in der bisherigen Form entfernt.
- [ ] `ShellyAllStatusResponse` liefert rohe `JsonNode`-Einträge;
      `ShellyCloudGateway.listDevices()` filtert auf Einträge mit
      `wifi`-Objekt, alle anderen werden übersprungen und gedebuggt statt
      einen Fehler zu werfen.
- [ ] Neuer Metadaten-Endpoint-Client (`ShellyApiClient.getDeviceList()`,
      konfigurierbarer `shelly.cloud.device-list-path`) liefert Name +
      Room pro Gerät; `ShellyCloudGateway.listDevices()` joint Status- und
      Metadaten-Map über `id`.
- [ ] Fehler beim Metadaten-Call brechen den Sync nicht ab (Fallback:
      `name = null`, keine Zone, WARN-Log).
- [ ] `DeviceSyncService` liest Room-Info aus der Metadaten-Map statt aus
      `ShellyDeviceStatusDto`.
- [ ] Neuer `@Tag("live")`-Test verifiziert den Metadaten-Endpoint gegen den
      echten Account (Pfad/Felder ggf. korrigiert nach realem Ergebnis).
- [ ] Bestehende Unit-/Integrationstests an die neue DTO-Struktur angepasst,
      neue Tests für Filterung (4 Kategorien) und Join-Fehlerfall.

## Out of Scope (für spätere Issues)

- Unterstützung für BLE-Sensoren, BLU-Geräte, virtuelle Gruppen als eigene
  `Device`-Einträge (aktuell nicht im Einsatz; werden beim Sync erkannt und
  übersprungen, nicht abgebildet).
- Manuelle Namenspflege/Rename-Feature in der eigenen DB, falls sich der
  Metadaten-Endpoint als ungeeignet herausstellt (nur relevant, falls die
  Live-Verifikation zeigt, dass kein Name-Feld verfügbar ist).
- `device/rpc`-Methodenname für `WiFi.GetConfig`/`WiFi.SetConfig` (offene
  Frage aus Issue #5, unabhängig von diesem Issue).
