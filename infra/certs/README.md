# Sertifikati (lokalni CA)

Skripta `generate-certs.sh` pravi lokalni root CA i serverske sertifikate za sve komponente sistema. Izlaz je u `infra/certs/out/`, koji se ne commituje.

## Pokretanje

Iz korena repozitorijuma, u Git Bash-u:

```bash
bash infra/certs/generate-certs.sh           # koristi postojeći CA ako postoji
bash infra/certs/generate-certs.sh --force   # pravi NOV CA (svi moraju ponovo da ga dodaju u trust store)
```

Rezultat:

- `ca.crt`, `ca.key`: root CA „SEP Parking Local CA” (RSA 4096, 3 godine). Ako već postoje, ne prave se ponovo.
- `<ime>.crt` i `<ime>.key` za `parking-backend`, `psp-backend`, `bank-backend`, `paypal-service`, `crypto-service`, `parking-frontend` i `psp-frontend`: RSA 2048, PKCS#8, nekriptovan ključ, 1 godina, `extendedKeyUsage=serverAuth`. Serverski sertifikati se pri svakom pokretanju prave ponovo.
- SAN: `DNS:localhost`, `IP:127.0.0.1`, `DNS:<ime>` i unosi iz `EXTRA_SANS`.

## Rad na dva računara (`EXTRA_SANS`)

U `infra/.env` (ili kao varijablu okruženja) navedi IP adrese oba računara, odvojene zarezima. IP adrese postaju `IP:` unosi, a sve ostalo `DNS:`:

```bash
EXTRA_SANS=192.168.1.10,192.168.1.11
```

**Isti CA na oba računara:** sertifikate generiše jedan član tima, pa ceo folder `infra/certs/out/` prenese na drugi računar (USB ili deljeni folder, ne preko git-a). Druga mogućnost je da na drugi računar prenese samo `ca.crt` i `ca.key` i da tamo pokrene skriptu bez `--force`. Tada se koristi postojeći CA, a serverski sertifikati se prave ponovo.

## Dodavanje `ca.crt` u trust store

- **Windows** (terminal pokrenut kao administrator, iz korena repozitorijuma):
  ```cmd
  certutil -addstore -f "ROOT" infra\certs\out\ca.crt
  ```
- **Chrome / Edge** koriste Windows trust store, pa nije potrebno ništa dodatno (posle dodavanja restartuj browser).
- **Firefox**: Settings → Privacy & Security → Certificates → View Certificates → Authorities → Import → `ca.crt` → označi „Trust this CA to identify websites”.

## Provera

```bash
openssl verify -CAfile infra/certs/out/ca.crt infra/certs/out/bank-backend.crt
openssl x509 -in infra/certs/out/bank-backend.crt -noout -ext subjectAltName
```


