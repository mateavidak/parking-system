# bank-backend

Backend banke (Acquirer): računi prodavca i kupaca, trezor kartica, zahtevi za plaćanje koje šalje PSP, stranica banke za unos kartice, rezervacija sredstava i obaveštavanje PSP-a o ishodu. Svi kupci i prodavac imaju račune u ovoj banci. Rezervacijom se kupovina završava (nema clearing & settlement).

- Paket: `rs.ac.uns.ftn.sep.bank`
- Port: **8445** (HTTPS, TLSv1.2/TLSv1.3)
- Baza: PostgreSQL 16, kontejner `bank-db`, port 5435, baza `bank_db`, korisnik `bank_user`
- Šema baze: `src/main/resources/db/migration` (V1_0 – početna šema, V2_0 – kursna lista i podaci kartice u transakciji, V2_1 – referentni kursevi; model u `docs/dizajn/banka/er-banka.svg`)

## Env varijable

Sve imaju podrazumevanu vrednost u `application.yml`, pa servis radi i bez `.env` fajla.

| Varijabla | Podrazumevano |
|---|---|
| `BANK_BACKEND_PORT` | `8445` |
| `BANK_DB_URL` | `jdbc:postgresql://localhost:5435/bank_db` |
| `BANK_DB_USERNAME` | `bank_user` |
| `BANK_DB_PASSWORD` | `bank_dev_pass` |
| `BANK_CORS_ALLOWED_ORIGINS` | `https://localhost:4202` |
| `BANK_MASTER_KEY` | dev ključ (Base64, tačno 32 bajta) – promeniti van razvoja |
| `BANK_PAN_HMAC_KEY` | `dev-bank-pan-hmac-key-0123456789` – promeniti van razvoja |
| `BANK_CVV_KEY` | `dev-bank-cvv-key-0123456789` – promeniti van razvoja |
| `SPRING_PROFILES_ACTIVE` | `dev` (dev podaci: prodavac i test kartice, `application-dev.yml`) |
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

## Plaćanje karticom

### API za PSP (Z5)

Svi pozivi nose `X-Bank-Merchant-Id`, `X-Timestamp` (Unix sekunde, prozor ±300 s) i `X-Signature = hex(HMAC-SHA256(bankHmacKey, X-Timestamp + "." + P))`, gde je `P` telo zahteva (POST) ili putanja sa query stringom (GET). Neispravan potpis, nepoznat ili suspendovan prodavac i stari timestamp daju 401 i FAILURE u `audit_log`.

| Endpoint | Opis |
|---|---|
| `POST /api/v1/payment-requests` | Tabela 2 (`bankMerchantId`, `type: CARD`, `amount`, `currency`, `stan`, `pspTimestamp`) → 201 `{paymentId, paymentUrl, expiresAt}`; isti `(bankMerchantId, stan, pspTimestamp)` → 200 sa postojećim zahtevom |
| `GET /api/v1/payment-requests/status?bankMerchantId=&stan=&pspTimestamp=` | `{status: CREATED/RESERVED/DECLINED/ERROR/EXPIRED, globalTransactionId, acquirerTimestamp, maskedPan}` |
| `GET/POST /pay/{paymentId}` | Stranica banke (Thymeleaf) za kupca |
| `GET /pay/{paymentId}/done` | Posle obrade forme: kratka poruka i preusmeravanje (meta refresh + link „Nastavi”) na PSP bank-return |
| `GET /favicon.svg`, `GET /favicon.ico` | Ikonica stranice (`.ico` → 301 na `.svg`) |

Posle obrade forme banka (posle commit-a, asinhrono, do 3 pokušaja) šalje PSP-u callback na `{PSP_BACKEND_URL}/api/v1/plugin-callbacks/CARD`, a kupca preusmerava (303) na `/pay/{paymentId}/done` (isti origin), odakle ga stranica (meta refresh, uz link „Nastavi”) šalje na `{PSP_BACKEND_URL}/api/v1/checkout/bank-return?paymentId=...`. Međukorak postoji zato što Chrome primenjuje CSP `form-action` na ceo lanac preusmerenja posle POST-a forme, a `success/failed` URL klijenta je proizvoljan. Ako callback ne uspe, PSP saznaje ishod upitom statusa. Zahtev koji niko ne iskoristi u roku od 15 minuta zakazani posao prebacuje u `EXPIRED` i o tome obaveštava PSP.

Tipovi plaćanja se biraju iz mape `tip → PaymentRequestTypeHandler` (Spring bean-ovi); QR se dodaje novim bean-om, bez izmene postojećeg koda.

### Pravila forme za plaćanje

- Na formi su oznake prihvaćenih kartica iz `app.card.brands`. Prefiks brenda je broj ili opseg `od-do`. Prihvataju se Visa (`4`), Mastercard (`51-55`, `2221-2720`) i DinaCard (`9891`), sve sa 16 cifara.
- Broj kartice se proverava Luhnovom formulom. Datum važenja mora biti u formatu `MM/YY`, a kartica ne sme biti istekla. Sigurnosni kod ima tačno 3 cifre. Ime vlasnika ima 2–150 slova i razmaka; pri poređenju se ne razlikuju velika i mala slova, a višestruki razmaci se zanemaruju.
- Jedan `paymentUrl` važi za tačno jednu transakciju i 15 minuta (tajmer na stranici). Dozvoljen je samo jedan pokušaj: zahtev se zaključava (`PESSIMISTIC_WRITE`) i označava kao iskorišćen u istoj DB transakciji u kojoj se upisuje ishod.
- Iznos se prikazuje samo kao tekst. Nije polje forme i ne šalje se formom.
- Forma je zaštićena CSRF tokenom. Stranica šalje zaglavlja CSP (`default-src 'self'; img-src 'self' data:; style-src 'self'; script-src 'self'; frame-ancestors 'none'; form-action 'self'`), `X-Frame-Options: DENY`, `Cache-Control: no-store` i `Referrer-Policy: no-referrer`. JavaScript je lokalni (`static/js/pay.js`).
- Server ponavlja svu validaciju. Neispravni podaci se odbijaju kao `DECLINED`, sa kodom razloga (`INVALID_CARD_DATA`, `EXPIRED_CARD`, `UNSUPPORTED_BRAND`, `INVALID_CVV`, `INSUFFICIENT_FUNDS`). Kupac vidi samo opštu poruku, bez informacije koje je polje pogrešno.

### Čuvanje podataka kartice

- PAN se čuva samo u tabeli `card`, envelope šifrovanjem: za svaku vrednost se pravi nov DEK, vrednost se šifruje DEK-om, a DEK master ključem `BANK_MASTER_KEY`, oba puta sa AES-256-GCM. Zapis ima oblik `v1:...:...`.
- Kartica se pronalazi preko `pan_hmac = hex(HMAC-SHA256(BANK_PAN_HMAC_KEY, PAN))`. Za prikaz se čuvaju poslednje 4 cifre. PSP dobija samo maskirani broj (`411111******1111`).
- Sigurnosni kod se **ne čuva**. Banka ga izračunava kao poslednje 3 cifre decimalnog zapisa broja `HMAC-SHA256(BANK_CVV_KEY, PAN + MM + YY)` i poredi ga sa unetim u konstantnom vremenu. PIN ne postoji.
- PAN, sigurnosni kod, ime vlasnika i datum važenja se nikad ne loguju i ne upisuju u `audit_log`. Audit sadrži samo poslednje 4 cifre i ishod.

### Rezervacija i valute

- Rezervacija je jedan atomski upit: `UPDATE account SET reserved_amount = reserved_amount + :debit ... WHERE id = :id AND balance - reserved_amount >= :debit`. Zato paralelna plaćanja sa istog računa ne mogu da prekorače stanje (pokriveno testom sa 10 paralelnih plaćanja).
- Iznos se preračunava u valutu računa kupca po kursnoj listi banke iz tabele `exchange_rate`: `iznos × kurs(od) / kurs(do)`, zaokruženo HALF_UP na 2 decimale. Početni kursevi su RSD 1, EUR 117,2 i USD 100,5. Kursevi se menjaju u bazi, ne u kodu. U `bank_transaction` se čuvaju iznos plaćanja i `debit_amount`/`debit_currency`/`exchange_rate`.

### Test kartice (samo profil `dev`)

Ovo su javni testni brojevi kartica i dev ključevi, **ne prave kartice**. Sigurnosni kod je izračunat sa dev ključem `BANK_CVV_KEY`; sa drugim ključem biće drugačiji. Računi su u RSD.

| Vlasnik | Račun (stanje) | PAN | MM/YY | Kod | Očekivani ishod |
|---|---|---|---|---|---|
| Petar Petrović | 265000000000000011 (50 000,00) | `4111111111111111` (Visa) | 12/29 | `605` | uspešno plaćanje |
| Ana Anić | 265000000000000012 (500,00) | `5555555555554444` (Mastercard) | 11/28 | `006` | nedovoljno sredstava za iznos veći od 500 RSD |
| Marko Marković | 265000000000000013 (20 000,00) | `9891234567890122` (DinaCard) | 06/30 | `325` | uspešno plaćanje |
| Jovan Jovanović | 265000000000000014 (30 000,00) | `4012888888881881` (Visa) | 01/25 | `872` | istekla kartica |

Prodavac: račun `265000000000000007` („Parking sistem d.o.o.”), `bankMerchantId` `BANK-MERCHANT-PARKING`, HMAC ključ `dev-bank-hmac-key-parking-0123456789` (u bazi šifrovan).

### Pomoćna skripta

```bash
bash scripts/create-test-payment-request.sh [iznos=240.00] [valuta=RSD]
```

Skripta šalje zahtev direktno banci (kao PSP, sa dev ključem) i ispisuje `paymentUrl`, pa se stranica banke može isprobati bez PSP-a.

### IPS QR plaćanje

Potpisani zahtev bankarskom API-ju koristi `type=QR`. Banka čuva iznos u RSD i primenjeni kurs iz tabele `exchange_rate` pri kreiranju zahteva. Vraćeni `paymentUrl` prikazuje kod i rok važenja.

Mobilni API banke koristi HTTP Basic preko HTTPS-a. U profilu `dev` nalog `petar` ima početnih 50.000 RSD, a `ana` 500 RSD. Demo lozinka za oba naloga je `ParkingDemo2026!`.

| Metoda | Putanja | Rezultat |
|---|---|---|
| GET | `/mobile/v1/me` | Ime korisnika i valuta računa |
| POST | `/mobile/v1/qr/preview` | Primalac i iznos u RSD |
| POST | `/mobile/v1/qr/pay` | Ishod rezervacije i identifikator transakcije |

Oba POST zahteva očekuju JSON polje `payload` sa skeniranim sadržajem. Banka izvodi račun platioca iz prijavljenog korisnika. Ponovljena potvrda istog naloga od istog korisnika vraća prethodni ishod. Konačni ishod dostupan je preko postojećeg bankarskog status API-ja, a banka šalje i potpisan callback na `/api/v1/plugin-callbacks/QR`. Prihvatanje tog callback-a implementira se u PSP celini.
