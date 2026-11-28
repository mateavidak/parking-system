# Konvencije projekta

Zajednički ugovor tima. Svi servisi, modeli i dijagrami ga poštuju, pa delovi rađeni na odvojenim granama posle spajanja rade zajedno bez izmena.

## 1. Stack i verzije

| Stavka | Verzija |
|---|---|
| OS / shell | Windows + Git Bash |
| Java | JDK 21 |
| Spring Boot | 4.2.0 (Maven Wrapper: `mvnw`, `mvnw.cmd`) |
| Node.js | 24.22.3 (`.nvmrc`) |
| Angular | 22.3.0 (`npx @angular/cli@22.3.0`) |
| Baza | PostgreSQL 16 (`postgres:16`, Docker) |
| Dijagrami | PlantUML (`plantuml/plantuml`, Docker) |
| Ostalo | Docker Desktop |

## 2. Struktura repozitorijuma

```
parking-system/
├── parking-backend/     parking-frontend/      # parking sistem
├── psp-backend/         psp-frontend/          # PSP (CARD i QR plugini su unutar psp-backend)
├── bank-backend/                               # banka (Acquirer)
├── paypal-service/      crypto-service/        # REMOTE plugini PSP-a
├── infra/
│   ├── docker-compose.yml                      # 5 PostgreSQL baza
│   ├── .env.example                            # kopira se u infra/.env (ne commituje se)
│   └── certs/generate-certs.sh                 # lokalni CA + sertifikati → infra/certs/out/
└── docs/
    ├── KONVENCIJE.md
    └── dizajn/{arhitektura,psp,banka,parking,plugini}/
```

## 3. Portovi, baze i env varijable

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

## 4. Sertifikati

U `CERTS_DIR` se nalaze `ca.crt`, `ca.key` i za svaku komponentu `<ime>.crt` i `<ime>.key` (PEM, ključ nekriptovan, PKCS#8). SAN: `DNS:localhost`, `IP:127.0.0.1`, `DNS:<ime>` i unosi iz `EXTRA_SANS`; `extendedKeyUsage=serverAuth`. Generisanje i trust store su opisani u [infra/certs/README.md](../infra/certs/README.md).

## 5. Šablon backenda 

- Spring Initializr: maven, Java 21, Boot 4.2.0, `groupId=rs.ac.uns.ftn.sep`, paket `rs.ac.uns.ftn.sep.<parking|psp|bank|paypal|crypto>`. Zavisnosti: Web MVC, Security, Data JPA, Flyway i `flyway-database-postgresql`, Validation, Actuator, PostgreSQL, RestClient, Testcontainers PostgreSQL (test).
- Podpaketi sa `package-info.java`: `config`, `security`, `api`, `service`, `domain`, `repository`, `integration` (psp-backend dodatno `plugin`).
- `application.yml`: SSL bundle `server` (sertifikat i ključ servisa) i `client` (truststore `ca.crt`), datasource iz `X_DB_*`, `ddl-auto: validate`, Flyway, `server.ssl` sa TLSv1.2/TLSv1.3, actuator samo `health`, `app.cors.allowed-origins` i `app.services.*` URL-ovi.
- `SecurityConfig`: stateless, bez CSRF, formLogin-a i httpBasic-a; `/actuator/health` je javan, a sve ostalo traži autentifikaciju (neautorizovan zahtev dobija 401); CORS iz konfiguracije; HSTS (includeSubDomains, 1 godina).
- `HttpClientConfig`: `RestClient.Builder` sa SSL bundle-om `client`. Isključivanje provere sertifikata ili hostname-a je zabranjeno.
- Baza se definiše isključivo Flyway migracijama.
- Test `contextLoads` koristi Testcontainers sa `postgres:16`.
- `run-local.sh` / `run-local.cmd` učitavaju `../infra/.env` i pokreću `mvnw spring-boot:run`.

## 6. Šablon frontenda

- `npx @angular/cli@22.3.0 new <ime> --routing --style=scss --ssr=false --skip-git --defaults`
- `angular.json` → `serve.options`: `ssl: true`, `sslCert`/`sslKey` iz `../infra/certs/out/<ime>.*`, `port` (4201 / 4202).
- `environment.ts` i `environment.development.ts`: `apiBaseUrl = https://localhost:<port backenda>/api/v1`.
- Pokretanje: `npm install`, `npm start`.

## 7. Rečnik

**Učesnici u dijagramima:** Korisnik, ParkingFE, ParkingBE, ParkingDB, PspFE, PspBE, PspDB, BankStranica, BankBE, BankDB, BankMobile, PayPalSvc, PayPal, CryptoSvc, Blockchain, SuperAdmin, MerchantAdmin, Mail.

**Komunikacija:**

| Od → ka | Na strelici |
|---|---|
| Korisnik → FE/BE | HTTPS + JWT |
| ParkingBE → PspBE | HTTPS + API ključ + HMAC |
| PspBE → ParkingBE | HTTPS + HMAC (webhook) |
| PspBE ↔ BankBE | HTTPS + HMAC |
| PspBE ↔ PayPalSvc / CryptoSvc | HTTPS + HMAC |
| BankMobile → BankBE | HTTPS + JWT |

**API ugovori:**

| Tok | Endpoint | Sadržaj |
|---|---|---|
| Inicijalizacija (Tabela 1), ParkingBE → PspBE | `POST /api/v1/payments` | headeri: `merchantId`, `apiKey`; telo: `amount`, `currency`, `merchantOrderId` (UUID), `merchantTimestamp`. Odgovor: `pspTransactionId` (UUID), `paymentUrl` (`PSP_FRONTEND_URL/pay/{token}`), `expiresAt` (15 min). SUCCESS/FAILED/ERROR URL se ne šalju, nego ih PSP čuva po klijentu. |
| PSP → banka (Tabela 2) | `POST /api/v1/payment-requests` | `bankMerchantId`, `type` (CARD/QR), `amount`, `currency`, `stan`, `pspTimestamp`. Odgovor: `paymentId`, `paymentUrl`. |
| Status kod banke | `GET /api/v1/payment-requests/status?bankMerchantId&stan&pspTimestamp` | |
| Banka / plugin → PSP | `POST /api/v1/plugin-callbacks/{methodCode}` | `stan`, `status`, `globalTransactionId`, `acquirerTimestamp` |
| PSP → parking (webhook) | `POST /api/v1/payments/notifications` | `merchantOrderId`, `pspTransactionId`, `status`, `paymentMethod`, `globalTransactionId` |
| Status na PSP-u | `GET /api/v1/payments/{merchantOrderId}/status` | |
| PSP ↔ REMOTE plugin | `POST /api/v1/plugin/payments`, `GET /api/v1/plugin/payments/{ref}/status`, `POST /api/v1/plugin/payments/{ref}/refund` | |
| Refundacija, ParkingBE → PspBE | `POST /api/v1/payments/{merchantOrderId}/refund` | PSP refundira istim načinom plaćanja. |

**Vrednosti:**

- Načini plaćanja: `CARD`, `QR`, `PAYPAL`, `CRYPTO`.
- PSP transakcija: `CREATED`, `PENDING`, `SUCCESS`, `FAILED`, `ERROR`, `EXPIRED`, `REFUNDED`.
- Parking nalog: `CREATED`, `PAYMENT_PENDING`, `PAID`, `FAILED`, `EXPIRED`, `REFUNDED`; tip naloga: `INITIAL`, `EXTENSION`.
- Parking sesija: `ACTIVE`, `EXPIRED`.
- Platni link i forma banke važe 15 min i jednokratni su.

## 8. Konvencije modela i dijagrama

- Tabele i kolone su u `snake_case` i jednini. PK je `id UUID`. Novac je `NUMERIC(19,2)` uz `currency CHAR(3)`, a kripto iznos `NUMERIC(36,18)`. Vreme je `TIMESTAMPTZ` (UTC).
- `created_at` i `updated_at` postoje u svakoj tabeli (osim `audit_log`), a `version BIGINT` gde se red menja konkurentno. `status` je `VARCHAR(30)` uz `CHECK` sa vrednostima iz rečnika.
- Svaki sistem ima `audit_log` (append-only): `id`, `created_at`, `actor`, `action`, `entity_type`, `entity_id`, `outcome` (`SUCCESS`/`FAILURE`), `correlation_id`, `details`.
- ER dijagram odgovara migraciji 1:1.
- Dijagrami su u PlantUML-u (`.puml`), sa renderovanim `.svg` pored, u folderu dela. Sekvencni dijagram ima naslov, učesnike iz rečnika, protokol i autentifikaciju na svakoj strelici između sistema i jedan `alt` blok za neuspeh.
- Renderovanje (Git Bash, iz korena):
  ```bash
  MSYS_NO_PATHCONV=1 docker run --rm -v "$(pwd -W)/docs/dizajn/<folder>:/data" plantuml/plantuml -tsvg "/data/*.puml"
  ```

## 9. Flyway

- `V1_x` je početna šema iz dizajna (KT1).
- Funkcionalnosti dodaju migracije od `V2_0` naviše, u svom servisu:

| Servis | Funkcionalnost | Verzije |
|---|---|---|
| psp-backend | PSP Dashboard | `V2_x` |
| psp-backend | Plaćanje karticom | `V3_x` |
| bank-backend | Plaćanje karticom | `V2_x` |
| bank-backend | Plaćanje QR kodom | `V3_x` |
| parking-backend | Parking sistem | `V2_x` |

- Migracija se **ne menja** posle merge-a. Svaka izmena ide kroz novu migraciju.

## 10. Git

- Radna grana je `development`, a na `main` idu samo predate verzije.
- Grane: `feat/<naziv>` (npr. `feat/card-payment`).
- Commit poruke: `chore(setup): …`, `docs(design): …`, `feat(<servis>): …`, `fix(<servis>): …`.
- Svaka izmena ide kroz PR u `development` uz pregled bar jednog člana tima.
- Ne commituju se `infra/.env`, `infra/certs/out/` ni build izlaz (`target/`, `node_modules/`, `dist/`, `.angular/`).

## 11. Podela posla

**Dizajn („Dizajn sistema, model podataka i dijagram sekvenci”):**

| Deo | Sadržaj | Folderi |
|---|---|---|
| Deo 1: PSP | psp-backend, psp-frontend, model PSP baze, SD-01, SD-10, SD-11 | `psp-backend/`, `psp-frontend/`, `docs/dizajn/psp/` |
| Deo 2: Arhitektura, infrastruktura i banka | HTTPS, baze u Dockeru, konvencije, arhitektura, bank-backend, model bankine baze, SD-02 | `README.md`, `.gitignore`, `.gitattributes`, `.nvmrc`, `infra/`, `docs/KONVENCIJE.md`, `docs/dizajn/arhitektura/`, `docs/dizajn/banka/`, `bank-backend/` |
| Deo 3: Parking sistem | parking-backend, parking-frontend, model parking baze, SD-06, SD-07, SD-08 | `parking-backend/`, `parking-frontend/`, `docs/dizajn/parking/` |
| Deo 4: Plugini i alternativni načini plaćanja | paypal-service, crypto-service, njihovi modeli, SD-03, SD-04, SD-05, SD-09 | `paypal-service/`, `crypto-service/`, `docs/dizajn/plugini/` |


