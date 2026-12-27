-- Sample data for dm_pricing. Orders 1–4 and customers 1–4 match the other sample files;
-- category 2 = shellfish, product 3 = sea-bass in the dm_catalog sample.
SELECT EXISTS (SELECT 1 FROM coupon_redemptions) AS already_loaded \gset
\if :already_loaded
\echo dm_pricing sample data already present, skipping
\quit
\endif

INSERT INTO tax_rates (tax_class, rate_percent, valid_during) VALUES
  ('exempt', 0.00, daterange('2018-09-01', '2024-01-01')),
  ('sst',    5.00, daterange('2018-09-01', '2024-03-01'));

INSERT INTO coupon_translations (coupon_id, language_code, title, label)
SELECT c.id, t.lang, t.title, t.label
  FROM (VALUES ('SAVE10','ms','Diskaun 10%. Penjimat Mingguan','10% diskaun untuk bakul anda'),
               ('SAVE10','zh','九折 · 每周优惠','购物篮九折'),
               ('FRESH5','ms','Diskaun RM5. Pilihan Segar','RM5 diskaun untuk pesanan melebihi RM40')) AS t(code, lang, title, label)
  JOIN coupons c ON c.code = t.code;

INSERT INTO coupon_redemptions (coupon_id, order_id, customer_id, discount_amount, status, created_at)
SELECT c.id, r.order_id, r.customer_id, r.amount, r.status, r.at::timestamptz
  FROM (VALUES ('SAVE10', 1, 1, 7.38, 'committed', '2026-11-14 10:02+08'),
               ('FRESH5', 2, 2, 5.00, 'committed', '2026-11-20 19:45+08'),
               ('SAVE10', 4, 1, 4.89, 'released',  '2026-11-22 09:10+08')) AS r(code, order_id, customer_id, amount, status, at)
  JOIN coupons c ON c.code = r.code;

INSERT INTO promotions (slug, name, badge, promotion_type, percent_off, amount_off, min_spend, buy_quantity, get_quantity, category_id, starts_at, ends_at) VALUES
  ('flash-shellfish', 'Flash sale: 15% off shellfish', '-15% Flash',   'percent',   15.00, NULL,  0.00,   NULL, NULL, 2,    '2026-11-18 00:00+08', '2026-12-01 00:00+08'),
  ('bogo-sea-bass',   'Buy 2 sea bass, get 1 free',    'Buy 2 get 1',  'bxgy',      NULL,  NULL,  0.00,   2,    1,    NULL, '2026-11-20 00:00+08', '2026-12-20 00:00+08'),
  ('spend-150',       'RM15 off when you spend RM150', 'RM15 off',     'threshold', NULL,  15.00, 150.00, NULL, NULL, NULL, '2026-11-01 00:00+08', '2027-01-01 00:00+08');

INSERT INTO promotion_products (promotion_id, product_id)
SELECT p.id, x.product_id
  FROM (VALUES ('bogo-sea-bass', 3), ('spend-150', 1), ('spend-150', 2)) AS x(slug, product_id)
  JOIN promotions p ON p.slug = x.slug;

INSERT INTO promotion_translations (promotion_id, language_code, name, badge)
SELECT p.id, t.lang, t.name, t.badge
  FROM (VALUES ('flash-shellfish','ms','Jualan kilat: 15% diskaun kerang-kerangan','-15% Kilat'),
               ('flash-shellfish','zh','限时特卖：贝类海鲜85折','限时85折'),
               ('bogo-sea-bass','ms','Beli 2 siakap, percuma 1','Beli 2 percuma 1')) AS t(slug, lang, name, badge)
  JOIN promotions p ON p.slug = t.slug;

INSERT INTO quote_snapshots (quote_id, order_id, customer_id, quote_body, created_at) VALUES
  ('b9f6a1c2-3d4e-4f50-8a1b-2c3d4e5f6071', 1, 1, '{"subtotal":73.80,"coupon":"SAVE10","discount":7.38,"shipping":8.00,"sst":0,"total":74.42}', '2026-11-14 10:01+08'),
  ('c0a7b2d3-4e5f-4061-9b2c-3d4e5f607182', 2, 2, '{"subtotal":64.00,"coupon":"FRESH5","discount":5.00,"promotions":9.60,"shipping":12.00,"total":61.40}', '2026-11-20 19:44+08'),
  ('d1b8c3e4-5f60-4172-8c3d-4e5f60718293', 3, 3, '{"subtotal":37.80,"sst":1.89,"shipping":0,"total":39.69}', '2026-11-22 18:20+08');
