-- Sample data for dm_delivery: drivers, shipments and slot bookings for the dm_order sample orders.
SELECT EXISTS (SELECT 1 FROM shipments) AS already_loaded \gset
\if :already_loaded
\echo dm_delivery sample data already present, skipping
\quit
\endif

INSERT INTO pickup_stores (code, inventory_store_id, name, address, opening_hours, location, is_active) VALUES
  ('shah-alam', 3, 'DailyMart Shah Alam Collection Point', 'Lot 5, Jalan Utas 15/7, Seksyen 15, 40200 Shah Alam, Selangor', 'Mon – Sat, 9am – 6pm', point(101.5310, 3.0738), false);

INSERT INTO drivers (full_name, phone, vehicle, photo_url, home_zone_id)
SELECT d.name, d.phone, d.vehicle, d.photo, z.id
  FROM (VALUES ('Ahmad Faizal', '+60123384471', 'Van · VKL 4821',  'drivers/ahmad.jpg', 'A'),
               ('Lee Wei Ming', '+60167712093', 'Van · WXY 3307',  'drivers/lee.jpg',   'B'),
               ('Suresh Nair',  '+60192248816', 'Bike · BMK 9154', NULL,                'C')) AS d(name, phone, vehicle, photo, zone_code)
  JOIN delivery_zones z ON z.code = d.zone_code;

INSERT INTO slot_capacities (zone_id, time_slot_id, delivery_date, capacity, booked_count)
SELECT z.id, t.id, s.day::date, s.capacity, s.booked
  FROM (VALUES ('B', 'scheduled', 'Morning (9 am – 1 pm)', '2026-11-25', 40, 1),
               ('C', 'pickup',    '10am – 12pm',           '2026-11-24', 30, 1),
               ('A', 'special',   '8 am – 10 am',          '2026-11-27', 8,  0)) AS s(zone_code, method_code, label, day, capacity, booked)
  JOIN delivery_zones z ON z.code = s.zone_code
  JOIN delivery_methods m ON m.code = s.method_code
  JOIN time_slots t ON t.delivery_method_id = m.id AND t.label = s.label;

INSERT INTO slot_bookings (slot_capacity_id, order_id, status, expires_at, created_at)
SELECT c.id, b.order_id, b.status, b.expires::timestamptz, b.created::timestamptz
  FROM (VALUES (2, '2026-11-25', 'confirmed', '2026-11-20 20:00+08', '2026-11-20 19:45+08'),
               (3, '2026-11-24', 'confirmed', '2026-11-22 18:35+08', '2026-11-22 18:20+08'),
               (4, '2026-11-27', 'released',  '2026-11-22 09:25+08', '2026-11-22 09:10+08')) AS b(order_id, day, status, expires, created)
  JOIN slot_capacities c ON c.delivery_date = b.day::date;

INSERT INTO shipments (order_id, order_number, tracking_number, delivery_method_id, pickup_store_id, driver_id, collection_code,
                       status, eta_from, eta_to, proof_photo_url, delivered_at, created_at)
SELECT s.order_id, s.order_number, s.tracking, m.id, ps.id, d.id, s.code, s.status,
       s.eta_from::timestamptz, s.eta_to::timestamptz, s.proof, s.delivered::timestamptz, s.created::timestamptz
  FROM (VALUES (1, 'DM-888801', 'DMX00888801', 'standard',  NULL,            'Ahmad Faizal', NULL,   'delivered',        '2026-11-15 09:00+08', '2026-11-15 18:00+08', 'proofs/DM-888801.jpg', '2026-11-15 15:20+08', '2026-11-15 08:15+08'),
               (2, 'DM-888802', 'DMX00888802', 'scheduled', NULL,            'Lee Wei Ming', NULL,   'delivered',        '2026-11-25 09:00+08', '2026-11-25 13:00+08', 'proofs/DM-888802.jpg', '2026-11-25 11:40+08', '2026-11-25 08:05+08'),
               (3, 'DM-888803', 'DMP00888803', 'pickup',    'ara-damansara', NULL,           'K7Q2', 'ready_for_pickup', '2026-11-24 10:00+08', '2026-11-24 12:00+08', NULL,                   NULL,                  '2026-11-24 09:30+08')
       ) AS s(order_id, order_number, tracking, method_code, store_code, driver, code, status, eta_from, eta_to, proof, delivered, created)
  JOIN delivery_methods m ON m.code = s.method_code
  LEFT JOIN pickup_stores ps ON ps.code = s.store_code
  LEFT JOIN drivers d ON d.full_name = s.driver
 ORDER BY s.order_id;

INSERT INTO tracking_events (shipment_id, status, title, description, created_at)
SELECT sh.id, e.status, e.title, e.description, e.at::timestamptz
  FROM (VALUES ('DMX00888801', 'packed',           'Packed',           'Your items were cut, cleaned and packed at DailyMart Mont Kiara.', '2026-11-15 08:15+08'),
               ('DMX00888801', 'out_for_delivery', 'Out for delivery', 'Ahmad Faizal (Van · VKL 4821) is on the way.',                     '2026-11-15 09:40+08'),
               ('DMX00888801', 'delivered',        'Delivered',        'Handed to John at the lobby.',                                     '2026-11-15 15:20+08'),
               ('DMP00888803', 'packed',           'Packed',           'Your order was packed at DailyMart Ara Damansara.',                '2026-11-24 09:20+08'),
               ('DMP00888803', 'ready_for_pickup', 'Ready for pickup', 'Show collection code K7Q2 at the counter.',                        '2026-11-24 09:30+08')) AS e(tracking, status, title, description, at)
  JOIN shipments sh ON sh.tracking_number = e.tracking;
