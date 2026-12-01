# paypal-service

PayPal plugin PSP-a (REMOTE). Ugovor sa PSP-om je u [docs/dizajn/plugini/plugini.md](../docs/dizajn/plugini/plugini.md).

## Lokalno pokretanje

Servis sluša na `https://localhost:8446`, a PostgreSQL 16 baza `paypal_db` u kontejneru `paypal-db` koristi lokalni port `5436`. Iz korena repozitorijuma pokrenuti `bash infra/certs/generate-certs.sh` i `docker compose -f infra/docker-compose.yml up -d paypal-db`. Iz foldera servisa pokrenuti `./run-local.sh` u Git Bash-u ili `run-local.cmd` u CMD-u.

| Promenljiva | Podrazumevana vrednost |
| --- | --- |
| `PAYPAL_SERVICE_PORT` | `8446` |
| `PAYPAL_DB_NAME` | `paypal_db` |
| `PAYPAL_DB_PORT` | `5436` |
| `PAYPAL_DB_URL` | `jdbc:postgresql://localhost:5436/paypal_db` |
| `PAYPAL_DB_USERNAME` | `paypal_user` |
| `PAYPAL_DB_PASSWORD` | `paypal_dev_pass` |
| `PAYPAL_CORS_ALLOWED_ORIGINS` | `https://localhost:4202` |
| `CERTS_DIR` | `../infra/certs/out` |

`PAYPAL_DB_NAME` i `PAYPAL_DB_PORT` koristi Docker Compose.  Adrese ostalih komponenti konfigurišu se prema [zajedničkim konvencijama](../docs/KONVENCIJE.md).

## Testovi

Pokrenuti `./mvnw test` ili `mvnw.cmd test` iz foldera servisa. Test zahteva Docker i generisane sertifikate, a PostgreSQL 16 i Flyway migracije proverava preko Testcontainers-a.
