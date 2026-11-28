-- Built-in payment methods. base_url of REMOTE plugins can later be changed on the PSP dashboard.

INSERT INTO payment_method (id, code, name, plugin_type, base_url, active) VALUES
    (gen_random_uuid(), 'CARD',   'Platna kartica', 'INTERNAL', NULL,                     TRUE),
    (gen_random_uuid(), 'QR',     'IPS QR kod',     'INTERNAL', NULL,                     TRUE),
    (gen_random_uuid(), 'PAYPAL', 'PayPal',         'REMOTE',   'https://localhost:8446', TRUE),
    (gen_random_uuid(), 'CRYPTO', 'Kriptovaluta',   'REMOTE',   'https://localhost:8447', TRUE);
