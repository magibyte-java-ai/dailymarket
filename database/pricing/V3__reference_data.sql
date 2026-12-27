-- Production reference data: SST rates (5 % on processed food: the
-- Ready to Cook, Frozen Food and Dry Products categories) and the
-- built-in promo codes.

INSERT INTO tax_rates (tax_class, rate_percent, valid_during) VALUES
  ('exempt', 0.00, daterange('2024-01-01', NULL)),
  ('sst',    5.00, daterange('2024-03-01', NULL));

INSERT INTO coupons (code, title, label, discount_type, discount_value, min_spend, max_uses_per_customer, is_first_order_only, expires_on, is_built_in) VALUES
  ('SAVE10',    '10% Off. Weekly Saver',  '10% off your basket',                  'percent', 10.00,   0.00, 5, false, '2026-12-31', true),
  ('FRESH5',    'RM5 Off. Fresh Pick',    'RM5 off orders over RM40',             'fixed',    5.00,  40.00, 3, false, '2026-12-15', true),
  ('SEAFOOD15', '15% Off. Seafood Lover', '15% off orders over RM80',             'percent', 15.00,  80.00, 2, false, '2027-01-31', true),
  ('WELCOME20', 'RM20 Off. Welcome!',     'RM20 off your first order over RM100', 'fixed',   20.00, 100.00, 1, true,  '2026-12-31', true);
