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
