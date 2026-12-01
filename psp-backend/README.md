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


