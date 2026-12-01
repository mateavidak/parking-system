# crypto-service

Kripto plugin PSP-a (REMOTE). Ugovor sa PSP-om je u [docs/dizajn/plugini/plugini.md](../docs/dizajn/plugini/plugini.md).

## Lokalno pokretanje

Servis sluša na `https://localhost:8447`, a PostgreSQL 16 baza `crypto_db` u kontejneru `crypto-db` koristi lokalni port `5437`. Iz korena repozitorijuma pokrenuti `bash infra/certs/generate-certs.sh` i `docker compose -f infra/docker-compose.yml up -d crypto-db`. Iz foldera servisa pokrenuti `./run-local.sh` u Git Bash-u ili `run-local.cmd` u CMD-u.

| Promenljiva | Podrazumevana vrednost |
| --- | --- |
| `CRYPTO_SERVICE_PORT` | `8447` |
| `CRYPTO_DB_NAME` | `crypto_db` |
| `CRYPTO_DB_PORT` | `5437` |
| `CRYPTO_DB_URL` | `jdbc:postgresql://localhost:5437/crypto_db` |
| `CRYPTO_DB_USERNAME` | `crypto_user` |
| `CRYPTO_DB_PASSWORD` | `crypto_dev_pass` |
| `CRYPTO_CORS_ALLOWED_ORIGINS` | `https://localhost:4202` |
| `CERTS_DIR` | `../infra/certs/out` |

`CRYPTO_DB_NAME` i `CRYPTO_DB_PORT` koristi Docker Compose. Adrese ostalih komponenti konfigurišu se prema [zajedničkim konvencijama](../docs/KONVENCIJE.md).

## Testovi

Pokrenuti `./mvnw test` ili `mvnw.cmd test` iz foldera servisa. Test zahteva Docker i generisane sertifikate, a PostgreSQL 16 i Flyway migracije proverava preko Testcontainers-a.
