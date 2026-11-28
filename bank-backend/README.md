# bank-backend

Backend banke (Acquirer): račun prodavca i kupaca, kartice, zahtevi za plaćanje koje šalje PSP (kartica i QR), rezervacija sredstava i obaveštavanje PSP-a o ishodu. U ovoj fazi (KT1) servis je kostur sa HTTPS-om i Flyway migracijom; funkcionalnosti dolaze kasnije.

- Paket: `rs.ac.uns.ftn.sep.bank`
- Port: **8445** (HTTPS, TLSv1.2/TLSv1.3)
- Baza: PostgreSQL 16, kontejner `bank-db`, port 5435, baza `bank_db`, korisnik `bank_user`
- Šema baze: `src/main/resources/db/migration` (V1_0 – početna šema; model u `docs/dizajn/banka/banka.md`)

## Env varijable

Sve imaju podrazumevanu vrednost u `application.yml`, pa servis radi i bez `.env` fajla.

| Varijabla | Podrazumevano |
|---|---|
| `BANK_BACKEND_PORT` | `8445` |
| `BANK_DB_URL` | `jdbc:postgresql://localhost:5435/bank_db` |
| `BANK_DB_USERNAME` | `bank_user` |
| `BANK_DB_PASSWORD` | `bank_dev_pass` |
| `BANK_CORS_ALLOWED_ORIGINS` | `https://localhost:4202` |
| `CERTS_DIR` | `../infra/certs/out` (`bank-backend.crt`, `bank-backend.key`, `ca.crt`) |
| `PARKING_BACKEND_URL`, `PSP_BACKEND_URL`, `BANK_BACKEND_URL`, `PAYPAL_SERVICE_URL`, `CRYPTO_SERVICE_URL`, `PARKING_FRONTEND_URL`, `PSP_FRONTEND_URL` | `https://localhost:<port>` |

## Pokretanje

Potrebni su pokrenuta baza `bank-db` i sertifikati u `CERTS_DIR` (vidi koreni `README.md`).

```bash
./run-local.sh        # Git Bash / Linux
run-local.cmd         # Windows cmd
```

Skripte učitavaju `../infra/.env` ako postoji. Provera:

```bash
curl --cacert ../infra/certs/out/ca.crt https://localhost:8445/actuator/health
```

U Git Bash-u na Windows-u dodaj `--ssl-no-revoke` (Schannel inače traži proveru opoziva, koju lokalni CA ne podržava).

## Testovi

```bash
./mvnw test
```

Testovi traže pokrenut Docker (Testcontainers, `postgres:16`) i sertifikate u `CERTS_DIR`. Test `contextLoads` ujedno proverava da se Flyway migracije uspešno primenjuju.
