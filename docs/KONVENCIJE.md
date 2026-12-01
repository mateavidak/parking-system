# Konvencije projekta



## 1. Portovi, baze i env varijable

| Komponenta | Port | Env za port | DB kontejner | DB port | DB ime | DB korisnik | DB lozinka (dev) | Prefiks |
|---|---|---|---|---|---|---|---|---|
| parking-backend | 8443 | `PARKING_BACKEND_PORT` | parking-db | 5433 | parking_db | parking_user | parking_dev_pass | `PARKING` |
| psp-backend | 8444 | `PSP_BACKEND_PORT` | psp-db | 5434 | psp_db | psp_user | psp_dev_pass | `PSP` |
| bank-backend | 8445 | `BANK_BACKEND_PORT` | bank-db | 5435 | bank_db | bank_user | bank_dev_pass | `BANK` |
| paypal-service | 8446 | `PAYPAL_SERVICE_PORT` | paypal-db | 5436 | paypal_db | paypal_user | paypal_dev_pass | `PAYPAL` |
| crypto-service | 8447 | `CRYPTO_SERVICE_PORT` | crypto-db | 5437 | crypto_db | crypto_user | crypto_dev_pass | `CRYPTO` |
| parking-frontend | 4201 | – | – | – | – | – | – | – |
| psp-frontend | 4202 | – | – | – | – | – | – | – |

- Baze (X = prefiks): `X_DB_NAME`, `X_DB_USERNAME`, `X_DB_PASSWORD`, `X_DB_PORT`, `X_DB_URL` (= `jdbc:postgresql://localhost:<DB port>/<DB ime>`).
- Adrese: `PARKING_BACKEND_URL`, `PSP_BACKEND_URL`, `BANK_BACKEND_URL`, `PAYPAL_SERVICE_URL`, `CRYPTO_SERVICE_URL`, `PARKING_FRONTEND_URL`, `PSP_FRONTEND_URL` (= `https://localhost:<port>`).
- CORS: `PARKING_CORS_ALLOWED_ORIGINS=https://localhost:4201`; `PSP_`, `BANK_`, `PAYPAL_` i `CRYPTO_CORS_ALLOWED_ORIGINS=https://localhost:4202`.
- `CERTS_DIR` (podrazumevano `../infra/certs/out`, relativno u odnosu na folder servisa), `EXTRA_SANS` (podrazumevano prazno).
- **Pravilo:** podrazumevana vrednost u `application.yml` (`${VAR:default}`) je uvek jednaka vrednosti iz tabele, pa servis radi i bez `.env` fajla.

## 2. Sertifikati

U `CERTS_DIR` se nalaze `ca.crt`, `ca.key` i za svaku komponentu `<ime>.crt` i `<ime>.key` (PEM, ključ nekriptovan, PKCS#8). SAN: `DNS:localhost`, `IP:127.0.0.1`, `DNS:<ime>` i unosi iz `EXTRA_SANS`; `extendedKeyUsage=serverAuth`. Generisanje i trust store su opisani u [infra/certs/README.md](../infra/certs/README.md).


## 3. Podela posla

**Dizajn („Dizajn sistema, model podataka i dijagram sekvenci”):**

| Deo | Sadržaj | Folderi |
|---|---|---|
| Deo 1: PSP | psp-backend, psp-frontend, model PSP baze, SD-01, SD-10, SD-11 | `psp-backend/`, `psp-frontend/`, `docs/dizajn/psp/` |
| Deo 2: Arhitektura, infrastruktura i banka | HTTPS, baze u Dockeru, konvencije, arhitektura, bank-backend, model bankine baze, SD-02 | `README.md`, `.gitignore`, `.gitattributes`, `.nvmrc`, `infra/`, `docs/KONVENCIJE.md`, `docs/dizajn/arhitektura/`, `docs/dizajn/banka/`, `bank-backend/` |
| Deo 3: Parking sistem | parking-backend, parking-frontend, model parking baze, SD-06, SD-07, SD-08 | `parking-backend/`, `parking-frontend/`, `docs/dizajn/parking/` |
| Deo 4: Plugini i alternativni načini plaćanja | paypal-service, crypto-service, njihovi modeli, SD-03, SD-04, SD-05, SD-09 | `paypal-service/`, `crypto-service/`, `docs/dizajn/plugini/` |


