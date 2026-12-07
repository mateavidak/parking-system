# psp-backend


## Env varijable

Sve imaju podrazumevanu vrednost u `application.yml`, pa servis radi i bez `.env` fajla.

| Varijabla | Podrazumevano |
|---|---|
| `PSP_BACKEND_PORT` | `8444` |
| `PSP_DB_URL` | `jdbc:postgresql://localhost:5434/psp_db` |
| `PSP_DB_USERNAME` | `psp_user` |
| `PSP_DB_PASSWORD` | `psp_dev_pass` |
| `PSP_CORS_ALLOWED_ORIGINS` | `https://localhost:4202` |
| `PSP_MASTER_KEY` | dev ključ (Base64, 32 bajta) – promeniti van razvoja |
| `PSP_API_KEY_PEPPER` | `dev-api-key-pepper-0123456789abcdef` – promeniti van razvoja |
| `PSP_JWT_SECRET` | dev ključ (Base64, 32 bajta) – promeniti van razvoja |
| `SUPER_ADMIN_USERNAME`, `SUPER_ADMIN_EMAIL`, `SUPER_ADMIN_INITIAL_PASSWORD` | `superadmin`, `superadmin@psp.local`, `SuperAdmin#2026` |
| `SPRING_PROFILES_ACTIVE` | `dev` (dev podaci: klijent PARKING i `parking-admin`) |
| `CERTS_DIR` | `../infra/certs/out` (`psp-backend.crt`, `psp-backend.key`, `ca.crt`) |
| `PARKING_BACKEND_URL`, `PSP_BACKEND_URL`, `BANK_BACKEND_URL`, `PAYPAL_SERVICE_URL`, `CRYPTO_SERVICE_URL`, `PARKING_FRONTEND_URL`, `PSP_FRONTEND_URL` | `https://localhost:<port>` |



## Plaćanje karticom – pokretanje i test

### Redosled pokretanja

1. Okruženje (iz korena repozitorijuma): `bash infra/certs/generate-certs.sh`, `cp infra/.env.example infra/.env` (ako ne postoji), `docker compose -f infra/docker-compose.yml up -d`.
2. `bank-backend`: `cd bank-backend && ./run-local.sh` (port 8445; dev podaci: prodavac i test kartice, vidi `bank-backend/README.md`).
3. `psp-backend`: `cd psp-backend && ./run-local.sh` (port 8444; dev klijent `PARKING` sa aktivnim načinima `CARD` i `QR`).
4. `psp-frontend`: `cd psp-frontend && npm start` (https://localhost:4202).
5. Ako `parking-backend` još nema endpoint za webhook, pokreni privremeni prijemnik na istom portu: `python scripts/webhook-receiver.py` (https://localhost:8443, sertifikat `parking-backend`). Prijemnik proverava potpis i ispisuje telo.

### Skripte (Git Bash, iz foldera `psp-backend`)

| Skripta | Šta radi |
|---|---|
| `bash scripts/init-test-payment.sh [iznos=240.00] [valuta=RSD]` | Inicijalizuje plaćanje kao klijent `PARKING` (Z3) i ispisuje `merchantOrderId` i `paymentUrl` |
| `bash scripts/get-payment-status.sh <merchantOrderId>` | Upit statusa kao klijent (Z3) |
| `python scripts/webhook-receiver.py` | Privremeni prijemnik webhook-a (samo dok `parking-backend` ne radi) |

Tok testa: otvori `paymentUrl` -> izaberi „Platna kartica” -> „Nastavi na plaćanje” -> na stranici banke unesi test karticu (npr. Petar: `4111 1111 1111 1111`, `Petar Petrović`, `12/29`, `605`) -> banka vraća kupca preko PSP-a na `success_url`/`failed_url`/`error_url` klijenta sa `?merchantOrderId=...` -> `get-payment-status.sh` vraća `SUCCESS`, `globalTransactionId` i `maskedPan`.

### Kako PSP obrađuje plaćanje

- `POST /api/v1/payments` kreira transakciju `CREATED` i jednokratan link `{PSP_FRONTEND_URL}/pay/{token}`, važeći 15 minuta. U bazi se čuva samo SHA-256 heš tokena. Ako isti `merchantOrderId` stigne ponovo sa istim iznosom i valutom, klijent dobija nov token (stari prestaje da važi). Drugačiji iznos ili valuta, ili transakcija koja više nije `CREATED`, daju 409.
- Checkout (`GET /api/v1/checkout/{token}`) prikazuje samo načine plaćanja aktivne i za klijenta i globalno. Izbor načina (`POST /api/v1/checkout/{token}/method`) zaključava transakciju. Plugin se uzima iz mape bean-ova `PaymentPlugin` po `code()`; za način bez plugina odgovor je 501. Ako je banka nedostupna, odgovor je 503, a transakcija ostaje `CREATED`, pa kupac može ponovo da izabere način (nov pokušaj dobija nov STAN). Ponovljen izbor istog načina vraća isti `redirectUrl`.
- Status se zaključuje **samo** iz potpisanog callback-a banke (`POST /api/v1/plugin-callbacks/CARD` ili `/QR`) ili iz upita statusa banci, nikad iz redirecta. Mapiranje statusa je RESERVED -> SUCCESS, DECLINED -> FAILED, ERROR -> ERROR, EXPIRED -> EXPIRED. Transakcija koja je već u konačnom statusu se ne menja.
- Povratak kupca (`GET /api/v1/checkout/bank-return?paymentId=`): ako je transakcija još `PENDING`, PSP odmah pita banku za status. Kupac se zatim preusmerava na URL klijenta: SUCCESS -> `success_url`, FAILED ili EXPIRED -> `failed_url`, ERROR ili i dalje PENDING -> `error_url`.
- Svaka promena statusa u istoj DB transakciji upisuje i `outbox_event`. `OutboxDispatcher` (na 5 s, `FOR UPDATE SKIP LOCKED`) šalje webhook. Posle prvog neuspelog slanja ponavlja po svakoj pauzi iz `app.payment.outbox-retry-delays` (10 s, 30 s, 1 min, 5 min, 15 min, 1 h), dakle najviše 7 pokušaja ukupno. Događaj prelazi u `FAILED` i upisuje se u audit tek kad ne uspe i poslednji pokušaj (onaj posle pauze od 1 h). Broj pokušaja se izvodi iz dužine liste, pa nova pauza u listi znači i jedan pokušaj više.
- `PaymentReconciler` radi na 60 s:
  - `CREATED` kome je istekao link -> `EXPIRED`;
  - `PENDING` starija od 2 min -> upit statusa banci;
  - `PENDING` menja status samo na osnovu odgovora banke, i posle isteka roka; dok je banka nedostupna, ostaje `PENDING` i proverava se u sledećem krugu, a ako banka odgovori da zahtev ne postoji (404), postaje `EXPIRED` kad prođe rok (`expires_at`) plus 2 min.
- PSP nikad ne prima ni ne čuva ceo PAN ni sigurnosni kod, nego samo `maskedPan` (prvih 6 i poslednje 4 cifre).

## Ugovor za klijenta (parking-backend)

### Inicijalizacija – `POST {PSP_BACKEND_URL}/api/v1/payments`

Headeri (Z3): `X-Merchant-Id` (merchant_code), `X-Api-Key`, `X-Timestamp` (Unix sekunde), `X-Nonce` (UUID, jednokratan), `X-Signature = hex(HMAC-SHA256(sharedSecret, X-Timestamp + "." + X-Nonce + "." + rawBody))`.

```json
{ "amount": 240.00, "currency": "RSD", "merchantOrderId": "<UUID>", "merchantTimestamp": "2026-12-01T12:00:00Z" }
```

Odgovor `201` (ili `200` za ponovljen nalog): `{ "pspTransactionId", "paymentUrl", "expiresAt" }`. Kupca preusmeri na `paymentUrl`. Greške se vraćaju kao ProblemDetail: `400` neispravni podaci, `401` autentifikacija, `409` nalog već postoji sa drugim iznosom ili valutom, ili klijent nema URL-ove ili aktivan način plaćanja.

### Webhook – `POST {merchant.webhook_url}` (Z4)

Headeri: `X-Event-Id`, `X-Timestamp`, `X-Signature = hex(HMAC-SHA256(sharedSecret, X-Timestamp + "." + rawBody))`.

```json
{
  "eventId": "…", "merchantOrderId": "…", "pspTransactionId": "…",
  "status": "SUCCESS | FAILED | ERROR | EXPIRED",
  "paymentMethod": "CARD", "globalTransactionId": "…", "maskedPan": "411111******1111",
  "amount": 240.00, "currency": "RSD", "occurredAt": "2026-12-01T12:00:05Z"
}
```

Klijent treba da:

- proveri potpis u konstantnom vremenu i da odbije `X-Timestamp` stariji od 300 s;
- obradi događaj idempotentno po `eventId`, jer isti događaj može stići više puta;
- odgovori `2xx` tek kad je događaj sačuvan; u suprotnom PSP ponavlja slanje.

Uslugu treba aktivirati **samo** za `SUCCESS` iz potpisanog webhook-a ili iz upita statusa. Redirect na `success_url` nije potvrda plaćanja.

### Upit statusa – `GET {PSP_BACKEND_URL}/api/v1/payments/{merchantOrderId}/status`

Headeri kao za inicijalizaciju (Z3, `rawBody = ""`). Odgovor:

```json
{ "merchantOrderId", "pspTransactionId", "status": "CREATED | PENDING | SUCCESS | FAILED | ERROR | EXPIRED",
  "paymentMethod", "globalTransactionId", "maskedPan", "amount", "currency", "updatedAt" }
```

Za `PENDING` transakciju PSP pre odgovora proverava status kod banke. Tuđa ili nepostojeća transakcija daje `404`.
Po `GLOBAL_TRANSACTION_ID` (specifikacija 6b): `GET {PSP_BACKEND_URL}/api/v1/payments/by-global-transaction/{globalTransactionId}/status`, ista autentifikacija i isti odgovor; tuđa ili nepoznata daje `404` (`bash scripts/get-payment-status.sh --gtid <id>`).
