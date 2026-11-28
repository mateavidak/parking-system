# Parking backend

Kostur parking servisa sluša na HTTPS portu 8443 i koristi PostgreSQL bazu `parking_db` na portu 5433 (kontejner `parking-db`).

Podržane su promenljive `PARKING_BACKEND_PORT`, `PARKING_DB_URL`, `PARKING_DB_NAME`, `PARKING_DB_PORT`, `PARKING_DB_USERNAME`, `PARKING_DB_PASSWORD`, `PARKING_CORS_ALLOWED_ORIGINS`, `CERTS_DIR` i adrese servisa iz zajedničkog ugovora. Podrazumevane vrednosti su u `application.yml`; ime i port baze se koriste kroz URL.

Pokretanje: `./run-local.sh` ili `run-local.cmd`. Testovi: `./mvnw test` (potrebni su Docker i sertifikati).
