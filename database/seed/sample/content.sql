-- Sample data for dm_content.
SELECT EXISTS (SELECT 1 FROM banners) AS already_loaded \gset
\if :already_loaded
\echo dm_content sample data already present, skipping
\quit
\endif

INSERT INTO banners (slug, title, body_text, cta_label, link_url, theme, image_url, is_active, starts_at, ends_at, sort_order) VALUES
  ('fresh-catch',  'Fresh catch, delivered today',  'Order before 4 pm for same-day express in KL.',   'Shop fish',      '#/shop?cat=fish', 'teal',   'banners/fresh-catch.webp',  true,  NULL, NULL, 1),
  ('weekly-deals', 'Weekly Deals up to 30% off',    'Grouper, salmon, apples and more, this week only.', 'See deals',    '#/shop?deals=1',  'orange', 'banners/weekly-deals.webp', true,  '2026-11-23 00:00+08', '2026-11-30 00:00+08', 2),
  ('newbie10',     'RM10 off your first order',     'Use NEWBIE10 on orders over RM60.',               'Start shopping', '#/shop',          'sky',    NULL,                        false, NULL, NULL, 3);

INSERT INTO banner_translations (banner_id, language_code, title, body_text, cta_label)
SELECT b.id, t.lang, t.title, t.body, t.cta
  FROM (VALUES ('fresh-catch','ms','Tangkapan segar, dihantar hari ini','Pesan sebelum 4 petang untuk ekspres hari yang sama di KL.','Beli ikan'),
               ('weekly-deals','ms','Tawaran Mingguan sehingga 30% diskaun','Kerapu, salmon, epal dan banyak lagi, minggu ini sahaja.','Lihat tawaran'),
               ('fresh-catch','zh','新鲜渔获，当天送达','下午4点前下单，吉隆坡当天快送。','选购鱼类')) AS t(slug, lang, title, body, cta)
  JOIN banners b ON b.slug = t.slug;

INSERT INTO faq_items (question, answer, sort_order) VALUES
  ('Why is my final price different?', 'Fresh items are weighed when packed; you only pay for the actual weight. We hold up to 10% extra and release or refund the difference.', 1),
  ('How do points work?',              'Earn 1 point per RM1. 100 points = RM1 off, from 500 points, up to half of your items.', 2),
  ('Can I return fresh food?',         'Fresh food can''t be returned, but report a problem within 3 days of delivery and we''ll make it right.', 3);

INSERT INTO faq_item_translations (faq_item_id, language_code, question, answer)
SELECT f.id, t.lang, t.q, t.a
  FROM (VALUES (1,'ms','Kenapa harga akhir saya berbeza?','Barang segar ditimbang semasa dibungkus; anda hanya membayar berat sebenar.'),
               (2,'ms','Bagaimana mata ganjaran berfungsi?','Dapatkan 1 mata bagi setiap RM1. 100 mata = RM1.'),
               (1,'zh','为什么最终价格不同？','生鲜商品在包装时称重，您只需按实际重量付款。')) AS t(sort, lang, q, a)
  JOIN faq_items f ON f.sort_order = t.sort;

INSERT INTO pages (slug) VALUES ('privacy'), ('terms'), ('refunds'), ('delivery');

INSERT INTO page_versions (page_id, language_code, version_number, title, body, is_current, published_by_staff_id, published_at)
SELECT p.id, 'en', v.num, v.title, v.body, v.is_current, 1, v.published::timestamptz
  FROM (VALUES ('privacy', 1, 'Privacy policy (PDPA)',  'DailyMarket Sdn Bhd respects your privacy. (version 1)', false, '2026-01-01 00:00+08'),
               ('privacy', 2, 'Privacy policy (PDPA)',  'DailyMarket Sdn Bhd respects your privacy. We collect only what we need to deliver your orders.', true, '2026-03-01 00:00+08'),
               ('terms',   1, 'Terms of use',           'By using DailyMarket you agree to these terms.', true, '2026-01-01 00:00+08'),
               ('refunds', 1, 'Returns & refunds',      'Fresh food can''t be returned, but report a problem within 3 days of delivery.', true, '2026-01-01 00:00+08'),
               ('delivery',1, 'Delivery information',   'We deliver across the Klang Valley. Order before 2 pm for next-day delivery.', true, '2026-01-01 00:00+08')) AS v(slug, num, title, body, is_current, published)
  JOIN pages p ON p.slug = v.slug;
