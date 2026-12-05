# Mobilna aplikacija banke

Otvori `bank-mobile` u Android Studiju i izaberi debug konfiguraciju `app`.
Potreban je Android SDK 36.1. Debug APK možeš izgraditi i komandom
`.\gradlew.bat assembleDebug` iz ovog direktorijuma.

## Lokalni demo preko USB-a

1. Pokreni banku sa profilom `dev` na HTTPS portu 8445.
2. Poveži Android telefon sa uključenim USB debugging-om i pokreni
   `adb reverse tcp:8445 tcp:8445`.
3. Instaliraj debug build i koristi adresu `https://localhost:8445`.
   Build za tu adresu dodaje poverenje u javni CA iz `infra/certs/out/ca.crt`,
   ako je prisutan pri kompilaciji. Za promenu CA potrebno je ponovo izgraditi
   APK. Release varijanta koristi sistemske CA sertifikate.
4. Prijavi se kao `petar` ili `ana` sa demo lozinkom `ParkingDemo2026!`.
   Izaberi IPS QR u PSP checkout-u, skeniraj kod sa stranice banke
   i potvrdi iznos i primaoca na telefonu.
