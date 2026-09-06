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
| `SHELLY_SERVER_URI` | Shelly Cloud API base URL for the account's data center | none — must be set |
| `SYNC_INTERVAL_MS` | Device/zone/WLAN sync interval in milliseconds | `300000` (5 min) |
| `VAULT_URI` | Address of the Vault instance | none — must be set |
| `VAULT_TOKEN` | Vault token used for authentication | none — must be set |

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

This backend serves plain HTTP and HTTP Basic Auth credentials are only
base64-encoded, not encrypted, so a TLS-terminating reverse proxy is required
for any deployment reachable outside a fully trusted LAN.

## Local development (`dev` profile)

`application-dev.yml` hardcodes `api.username`/`api.password` as
`devuser`/`devpassword`, overriding the Vault-sourced values when running
with `--spring.profiles.active=dev`. This is only for local testing against
`/api/v1/**` and must never be used outside a developer's machine.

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
row in the `location` table (see `GET /api/v1/locations`). Indices must
be contiguous starting at `[0]` — Spring's property binder stops at the
first missing index and fails application startup
(`UnboundConfigurationPropertiesException`) if a later index is
configured without an earlier one. If a deployment has only one go-e
wallbox (0 or 1 wallbox per location, per the design spec), configure it
as `goe.cloud.chargers[0].*` regardless of which location it belongs to
— don't reserve an index per location. If no go-e wallbox exists at all
for a deployment, omit `goe.cloud.chargers` entirely; the sync then
reports zero go-e devices, which does not fail.

**Known limitation:** an unreachable go-e charger (offline, bad token) is
skipped for that sync cycle rather than marked offline, so a wallbox's
`is_online` flag can remain stale (`true`) after it actually goes
offline, until it successfully responds again. Treat `is_online` for a
go-e device as "last known reachable", not a live status.

## Deployment (follow-up, out of scope for this issue)

This app is intended to run as a `smarthome` container alongside a `smarthomedb`
Postgres container in the existing `wordpress-appartment-morgensonne`
podman-compose stack (analogous to the `booking`/`bookingdb` pair already
running there). That wiring — the compose service definitions, network,
volumes, and secrets — happens in that stack's own repo, not here.

This version introduces a breaking change: existing unauthenticated clients
will need Basic Auth credentials, and the Vault keys
(`spring.datasource.password`, `shelly.cloud.auth-key`, `api.username`,
`api.password`) must exist under `secret/smarthome` before deploying this
version, or the app will fail to start.
