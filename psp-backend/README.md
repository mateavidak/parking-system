# psp-backend

Backend PSP-a (Payment Service Provider): registracija klijenata (prodavaca), izbor i konfiguracija načina plaćanja, kreiranje PSP transakcija i registar plugina za plaćanje (CARD, QR, PAYPAL, CRYPTO). U ovoj fazi (KT1) servis je kostur sa HTTPS-om, Flyway migracijama i registrom načina plaćanja; funkcionalnosti dolaze kasnije.

- Paket: `rs.ac.uns.ftn.sep.psp`
- Port: **8444** (HTTPS, TLSv1.2/TLSv1.3)
- Baza: PostgreSQL 16, kontejner `psp-db`, port 5434, baza `psp_db`, korisnik `psp_user`
- Šema baze: `src/main/resources/db/migration` (V1_0 – šema, V1_1 – načini plaćanja)

## Env varijable

Sve imaju podrazumevanu vrednost u `application.yml`, pa servis radi i bez `.env` fajla.

| Varijabla | Podrazumevano |
|---|---|
| `PSP_BACKEND_PORT` | `8444` |
| `PSP_DB_URL` | `jdbc:postgresql://localhost:5434/psp_db` |
| `PSP_DB_USERNAME` | `psp_user` |
| `PSP_DB_PASSWORD` | `psp_dev_pass` |
| `PSP_CORS_ALLOWED_ORIGINS` | `https://localhost:4202` |
| `CERTS_DIR` | `../infra/certs/out` (`psp-backend.crt`, `psp-backend.key`, `ca.crt`) |
| `PARKING_BACKEND_URL`, `PSP_BACKEND_URL`, `BANK_BACKEND_URL`, `PAYPAL_SERVICE_URL`, `CRYPTO_SERVICE_URL`, `PARKING_FRONTEND_URL`, `PSP_FRONTEND_URL` | `https://localhost:<port>` |

## Pokretanje

Potrebni su pokrenuta baza `psp-db` i sertifikati u `CERTS_DIR`.

```bash
./run-local.sh        # Git Bash / Linux
run-local.cmd         # Windows cmd
```

Skripte učitavaju `../infra/.env` ako postoji. Provera:

```bash
curl --cacert ../infra/certs/out/ca.crt https://localhost:8444/actuator/health
```

Pri pokretanju se u logu ispisuju svi načini plaćanja iz tabele `payment_method` i rezultat health provere za REMOTE plugine (WARN „nedostupan" ako servis nije pokrenut; pokretanje se ne prekida).

## Testovi

```bash
./mvnw test
```

Testovi traže pokrenut Docker (Testcontainers, `postgres:16`) i sertifikate u `CERTS_DIR`. Test `contextLoads` ujedno proverava da se Flyway migracije uspešno primenjuju.
