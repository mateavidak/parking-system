INSERT INTO parking_zone (id, code, name, currency, created_at, updated_at) VALUES
('00000000-0000-0000-0000-000000000001','ZONA_0','Ekstra zona','RSD',now(),now()),
('00000000-0000-0000-0000-000000000002','ZONA_1','Prva zona','RSD',now(),now()),
('00000000-0000-0000-0000-000000000003','ZONA_2','Druga zona','RSD',now(),now());
INSERT INTO zone_rule (id,zone_id,min_duration_minutes,max_duration_minutes,billing_unit_minutes,charging_start_time,charging_end_time,charging_days,extension_allowed,max_extensions,created_at,updated_at) VALUES
('10000000-0000-0000-0000-000000000001','00000000-0000-0000-0000-000000000001',60,60,60,'07:00','21:00','MON-SAT',false,0,now(),now()),
('10000000-0000-0000-0000-000000000002','00000000-0000-0000-0000-000000000002',60,120,60,'07:00','21:00','MON-SAT',true,1,now(),now()),
('10000000-0000-0000-0000-000000000003','00000000-0000-0000-0000-000000000003',60,180,60,'07:00','21:00','MON-SAT',true,2,now(),now());
INSERT INTO tariff (id,zone_id,price_per_hour,currency,valid_from_time,valid_to_time,created_at,updated_at) VALUES
('20000000-0000-0000-0000-000000000001','00000000-0000-0000-0000-000000000001',120.00,'RSD','07:00','21:00',now(),now()),
('20000000-0000-0000-0000-000000000002','00000000-0000-0000-0000-000000000002',90.00,'RSD','07:00','21:00',now(),now()),
('20000000-0000-0000-0000-000000000003','00000000-0000-0000-0000-000000000003',60.00,'RSD','07:00','21:00',now(),now());
INSERT INTO parking_location (id,zone_id,name,address,created_at,updated_at) VALUES
('30000000-0000-0000-0000-000000000001','00000000-0000-0000-0000-000000000001','Lokacija ekstra zone',NULL,now(),now()),
('30000000-0000-0000-0000-000000000002','00000000-0000-0000-0000-000000000002','Lokacija prve zone',NULL,now(),now()),
('30000000-0000-0000-0000-000000000003','00000000-0000-0000-0000-000000000003','Lokacija druge zone',NULL,now(),now());
