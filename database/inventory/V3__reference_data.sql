-- Production reference data: inventory settings and the two stores.
INSERT INTO inventory_settings (id, low_stock_threshold, reservation_minutes) VALUES (1, 10, 15);

INSERT INTO stores (code, name, store_type) VALUES
  ('mont-kiara',    'DailyMart Mont Kiara',    'store'),
  ('ara-damansara', 'DailyMart Ara Damansara', 'store');
