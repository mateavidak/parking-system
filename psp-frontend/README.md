# psp-frontend

Frontend PSP-a (Angular 22.3.0): stranica za izbor načina plaćanja (`/pay/{token}`) i PSP dashboard za administratore (SuperAdmin, MerchantAdmin). U ovoj fazi (KT1) aplikacija sadrži samo naslov i `<router-outlet>`; stranice dolaze uz funkcionalnosti.

- Port: **4202** (HTTPS, `https://localhost:4202`)
- Backend: `apiBaseUrl` = `https://localhost:8444/api/v1` (`src/environments/`)
- Sertifikat: `../infra/certs/out/psp-frontend.crt` i `psp-frontend.key` (podešeno u `angular.json`)

## Pokretanje

```bash
npm install
npm start
```

Aplikacija je dostupna na `https://localhost:4202`. Ako sertifikati nisu u `../infra/certs/out`, putanje se mogu proslediti ručno:

```bash
npm start -- --ssl-cert <putanja>/psp-frontend.crt --ssl-key <putanja>/psp-frontend.key
```

Build: `npm run build`.
