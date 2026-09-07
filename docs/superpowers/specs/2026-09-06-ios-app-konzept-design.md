# iOS/iPadOS/macOS App – Konzept (read-only v1)

**Datum:** 2026-09-06
**Status:** Entwurf, wartet auf Review
**Bezieht sich auf:** Issue #7 (iOS App als Bedienoberfläche designen)

## Kontext & Ziel

Issue #7 fordert ein UI/UX-Konzept für eine native App als Bedienoberfläche
des Smart-Home-Systems. Dieses Dokument grenzt den Scope auf eine **reine
Lesezugriff-App (v1)** ein, die schrittweise ausgebaut wird, und legt Screens,
Navigation, API-Anbindung, Auth-Flow und Datenaktualisierung fest.

**Scope dieser Version:** Anzeige von Geräten, Räumen/Standorten und
WLAN-Zuordnungen über die bestehende Backend-API (`/api/v1`). Kein Schreiben,
Schalten oder Konfigurieren.

## Offene Fragen aus dem Issue – Entscheidungen

- **Zielplattform:** iPhone, iPad und Mac (eine Codebasis).
- **SwiftUI vs. UIKit:** SwiftUI. Grund: eine Codebasis für alle drei
  Zielplattformen, `NavigationSplitView` bildet das sidebar-basierte
  Navigationsmuster für iPad/Mac nativ ab und kollabiert adaptiv für
  iPhone-Breite; deutlich weniger Boilerplate für eine reine
  Anzeige-/Listen-App als UIKit.
- **Companion-Watch-App:** nicht in v1 (unnötiger Zusatzaufwand für eine
  reine Übersichts-App), kann in einem Folge-Issue bewertet werden.
- **Push-Benachrichtigungen:** nicht in v1. Es existiert keine
  Push-Infrastruktur im Backend (nur klassisches REST-Polling); die App
  aktualisiert stattdessen manuell (siehe "Datenaktualisierung").
- **Welche Geräte/Funktionen in v1:** alle über `/devices` gelieferten
  Geräte (Shelly und go-e), rein lesend – keine Steuerung.
- **Login:** kein Nutzer-Login. Das Backend kennt nur ein einziges,
  geteiltes API-Konto (HTTP Basic Auth, siehe `SecurityConfig`). Es sind
  aktuell keine unterschiedlichen Nutzerkonten geplant.

## Nicht im Scope (v1)

Diese Punkte aus dem ursprünglichen Issue entfallen für die
read-only-Erstversion, weil dem Backend die zugehörigen Daten/Endpunkte
fehlen oder sie Schreibzugriff voraussetzen:

- **Szenen/Automationen** – kein Domain-Modell/keine API im Backend
  vorhanden.
- **Gerätesteuerung** (Schalten, Laden starten/stoppen, Limits setzen) –
  das Backend bietet dafür aktuell keine Endpunkte.
- **Bulk-WLAN-Update / manueller Sync-Trigger**
  (`POST /devices/wifi/bulk-update`, `POST /sync/{vendor}`) – Schreib-
  Endpunkte, für eine reine Anzeige-App nicht relevant.
- **Push-Benachrichtigungen**, **Companion-Watch-App** – siehe oben.

## Screens & Navigation

Grundgerüst: `NavigationSplitView` mit drei Bereichen (Sidebar, Content,
Detail) auf iPad/Mac; auf iPhone kollabiert die Sidebar zu einer
Tab-Leiste (Geräte / Räume / Einstellungen), Content/Detail werden über
Stack-Navigation gepusht.

- **Geräteübersicht** – Liste aller Geräte, gruppiert nach Raum, mit
  Name, Hersteller-Icon, Online-Status. Filter nach Hersteller
  (Shelly/go-e).
- **Räume/Standorte** – Standorte mit ihren Räumen/Zonen und
  Geräteanzahl je Raum.
- **Gerätedetail** – Name, Hersteller, Typ, Raum, Standort,
  Online-Status, Zeitpunkt der letzten Synchronisierung, sowie
  WLAN-Zuordnung (Primär/Backup-Netzwerk + Sync-Status).
- **Einstellungen** – Verbindungsinfo (Server, angemeldet als), Zeitpunkt
  der letzten Aktualisierung + manueller Refresh, WLAN-Netzwerke je
  Standort (nur Anzeige), App-Version.

Wireframes (statische Mockups, iPhone- und iPad/Mac-Layout) sind als
Design-Canvas dokumentiert:
https://claude.ai/code/artifact/d1bf4ad5-d3da-499f-ab59-484e9cd1838f

## API-Anbindung

| Screen | Endpunkt(e) |
|---|---|
| Geräteübersicht | `GET /devices` (optional gefiltert nach `locationId`/`zoneId`/`vendor`) |
| Räume/Standorte | `GET /locations`, `GET /locations/{id}/zones` |
| Gerätedetail | Basisdaten aus der geladenen `/devices`-Liste; WLAN-Zuordnung über `GET /devices/{vendorDeviceId}/wifi` |
| Einstellungen → WLAN-Netzwerke | `GET /locations/{id}/wifi-networks` je Standort |

Es werden für v1 ausschließlich `GET`-Endpunkte verwendet.

## Auth-Flow

Da es kein Nutzer-Login gibt, wird aus dem "Login" ein einmaliger
**Setup-Screen** statt eines wiederkehrenden Anmeldevorgangs:

1. Beim ersten Start: Formular für Server-URL und Basic-Auth-Zugangsdaten
   (Username/Passwort).
2. Verifikation per Testaufruf (`GET /locations`); bei `401` Fehlermeldung
   im Formular, bei Erfolg Ablage der Zugangsdaten im **Keychain**
   (`kSecClassInternetPassword`, an die Server-URL gebunden).
3. Über iCloud-Keychain-Synchronisierung sind die Zugangsdaten auf
   iPhone, iPad und Mac automatisch verfügbar, ohne erneute Eingabe je
   Gerät.
4. Bei jedem Start werden die Zugangsdaten aus dem Keychain gelesen und
   als `Authorization: Basic ...`-Header an alle Requests angehängt. Kein
   Token-Refresh nötig, da Basic Auth statisch ist.
5. Ein `401` zur Laufzeit (z. B. Passwort serverseitig geändert) führt
   zurück zum Setup-Screen mit Fehlerhinweis.

**Bewusst nicht verwendet:** `Settings.bundle` (iOS-Systemeinstellungen).
Zugangsdaten dort liegen unverschlüsselt in `UserDefaults` und wären
auf macOS ohnehin nicht abbildbar, da es dort kein Äquivalent zur
iOS-Einstellungen-App gibt. Server-URL/Username können optional zusätzlich
in einem eigenen In-App-Einstellungen-Screen editierbar sein
(unkritischer Wert, `UserDefaults` ausreichend) – das Passwort bleibt in
jedem Fall ausschließlich im Keychain.

## Datenaktualisierung

- Laden beim App-Start.
- Manuelles Neuladen: Pull-to-Refresh auf iPhone/iPad-Listen, expliziter
  Refresh-Button in der Mac-Toolbar (keine Pull-Geste unter macOS).
- Kein Caching zwischen Sessions in v1 (Datenmenge klein) – einfacher
  In-Memory-Zustand, der bei jedem Start-/manuellen Refresh vollständig
  neu befüllt wird.

## Fehler-/Leerzustände

- Server nicht erreichbar → Vollbild-Hinweis mit "Erneut versuchen"
  (kein Fallback auf zwischengespeicherte Daten in v1).
- Leere Geräte-/Raumliste → Hinweistext statt leerer Liste.
- Gerät ohne WLAN-Zuordnung (leere Antwort von
  `/devices/{id}/wifi`) → Abschnitt "WLAN-Zuordnung" im Detail
  ausblenden statt Fehler anzuzeigen.

## Nicht-Ziele (Folge-Issues)

- Gerätesteuerung (Schalten, Laden starten/stoppen, Limits setzen).
- Szenen/Automationen – setzt ein neues Backend-Domain-Modell voraus.
- Push-Benachrichtigungen – setzt Push-Infrastruktur im Backend voraus.
- Companion-Watch-App.
- Nutzerkonten/differenzierte Logins – aktuell nicht geplant, würde eine
  Erweiterung der Backend-Auth (`SecurityConfig`) voraussetzen.
