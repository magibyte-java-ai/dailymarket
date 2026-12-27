-- Sample data for dm_inventory. Product / variant ids follow the dm_catalog sample:
--   product 1 wild-grouper (weighed, grams pool), 2 tiger-prawns (variant 3), 3 sea-bass (variant 4), 4 herbal-chicken (variant 5)
SELECT EXISTS (SELECT 1 FROM stock_levels) AS already_loaded \gset
\if :already_loaded
\echo dm_inventory sample data already present, skipping
\quit
\endif

INSERT INTO stores (code, name, store_type) VALUES ('shah-alam-dc', 'DailyMart Shah Alam Distribution Centre', 'warehouse');

INSERT INTO stock_levels (store_id, product_id, variant_id, unit, on_hand_quantity, reserved_quantity, low_stock_threshold, bucket_count)
SELECT s.id, x.product_id, x.variant_id, x.unit, x.on_hand, x.reserved, x.low, x.buckets
  FROM (VALUES ('mont-kiara',    1, NULL::bigint, 'gram', 6000, 0,    1000, 1),
               ('mont-kiara',    2, 3,            'each', 15,   0,    NULL, 3),
               ('mont-kiara',    3, 4,            'each', 18,   0,    NULL, 1),
               ('ara-damansara', 4, 5,            'each', 18,   0,    NULL, 1),
               ('ara-damansara', 1, NULL::bigint, 'gram', 3000, 0,    1000, 1)) AS x(store_code, product_id, variant_id, unit, on_hand, reserved, low, buckets)
  JOIN stores s ON s.code = x.store_code;

-- tiger prawns are on a flash sale: their stock is split into 3 buckets
INSERT INTO stock_buckets (stock_level_id, bucket_number, on_hand_quantity)
SELECT l.id, b.n, 5 FROM stock_levels l CROSS JOIN generate_series(0, 2) AS b(n) WHERE l.variant_id = 3;

-- level_no = insertion order above: 1 grouper pool (Mont Kiara), 2 tiger prawns, 3 sea bass, 4 herbal chicken, 5 grouper pool (Ara Damansara)
-- order_item ids follow the dm_order sample: 1 grouper (DM-888801), 2 sea bass (DM-888801), 4 herbal chicken (DM-888803), 5 grouper (DM-888804)
INSERT INTO stock_reservations (stock_level_id, order_id, order_item_id, quantity, status, expires_at, created_at)
SELECT l.id, x.order_id, x.order_item_id, x.qty, x.status, x.expires::timestamptz, x.created::timestamptz
  FROM (VALUES (1, 1, 1, 500, 'committed', '2026-11-14 10:17+08', '2026-11-14 10:02+08'),
               (3, 1, 2, 2,   'committed', '2026-11-14 10:17+08', '2026-11-14 10:02+08'),
               (4, 3, 4, 2,   'committed', '2026-11-22 18:35+08', '2026-11-22 18:20+08'),
               (1, 4, 5, 550, 'released',  '2026-11-22 09:25+08', '2026-11-22 09:10+08')) AS x(level_no, order_id, order_item_id, qty, status, expires, created)
  JOIN (SELECT id, row_number() OVER (ORDER BY id) AS level_no FROM stock_levels) l ON l.level_no = x.level_no;

INSERT INTO stock_movements (stock_level_id, quantity_change, on_hand_after, reason, note, reference, staff_member_id, created_at)
SELECT l.id, x.change, x.after, x.reason, x.note, x.ref, 2, x.at::timestamptz
  FROM (VALUES (1, 6500, 6500, 'count',   'Opening stock count',              NULL,        '2026-11-01 07:00+08'),
               (1, -500, 6000, 'sale',    'Picked for order',                 'DM-888801', '2026-11-15 08:10+08'),
               (2, 15,   15,   'receive', 'Restock from supplier',            'PO-24117',  '2026-11-19 06:30+08'),
               (3, 20,   20,   'receive', 'Restock from supplier',            'PO-24108',  '2026-11-12 06:35+08'),
               (3, -2,   18,   'sale',    'Picked for order',                 'DM-888801', '2026-11-15 08:12+08')) AS x(level_no, change, after, reason, note, ref, at)
  JOIN (SELECT id, row_number() OVER (ORDER BY id) AS level_no FROM stock_levels) l ON l.level_no = x.level_no;

INSERT INTO stock_alerts (customer_id, product_id, notified_at, created_at) VALUES
  (2, 4, NULL,                  '2026-11-21 08:00+08'),
  (3, 2, '2026-11-19 07:00+08', '2026-11-17 20:15+08'),
  (1, 4, NULL,                  '2026-11-21 09:30+08');

INSERT INTO stock_alert_channels (stock_alert_id, channel)
SELECT a.id, x.channel
  FROM (VALUES (2, 4, 'email'), (2, 4, 'push'), (3, 2, 'email'), (1, 4, 'whatsapp')) AS x(customer_id, product_id, channel)
  JOIN stock_alerts a ON a.customer_id = x.customer_id AND a.product_id = x.product_id;
