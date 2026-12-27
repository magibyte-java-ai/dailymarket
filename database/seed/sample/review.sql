-- Sample data for dm_review. Products follow the dm_catalog sample (1 wild-grouper, 2 tiger-prawns, 3 sea-bass).
SELECT EXISTS (SELECT 1 FROM reviews) AS already_loaded \gset
\if :already_loaded
\echo dm_review sample data already present, skipping
\quit
\endif

INSERT INTO reviews (product_id, customer_id, order_id, author_name, rating, title, body, language_code, status, created_at) VALUES
  (1, 1, 1,    'John D.', 5, 'Very fresh',           'Very fresh, no fishy smell at all. Filleted exactly as I asked.', 'en', 'published', '2026-11-16 20:10+08'),
  (3, 1, 1,    'John D.', 4, 'Good but a bit small', 'Good quality, slightly smaller than I expected for the price.',   'en', 'published', '2026-11-16 20:14+08'),
  (2, 2, 2,    'Aina R.', 3, 'Fresh, but substituted','Prawns were fresh but I got medium instead of large.',           'en', 'published', '2026-11-25 19:30+08'),
  (1, 3, NULL, 'Ravi K.', 2, 'Smaller than expected','The grouper was smaller than the photo suggested.',               'en', 'published', '2026-11-26 08:45+08');

INSERT INTO review_replies (review_id, body, author_name, staff_member_id, created_at) VALUES
  (1, 'Thank you, John! Enjoy your meal.',                                          'DailyMarket', 3, '2026-11-17 09:00+08'),
  (2, 'Thanks for the feedback! Sizes vary a little; pick Large for bigger fish.',  'DailyMarket', 3, '2026-11-17 09:05+08'),
  (3, 'Sorry about the swap. We refunded the price difference to your card.',       'DailyMarket', 3, '2026-11-26 10:10+08');

INSERT INTO review_photos (review_id, position, image_url, width_px, height_px) VALUES
  (1, 0, 'reviews/rev-1-1.jpg', 900, 900),
  (1, 1, 'reviews/rev-1-2.jpg', 900, 675),
  (3, 0, 'reviews/rev-3-1.jpg', 900, 900);

INSERT INTO review_comments (review_id, author_type, author_id, author_name, body, created_at) VALUES
  (1, 'customer', 2, 'Aina R.',     'Did you steam it whole?',                          '2026-11-18 12:00+08'),
  (1, 'customer', 1, 'John D.',     'Yes, whole with ginger and soy. 12 minutes.',     '2026-11-18 13:20+08'),
  (3, 'staff',    3, 'DailyMarket', 'Large prawns are back in stock from Friday.',     '2026-11-26 10:12+08');

INSERT INTO review_votes (review_id, voter_key, created_at) VALUES
  (1, 'c:2',        '2026-11-18 12:01+08'),
  (1, 'c:3',        '2026-11-19 08:00+08'),
  (1, 'g:cart_7f3a','2026-11-20 21:30+08'),
  (3, 'c:1',        '2026-11-26 11:00+08');
