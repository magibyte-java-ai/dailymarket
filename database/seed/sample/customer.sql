-- Sample data for dm_customer. Customer ids match dm_identity.users (1–4);
-- product ids match the dm_catalog sample (1 wild-grouper, 2 tiger-prawns, 3 sea-bass, 4 herbal-chicken).
SELECT EXISTS (SELECT 1 FROM customer_profiles) AS already_loaded \gset
\if :already_loaded
\echo dm_customer sample data already present, skipping
\quit
\endif

INSERT INTO customer_profiles (id, full_name, display_name, preferred_language, location_name, location_area, location_postcode, substitution_preference, is_blocked, blocked_reason, created_at) VALUES
  (1, 'John Daily',   'John D.',  'en', 'Mont Kiara',    'Kuala Lumpur',  '50480', 'similar', false, NULL, '2026-01-12 09:00+08'),
  (2, 'Nur Aina',     'Aina R.',  'ms', 'Setapak',       'Kuala Lumpur',  '53300', 'call',    false, NULL, '2026-03-04 14:20+08'),
  (3, 'Ravi Kumar',   'Ravi K.',  'en', 'Ara Damansara', 'Petaling Jaya', '47301', 'refund',  false, NULL, '2026-06-18 11:45+08'),
  (4, 'Mei Ling Tan', 'Mei L.',   'zh', 'Bangsar',       'Kuala Lumpur',  '59100', 'similar', true,  'Repeated failed COD collections', '2026-10-30 18:05+08');

INSERT INTO customer_addresses (customer_id, label, recipient_name, phone, address_line1, address_line2, city, state, postcode, latitude, longitude, is_default) VALUES
  (1, 'My Home',   'John Daily',   '0102486720', 'D10, Daily Residences',        'Jalan Sri Daily 1',     'Kuala Lumpur',  'Kuala Lumpur', '50480', 3.168800, 101.650500, true),
  (1, 'Office',    'John Daily',   '0102486720', 'Level 12, Menara Daily',       'Jalan Ampang',          'Kuala Lumpur',  'Kuala Lumpur', '50450', 3.159400, 101.711200, false),
  (2, 'Rumah',     'Nur Aina',     '0123456789', 'No 8, Jalan Genting Klang 3',  'Taman Setapak Indah',   'Kuala Lumpur',  'Kuala Lumpur', '53300', 3.196100, 101.715300, true),
  (3, 'Home',      'Ravi Kumar',   '0198765432', '21, Jalan PJU 1A/3',           'Ara Damansara',         'Petaling Jaya', 'Selangor',     '47301', 3.116600, 101.579400, true);

INSERT INTO wishlist_items (customer_id, product_id, created_at) VALUES
  (1, 2, '2026-11-02 21:15+08'),
  (1, 4, '2026-11-05 08:40+08'),
  (2, 1, '2026-11-10 12:00+08'),
  (3, 3, '2026-11-12 19:30+08');

INSERT INTO consents (customer_id, purpose, is_granted, policy_version, source, created_at) VALUES
  (1, 'pdpa',      true,  'privacy-v1', 'signup',   '2026-01-12 09:00+08'),
  (1, 'marketing', false, 'privacy-v1', 'signup',   '2026-01-12 09:00+08'),
  (1, 'marketing', true,  'privacy-v2', 'checkout', '2026-11-14 10:02+08'),
  (2, 'pdpa',      true,  'privacy-v2', 'signup',   '2026-03-04 14:20+08'),
  (3, 'pdpa',      true,  'privacy-v2', 'signup',   '2026-06-18 11:45+08');

INSERT INTO cookie_consents (customer_id, device_id, allows_analytics, allows_marketing, policy_version) VALUES
  (1,    NULL,                                   true,  true,  'cookies-v1'),
  (2,    NULL,                                   true,  false, 'cookies-v1'),
  (NULL, '9b2e4f6a-1c3d-4e5f-8a7b-6c5d4e3f2a10', false, false, 'cookies-v1');

INSERT INTO notification_preferences (customer_id, topic, channel, is_enabled) VALUES
  (1, 'order', 'push',     true),
  (1, 'order', 'whatsapp', true),
  (1, 'promo', 'email',    true),
  (2, 'order', 'sms',      true),
  (3, 'stock', 'email',    true);

INSERT INTO einvoice_profiles (customer_id, buyer_name, tin_encrypted, id_number_encrypted, email, billing_address) VALUES
  (1, 'Daily Trading Sdn Bhd', convert_to('SAMPLE-ENCRYPTED:C1234567890', 'UTF8'), convert_to('SAMPLE-ENCRYPTED:202301012345', 'UTF8'), 'accounts@daily.example.com', 'D10, Daily Residences, 50480 Kuala Lumpur'),
  (2, 'Nur Aina binti Ahmad',  convert_to('SAMPLE-ENCRYPTED:IG12345678090', 'UTF8'), convert_to('SAMPLE-ENCRYPTED:900101145678', 'UTF8'), 'nur.aina@example.com', 'No 8, Jalan Genting Klang 3, 53300 Kuala Lumpur'),
  (3, 'Ravi Kumar',            convert_to('SAMPLE-ENCRYPTED:IG98765432010', 'UTF8'), convert_to('SAMPLE-ENCRYPTED:880505105432', 'UTF8'), 'ravi.kumar@example.com', '21, Jalan PJU 1A/3, 47301 Petaling Jaya');

INSERT INTO payment_cards (customer_id, gateway_token_encrypted, brand, last4, expiry_month, expiry_year, is_default) VALUES
  (1, convert_to('SAMPLE-ENCRYPTED:ipay88-token-a1', 'UTF8'), 'visa',       '4242', 8,  2028, true),
  (1, convert_to('SAMPLE-ENCRYPTED:ipay88-token-a2', 'UTF8'), 'mastercard', '5454', 2,  2027, false),
  (3, convert_to('SAMPLE-ENCRYPTED:ipay88-token-c1', 'UTF8'), 'visa',       '1881', 11, 2029, true);

INSERT INTO data_export_requests (customer_id, status, file_url, expires_at, completed_at, created_at) VALUES
  (1, 'expired', 'https://cdn.dailymarket.com.my/exports/sample-1.json', '2026-10-03 10:00+08', '2026-10-02 10:04+08', '2026-10-02 10:00+08'),
  (2, 'ready',   'https://cdn.dailymarket.com.my/exports/sample-2.json', now() + interval '7 days', now() - interval '1 hour', now() - interval '2 hours'),
  (3, 'queued',  NULL, NULL, NULL, now());

INSERT INTO customer_notes (customer_id, body, staff_member_id, staff_name, created_at) VALUES
  (1, 'Prefers morning slots.',                         3, 'Siti Zainal', '2026-09-14 11:00+08'),
  (2, 'Allergic to shellfish for her son. Call before substituting.', 3, 'Siti Zainal', '2026-11-16 15:20+08'),
  (4, 'Blocked after three failed COD collections in October.',       1, 'Aina Rahman', '2026-11-01 09:30+08');
