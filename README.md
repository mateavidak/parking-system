# Parking System

Web application for managing parking sessions and online payments, developed as part of the Electronic Payment Systems course.

The system allows users to select parking zones, manage vehicles, pay for parking and extend active parking sessions. Payments are processed through a separate Payment Service Provider (PSP).

## Sistem

| Sistem | Komponente | Uloga |
|---|---|---|
| Online parking | `parking-backend`, `parking-frontend`, baza `parking-db` | izbor zone, vozila, plaćanje i produžavanje parking sesije |
| PSP (Payment Service Provider) | `psp-backend`, `psp-frontend`, baza `psp-db` | potpuno odvojen sistem: stranica za izbor načina plaćanja i PSP dashboard; plugini CARD i QR rade unutar `psp-backend`-a i pozivaju banku |
| Banka (Acquirer) | `bank-backend`, baza `bank-db` | plaćanje karticom i QR kodom (frontend banke se pravi kasnije) |
| PayPal plugin | `paypal-service`, baza `paypal-db` | REMOTE plugin PSP-a (PayPal sandbox), bez frontenda |
| Kripto plugin | `crypto-service`, baza `crypto-db` | REMOTE plugin PSP-a (blockchain testnet), bez frontenda |

Sva komunikacija ide preko HTTPS-a sa sertifikatima koje izdaje lokalni CA.

## Komponente i portovi

| Komponenta | Port | DB kontejner | DB port | DB ime |
|---|---|---|---|---|
| parking-backend | 8443 | parking-db | 5433 | parking_db |
| psp-backend | 8444 | psp-db | 5434 | psp_db |
| bank-backend | 8445 | bank-db | 5435 | bank_db |
| paypal-service | 8446 | paypal-db | 5436 | paypal_db |
| crypto-service | 8447 | crypto-db | 5437 | crypto_db |
| parking-frontend | 4201 | – | – | – |
| psp-frontend | 4202 | – | – | – |

Korisnici, lozinke i sve env varijable su u [docs/KONVENCIJE.md](docs/KONVENCIJE.md) i [infra/.env.example](infra/.env.example).

## Preduslovi

- Windows + Git Bash
- JDK 21 (`java -version`)
- Node.js 24.22.3 (`node -v`, videti `.nvmrc`)
- Docker Desktop (`docker info`)
- OpenSSL (dolazi uz Git Bash)

Spring Boot 4.2.0 i Angular 22.3.0 se ne instaliraju posebno, nego dolaze preko Maven Wrapper-a i `npm install`.

## Poverenje u lokalni CA (jednom po računaru)

Browser veruje HTTPS sertifikatima servisa tek kada je lokalni CA (`infra/certs/out/ca.crt`) među poverljivim sertifikatima Windows-a. Bez toga Chrome odbija pozive ka backendu (`net::ERR_CERT_AUTHORITY_INVALID`), a frontend prikazuje „Server nije dostupan”. Provera sertifikata se nikad ne isključuje.

1. Generisanje sertifikata (postojeći CA se zadržava; novi se pravi samo uz `--force`):
   ```bash
   bash infra/certs/generate-certs.sh
   ```
2. Dodavanje CA u Trusted Root store trenutnog korisnika (bez administratorskih prava; u prozoru koji Windows prikaže klikni **Yes**):
   ```bash
   bash infra/certs/trust-ca-windows.sh
   ```
   Ponovno pokretanje ne pravi duplikat („CA je već dodat”). Uklanjanje: `bash infra/certs/untrust-ca-windows.sh`.
3. Potpuno zatvori Chrome (sve prozore) i ponovo ga otvori.

Svaki računar ima svoj CA, pa se skripta pokreće na svakom računaru i ponovo posle svakog novog CA (`generate-certs.sh --force` ili novi `ca.crt`).

**Provera:** otvori https://localhost:8444/actuator/health u Chrome-u. Stranica mora da se otvori bez upozorenja i da prikaže `"status":"UP"`.

## Pokretanje (jedan računar)

Sve komande se pokreću iz korena repozitorijuma, u Git Bash-u.

1. Generisanje sertifikata (lokalni CA i sertifikati za sve komponente):
   ```bash
   bash infra/certs/generate-certs.sh
   ```
2. Poverenje u lokalni CA (jednom po računaru): `bash infra/certs/trust-ca-windows.sh`, videti [Poverenje u lokalni CA](#poverenje-u-lokalni-ca-jednom-po-računaru). Firefox: [infra/certs/README.md](infra/certs/README.md).
3. Lokalna konfiguracija:
   ```bash
   cp infra/.env.example infra/.env
   ```
4. Pokretanje baza:
   ```bash
   docker compose -f infra/docker-compose.yml up -d
   ```
5. Backendi, svaki u svom terminalu, iz foldera servisa:
   ```bash
   cd bank-backend && ./run-local.sh      # Windows cmd: run-local.cmd
   ```
6. Frontendi, iz foldera frontenda:
   ```bash
   cd psp-frontend && npm install && npm start
   ```
7. Provera:
   ```bash
   curl --cacert infra/certs/out/ca.crt https://localhost:<port>/actuator/health
   ```
   U Git Bash-u na Windows-u dodaj `--ssl-no-revoke`, jer Schannel inače traži proveru opoziva koju lokalni CA ne podržava. Očekivani odgovor je `{"status":"UP",...}`.

## Pokretanje na dva računara

| Računar 1 | Računar 2 |
|---|---|
| parking-frontend, parking-backend, parking-db | psp-frontend, psp-backend, psp-db |
| bank-backend, bank-db | paypal-service + paypal-db, crypto-service + crypto-db |

1. Na oba računara u `infra/.env` postavi `EXTRA_SANS` na IP adrese oba računara, npr. `EXTRA_SANS=192.168.1.10,192.168.1.11`.
2. Koristi **isti CA na oba računara**: sertifikate generiše jedan član tima, pa `infra/certs/out/` prenese na drugi računar (ili samo `ca.crt` i `ca.key`, posle čega se skripta pokrene bez `--force`). Na oba računara `ca.crt` treba dodati u trust store.
3. U `infra/.env` URL-ove komponenti na drugom računaru zameni IP adresom tog računara, npr. na Računaru 1 `PSP_BACKEND_URL=https://192.168.1.11:8444` i `PSP_FRONTEND_URL=https://192.168.1.11:4202`, a na Računaru 2 `PARKING_BACKEND_URL=https://192.168.1.10:8443` i `BANK_BACKEND_URL=https://192.168.1.10:8445`. Ako se frontend otvara preko IP adrese, dopuni i `*_CORS_ALLOWED_ORIGINS`.
4. Na svakom računaru pokreni samo svoje baze (npr. `docker compose -f infra/docker-compose.yml up -d parking-db bank-db`) i svoje servise. U firewall-u dozvoli dolazne veze na portove servisa.

## Dokumentacija

- [Konvencije projekta](docs/KONVENCIJE.md): verzije, portovi, env varijable, šabloni, rečnik, Flyway, Git
- Arhitektura: [komponente](docs/dizajn/arhitektura/komponente.svg), [deployment](docs/dizajn/arhitektura/deployment.svg)
- PSP: [ER model](docs/dizajn/psp/er-psp.svg), [SD-01](docs/dizajn/psp/SD-01-inicijalizacija-placanja.svg), [SD-10](docs/dizajn/psp/SD-10-registracija-klijenta-i-prijava.svg), [SD-11](docs/dizajn/psp/SD-11-nacini-placanja-i-plugini.svg)
- Banka: [ER model](docs/dizajn/banka/er-banka.svg), [SD-02](docs/dizajn/banka/SD-02-placanje-karticom.svg)
- Parking: [ER model](docs/dizajn/parking/er-parking.svg), [SD-06](docs/dizajn/parking/SD-06-potvrda-placanja-i-aktivacija.svg), [SD-07](docs/dizajn/parking/SD-07-produzenje-parking-sesije.svg), [SD-08](docs/dizajn/parking/SD-08-obavestenje-pred-istek.svg)
- Plugini: [ER PayPal](docs/dizajn/plugini/er-paypal.svg), [ER kripto](docs/dizajn/plugini/er-kripto.svg), [SD-03](docs/dizajn/plugini/SD-03-placanje-qr-kodom.svg), [SD-04](docs/dizajn/plugini/SD-04-placanje-paypalom.svg), [SD-05](docs/dizajn/plugini/SD-05-placanje-kriptovalutom.svg), [SD-09](docs/dizajn/plugini/SD-09-refundacija.svg)
- [Sertifikati](infra/certs/README.md)
