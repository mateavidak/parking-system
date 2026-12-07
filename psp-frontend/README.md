# psp-frontend

Frontend PSP-a (Angular 22.3.0):

- **Dashboard** (`/dashboard`): prijava lozinkom i MFA kodom.
  - Super admin: klijenti, načini plaćanja i audit log.
  - Klijent: podešavanja (URL-ovi), načini plaćanja, ključevi i transakcije.
- **Checkout** (`/pay/{token}`): kupac vidi iznos i bira jedan od aktivnih načina plaćanja.
- **Pokretanje:** `npm ci`, zatim `npm start` → https://localhost:4202

SuperAdmin na ekranu „Klijenti” može da resetuje MFA administratora klijenta (npr. izgubljen telefon), koji ga zatim ponovo podešava pri sledećoj prijavi.

- Port: **4202** (HTTPS, `https://localhost:4202`)
- Backend: `apiBaseUrl` = `https://localhost:8444/api/v1` (`src/environments/`)
- Sertifikat: `../infra/certs/out/psp-frontend.crt` i `psp-frontend.key` (podešeno u `angular.json`)

## Pokretanje

```bash
npm ci
npm start
```

Aplikacija je dostupna na `https://localhost:4202`. Ako sertifikati nisu u `../infra/certs/out`, putanje se mogu proslediti ručno:

```bash
npm start -- --ssl-cert <putanja>/psp-frontend.crt --ssl-key <putanja>/psp-frontend.key
```

Build: `npm run build`.
