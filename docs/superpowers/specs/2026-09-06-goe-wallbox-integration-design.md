# go-e Wallbox Integration – Design

**Datum:** 2026-09-06
**Status:** Entwurf, wartet auf Review
**Bezieht sich auf:** Issue #8 (Integrate go-e Wallbox charger)

## Kontext & Ziel

Das System integriert bereits Shelly-Geräte über eine herstellerneutrale
Gateway-Schicht (`DeviceGateway`, `Device`, `DeviceVendor`) und die Shelly
Cloud API. Ziel dieses Issues ist es, go-e-Wallboxen (EV-Ladestationen) als
weiteren Gerätehersteller nach demselben Muster anzubinden, sodass sie neben
den Shelly-Geräten im Geräte-Inventar erscheinen.

Pro Standort (Pachergasse und Bad Kleinkirchheim) existiert 0 oder 1
go-e-Wallbox – kein Fleet-Szenario mit mehreren Ladestationen pro Ort. Die
Konfigurationsliste kann also leer sein, einen oder maximal zwei Einträge
enthalten.

**Scope dieses Issues:** Read-only Status-Sync (Name, Online-Status,
Standort-Zuordnung) über die go-e Cloud API. Lade-Steuerung (Start/Stop,
Strom-Limit setzen) und detaillierte Lade-Telemetrie (Ladezustand, Leistung,
Energie, Fahrzeug-Verbindungsstatus) sind **nicht** Teil dieses Issues –
siehe "Nicht-Ziele" unten.

## Offene Fragen aus dem Issue – Entscheidungen

- **Lokale API vs. Cloud API:** Cloud API, analog zum bestehenden
  Shelly-Muster (`ShellyCloudGateway`/`ShellyApiClient`). Kein Bedarf an
  lokaler Netzwerk-Erreichbarkeit vom Backend zur Wallbox.
- **Read-only vs. Schreibzugriff:** Read-only in dieser ersten Version.
  Start/Stop-Steuerung und Strom-Limit sind ein sinnvoller, aber separater
  Folge-Issue, sobald der Basis-Sync steht.
- **Auth:** Die go-e Cloud API hat **kein** Konzept eines
  Account-weiten Auth-Keys wie Shelly. Jede Wallbox generiert ihren eigenen
  API-Token (sichtbar in der go-e App unter Internet/Advanced Settings) und
  wird ausschließlich über ihre 6-stellige Seriennummer adressiert
  (`https://<serial>.api.v3.go-e.io/api/status`). Es gibt **keinen**
  Endpunkt, der alle Wallboxen eines Accounts auflistet – anders als
  Shellys `get_all_lists`. Die Konfiguration muss deshalb pro Wallbox
  Seriennummer + Token (+ Standort-Zuordnung) enthalten.

## Architektur

Gleiche Schichtung wie bei Shelly, eigenes Package `com.smarthome.gateway.goe`:

- **`GoeChargerProperties`** (`@ConfigurationProperties(prefix = "goe.cloud")`):
  Liste konfigurierter Wallboxen, je Eintrag `serial`, `token`, optional
  `name` (Override) und `locationId`. Analog zu `ShellyCloudProperties`,
  aber als Liste statt eines einzelnen Account-Auth-Keys, weil go-e pro
  Gerät statt pro Account authentifiziert.
- **`GoeApiClient`**: Ruft pro Wallbox `GET
  https://<serial>.api.v3.go-e.io/api/status?filter=...` auf (Token per
  `Authorization: Bearer`-Header), liefert ein `GoeStatusDto`. Ein eigener
  `RestClient`-Bean (Base-URL-Template, da die Basis-URL die Seriennummer
  enthält – anders als Shellys fixe `server-uri`).
- **`GoeCloudGateway implements DeviceGateway`**: Iteriert die
  konfigurierten Wallboxen, ruft `GoeApiClient` je Wallbox auf und mappt
  das Ergebnis auf `Device`. Ein einzelner fehlschlagender Request (Wallbox
  offline → HTTP 404, ungültiger Token → 403) darf den restlichen Sync
  nicht abbrechen – wird geloggt und übersprungen, analog zu
  `ShellyCloudGateway#toDeviceOrSkip`.
- **`DeviceVendor`**: neuer Wert `GOE`.

`DeviceSyncService` benötigt **keine** go-e-spezifische Sonderbehandlung –
der bestehende generische Pfad (`gateway.listDevices()` für jeden
Vendor ≠ SHELLY) greift automatisch. Eine Anpassung an
`DeviceSyncService` ist trotzdem nötig, siehe nächster Abschnitt.

## Datenfluss & Domain-Mapping

`GoeCloudGateway.listDevices()`:

```
für jeden konfigurierten Charger (serial, token, name?, locationId?):
    versuche GoeApiClient.getStatus(serial, token)
    bei Fehler: loggen, Charger überspringen (kein Abbruch des gesamten Syncs)
    sonst: Device(
        vendorDeviceId = serial,
        vendor         = DeviceVendor.GOE,
        name           = konfigurierter Name, sonst serial,
        locationId     = konfigurierte locationId,
        zoneId         = null,          // go-e kennt kein Raum-Konzept
        deviceType     = "wallbox",
        isOnline       = abgeleitet aus car-state / erfolgreicher Response,
        lastSyncedAt   = Instant.now()
    )
```

Die genauen go-e-Status-Feldnamen (`car`, `nrg`, …) werden während der
Implementierung gegen die offizielle
[go-eCharger-API-v2-Doku](https://github.com/goecharger/go-eCharger-API-v2)
verifiziert; für den Online-Status genügt zunächst, ob der Request
erfolgreich war (`car`-Wert ≠ „unknown/error", HTTP 200) – Details fließen
in den Implementierungsplan.

### Fix in `DeviceSyncService`

`DeviceSyncService.sync()` überschreibt aktuell `zoneId`/`locationId` in
jedem Sync-Durchlauf ausschließlich mit Werten, die aus Shellys
Raum-Metadaten (`ShellyDeviceListEntryDto`) aufgelöst werden. Für jeden
anderen Vendor ist diese Metadaten-Map immer leer, wodurch `locationId`
und `zoneId` **immer** auf `null` gesetzt würden – unabhängig davon, was
das vom Gateway gelieferte `Device`-Objekt selbst trägt. Das würde die von
`GoeCloudGateway` gesetzte `locationId` bei jedem Sync stillschweigend
überschreiben.

**Fix:** Wenn kein Shelly-Metadaten-Eintrag existiert (`entry == null`),
fällt die Schleife auf `device.locationId()` / `device.zoneId()` des vom
Gateway gelieferten `Device`-Objekts zurück, statt hart `null` zu setzen.
Minimal-invasive, auf die bestehende Schleife in `sync()` begrenzte
Änderung. Shellys Verhalten ändert sich nicht, da dort bei erfolgreichem
Metadaten-Abruf immer ein `entry` vorhanden ist.

## Konfiguration

Wie der Shelly `auth-key` kommt die gesamte go-e-Charger-Liste über Vault
(`spring.cloud.vault` / `secret/smarthome`), nicht im Klartext im Repo –
auch `serial`, `name` und `location-id` sind zwar nicht geheim, liegen aber
der Einfachheit halber neben `token` in derselben KV-Struktur statt über
zwei Property-Quellen (application.yml + Vault) verteilt zu werden. Spring
Cloud Vault unterstützt flache, indizierte Property-Keys aus einem
KV-Dokument genauso wie aus application.yml oder Umgebungsvariablen; die
Bindung an `GoeChargerProperties.chargers` (eine `List<Charger>`) läuft
über denselben Relaxed-Binding-Mechanismus, den Spring auch für
`shelly.cloud.auth-key` nutzt. In `secret/smarthome` liegen dafür flache
Keys mit Listen-Index:

```
goe.cloud.chargers[0].serial      = 123456
goe.cloud.chargers[0].token       = <go-e API-Token der Wallbox Pachergasse>
goe.cloud.chargers[0].name        = Wallbox Pachergasse
goe.cloud.chargers[0].location-id = 1
goe.cloud.chargers[1].serial      = 654321
goe.cloud.chargers[1].token       = <go-e API-Token der Wallbox Bad Kleinkirchheim>
goe.cloud.chargers[1].name        = Wallbox Bad Kleinkirchheim
goe.cloud.chargers[1].location-id = 2
```

Die Indizes müssen lückenlos ab `[0]` beginnen – Springs Property-Binder
bricht beim ersten fehlenden Index ab und wirft beim Start eine
`UnboundConfigurationPropertiesException`, wenn ein höherer Index
konfiguriert ist, ohne dass ein niedrigerer existiert. Bei nur einer
Wallbox (0 oder 1 pro Standort) wird sie unabhängig vom Standort als
`goe.cloud.chargers[0].*` konfiguriert – es wird kein Index pro Standort
reserviert. Existiert gar keine go-e-Wallbox in einem Deployment, entfällt
`goe.cloud.chargers` komplett; der Sync meldet dann 0 go-e-Geräte, das ist
kein Fehler.

`location-id` referenziert eine bestehende `location`-Zeile; wird beim
Start nicht validiert (analog zu anderen IDs im System) – ein falscher
Wert führt beim Sync zu einem Foreign-Key-Fehler, der sichtbar wird.

## Fehlerbehandlung

- Wallbox nicht erreichbar / offline (HTTP 404) oder ungültiger Token
  (HTTP 403): Charger wird für diesen Sync-Durchlauf übersprungen, Warnung
  geloggt, restliche Wallboxen werden trotzdem synchronisiert.
- Kein Charger konfiguriert: `listDevices()` liefert leere Liste, Sync
  meldet 0 erstellt/aktualisiert für `GOE` – kein Fehler.

## Testing

- `GoeApiClientTest`: gemockter `RestClient`, analog `ShellyApiClientTest`
  (Request-Aufbau, Response-Parsing, Fehlerfälle).
- `GoeCloudGatewayTest`: gemockter `GoeApiClient` – Happy-Path-Mapping,
  ein fehlschlagender Charger wird übersprungen ohne den Batch
  abzubrechen, Online-Status-Ableitung.
- `DeviceSyncServiceTest`: Testfall, der bestätigt, dass eine von
  `GoeCloudGateway` gelieferte `locationId` beim Anlegen und beim Update
  eines Devices erhalten bleibt (Regressionstest für den oben beschriebenen
  Fix), sowie dass Shellys bestehende Zonen-Auflösung unverändert bleibt.

## Nicht-Ziele (Folge-Issues)

- Schreibzugriff: Laden starten/stoppen, Strom-Limit setzen.
- Lade-Telemetrie im Domain-Modell (Ladezustand, aktuelle Leistung,
  Energie, Fahrzeug-Verbindungsstatus) – das aktuelle `Device`-Modell
  bildet nur generische Metadaten ab (Name, Standort, Online-Status,
  Gerätetyp). Telemetrie erfordert eine eigene Entscheidung: neue Spalten
  vs. eigene Status-Tabelle, plus API/UI zur Anzeige.
- Automatische Standort-Zuordnung/-Erkennung – bei maximal einer Wallbox
  pro Standort reicht die statische Konfiguration.
