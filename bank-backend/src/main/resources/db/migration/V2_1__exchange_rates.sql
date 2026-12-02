-- Reference exchange rates of the bank (1 unit of currency = rate_to_rsd RSD).
-- Rates are changed in the database, never in code.

INSERT INTO exchange_rate (id, currency, rate_to_rsd) VALUES
    (gen_random_uuid(), 'RSD',   1.000000),
    (gen_random_uuid(), 'EUR', 117.200000),
    (gen_random_uuid(), 'USD', 100.500000);
