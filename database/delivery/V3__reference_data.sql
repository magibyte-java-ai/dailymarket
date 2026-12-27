-- Production reference data from the prototype's delivery settings
-- (zones A–D, fees, slots, holidays, handling options, pickup stores, locations).

INSERT INTO delivery_settings (id, booking_window_days, order_cutoff_hour, express_cutoff_hour, special_days_ahead)
VALUES (1, 45, 14, 16, 7);

INSERT INTO delivery_methods (code, method_group, name, description, base_fee, free_delivery_threshold, sort_order) VALUES
  ('standard',  'delivery', 'Normal Delivery',    'Penghantaran Biasa · next day, 9 am – 6 pm · free over RM168', 12.00, 168.00, 1),
  ('express',   'delivery', 'Express Delivery',   'Ekspres · same day, within 4 hours (order before 4 pm)',        30.00, NULL,   2),
  ('scheduled', 'delivery', 'Scheduled Delivery', 'Penghantaran Berjadual · pick a date and a morning or afternoon window', 14.00, NULL, 3),
  ('special',   'delivery', 'Special Delivery',   'Penghantaran Khas · your chosen date and 2-hour slot, with handling requests', 20.00, NULL, 4),
  ('pickup',    'collect',  'Self Pickup',        'Ambil Sendiri @DM Ara Damansara',                                0.00, NULL,   5);

INSERT INTO delivery_zones (code, name, areas, free_delivery_threshold, lead_days) VALUES
  ('A', 'KL City Centre',         'KLCC, Bukit Bintang, Chow Kit, Bangsar, Brickfields, Mont Kiara',                       120.00, 1),
  ('B', 'Greater Kuala Lumpur',   'Sentul, Kepong, Setapak, Wangsa Maju, Cheras, Bukit Jalil, Old Klang Road, TTDI',       150.00, 1),
  ('C', 'Petaling Jaya & Subang', 'Petaling Jaya, Damansara, Ara Damansara, Subang Jaya, Puchong',                         168.00, 1),
  ('D', 'Outer Klang Valley',     'Shah Alam, Klang, Kajang, Bangi, Seri Kembangan, Rawang, Ampang, Putrajaya, Cyberjaya', 250.00, 2);

INSERT INTO delivery_zone_days (zone_id, weekday)
SELECT z.id, d.weekday
  FROM (VALUES ('A',0),('A',1),('A',2),('A',3),('A',4),('A',5),('A',6),
               ('B',1),('B',2),('B',3),('B',4),('B',5),('B',6),
               ('C',1),('C',2),('C',3),('C',4),('C',5),('C',6),
               ('D',2),('D',4),('D',6)) AS d(zone_code, weekday)
  JOIN delivery_zones z ON z.code = d.zone_code;

-- Prototype ranges are inclusive [a, b]; stored half-open [a, b+1).
INSERT INTO zone_postcode_ranges (zone_id, postcode_range)
SELECT z.id, r.postcode_range::int4range
  FROM (VALUES ('A','[50000,51000)'),('A','[55000,56000)'),('A','[59000,60000)'),
               ('B','[51000,55000)'),('B','[56000,59000)'),('B','[60000,61000)'),
               ('C','[46000,48000)'),
               ('D','[40000,46000)'),('D','[48000,49000)'),('D','[62000,64000)'),('D','[68000,69000)')) AS r(zone_code, postcode_range)
  JOIN delivery_zones z ON z.code = r.zone_code;

INSERT INTO zone_method_fees (zone_id, delivery_method_id, fee)
SELECT z.id, m.id, f.fee
  FROM (VALUES ('A','standard',8.00),('A','express',18.00),('A','scheduled',10.00),('A','special',15.00),('A','pickup',0.00),
               ('B','standard',10.00),('B','express',25.00),('B','scheduled',12.00),('B','special',18.00),('B','pickup',0.00),
               ('C','standard',12.00),('C','express',30.00),('C','scheduled',14.00),('C','special',20.00),('C','pickup',0.00),
               ('D','standard',18.00),                       ('D','scheduled',20.00),('D','special',28.00),('D','pickup',0.00)) AS f(zone_code, method_code, fee)
  JOIN delivery_zones z ON z.code = f.zone_code
  JOIN delivery_methods m ON m.code = f.method_code;

INSERT INTO time_slots (delivery_method_id, label, starts_at, ends_at, sort_order)
SELECT m.id, s.label, s.starts_at::time, s.ends_at::time, s.sort
  FROM (VALUES ('scheduled','Morning (9 am – 1 pm)','09:00','13:00',1), ('scheduled','Afternoon (1 pm – 6 pm)','13:00','18:00',2),
               ('special','8 am – 10 am','08:00','10:00',1), ('special','10 am – 12 pm','10:00','12:00',2),
               ('special','12 pm – 2 pm','12:00','14:00',3), ('special','2 pm – 4 pm','14:00','16:00',4),
               ('special','4 pm – 6 pm','16:00','18:00',5), ('special','6 pm – 8 pm','18:00','20:00',6),
               ('pickup','10am – 12pm','10:00','12:00',1), ('pickup','12pm – 2pm','12:00','14:00',2),
               ('pickup','2pm – 4pm','14:00','16:00',3), ('pickup','4pm – 6pm','16:00','18:00',4),
               ('pickup','6pm – 8pm','18:00','20:00',5)) AS s(method_code, label, starts_at, ends_at, sort)
  JOIN delivery_methods m ON m.code = s.method_code;

INSERT INTO blackout_dates (blackout_date, blackout_type, reason) VALUES
  ('2026-12-25', 'holiday', 'Christmas Day'),
  ('2027-01-01', 'holiday', 'New Year''s Day'),
  ('2026-12-08', 'closure', 'Stocktake: no deliveries');

INSERT INTO handling_options (code, name, sort_order) VALUES
  ('clean', 'Clean, scale & cut',     1),
  ('ice',   'Extra ice packs',        2),
  ('call',  'Call before arrival',    3),
  ('gift',  'Festive / gift packing', 4);

INSERT INTO pickup_stores (code, inventory_store_id, name, address, opening_hours, location) VALUES
  ('mont-kiara',    1, 'DailyMart Mont Kiara',    'D-G-08, 10 Mont Kiara, 50480 Kuala Lumpur, Malaysia',    'Mon – Sun, 10am – 8pm', point(101.6505, 3.1688)),
  ('ara-damansara', 2, 'DailyMart Ara Damansara', 'D-G-08, 10 Ara Damansara, 47301 Petaling Jaya, Malaysia', 'Mon – Sun, 10am – 8pm', point(101.5794, 3.1166));

INSERT INTO locations (name, area, postcode, is_popular) VALUES
  ('Mont Kiara','Kuala Lumpur','50480',true), ('Mont'' Kiara Bayu','Kuala Lumpur','50480',false),
  ('Mont'' Kiara International School','Kuala Lumpur','50480',false), ('One Mont Kiara','Kuala Lumpur','50480',false),
  ('Sri Hartamas','Kuala Lumpur','50480',true), ('Tropicana','Petaling Jaya','47410',true),
  ('Bangsar','Kuala Lumpur','59100',true), ('KLCC','Kuala Lumpur','50088',false),
  ('Bukit Bintang','Kuala Lumpur','55100',false), ('Brickfields','Kuala Lumpur','50470',false),
  ('Cheras','Kuala Lumpur','56000',false), ('Kepong','Kuala Lumpur','52100',false),
  ('Setapak','Kuala Lumpur','53300',false), ('Wangsa Maju','Kuala Lumpur','53300',false),
  ('Bukit Jalil','Kuala Lumpur','57000',false), ('Taman Tun Dr Ismail (TTDI)','Kuala Lumpur','60000',false),
  ('Damansara Utama','Petaling Jaya','47400',false), ('Ara Damansara','Petaling Jaya','47301',false),
  ('Subang Jaya','Selangor','47500',false), ('Puchong','Selangor','47100',false),
  ('Shah Alam','Selangor','40000',false), ('Klang','Selangor','41000',false),
  ('Kajang','Selangor','43000',false), ('Cyberjaya','Selangor','63000',false),
  ('Putrajaya','Putrajaya','62000',false), ('Ampang','Selangor','68000',false),
  ('Melaka','Melaka','75000',false), ('Johor Bahru','Johor','80000',false),
  ('George Town','Penang','10000',false), ('Ipoh','Perak','30000',false);
