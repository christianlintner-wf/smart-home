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
