# Parking backend

Servis koristi Java 21, PostgreSQL i HTTPS na portu 8443. Pripremite Docker bazu i sertifikate prema uputstvu u korenu repozitorijuma, a zatim iz ovog direktorijuma pokrenite `run-local.cmd` na Windowsu ili `./run-local.sh` na Linuxu.

Skripta učitava `infra/.env` ako postoji i, kada `SPRING_PROFILES_ACTIVE` nije zadat, bira profil `parking-local`. U tom profilu koriste se lokalne PSP dev vrednosti za merchant `PARKING`. One odgovaraju PSP dev seed-u za novog merchanta; ako je merchant u postojećoj PSP bazi već menjan ili su njegovi kredencijali rotirani, postavite odgovarajuće vrednosti ručno. Za kartično plaćanje pokrenite i PSP i banku prema zajedničkom uputstvu.

Ako `PARKING_JWT_SECRET` nije zadat u lokalnom profilu, backend generiše nasumičan ključ samo u memoriji. Restart poništava ranije tokene i zahteva ponovnu prijavu. Za stabilan ključ eksplicitno postavite Base64 vrednost od najmanje 32 nasumična bajta. Nikada ne stavljajte stvarne tajne u repozitorijum.

Ručna konfiguracija `PARKING_JWT_SECRET`, `PARKING_PSP_MERCHANT_ID`, `PARKING_PSP_API_KEY` i `PARKING_PSP_SHARED_SECRET` ima prednost nad lokalnim podrazumevanim vrednostima. Skripte, kao i ranije, učitavanjem `infra/.env` mogu nadjačati istoimene promenljive terminala. Lokalni profil ne može se kombinovati sa drugim aktivnim profilima. Van njega sve četiri vrednosti su obavezne; automatski ključ i dev PSP vrednosti nisu dostupni.

Podržane su i promenljive `PARKING_BACKEND_PORT`, `PARKING_DB_URL`, `PARKING_DB_NAME`, `PARKING_DB_PORT`, `PARKING_DB_USERNAME`, `PARKING_DB_PASSWORD`, `PARKING_CORS_ALLOWED_ORIGINS`, `CERTS_DIR` i adrese servisa iz zajedničkog ugovora. Testovi se pokreću sa `mvnw.cmd test` na Windowsu ili `./mvnw test` na Linuxu; potrebni su Docker i sertifikati.
