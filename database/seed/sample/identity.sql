-- Sample data for dm_identity (load with setup.ps1 -LoadSampleData).
-- Scenario shared by every sample file:
--   customers 1 John Daily, 2 Nur Aina, 3 Ravi Kumar, 4 Mei Ling Tan
--   staff     1 Aina Rahman (owner), 2 Kumar S. (packer), 3 Siti Zainal (support), 4 Farid Hassan (marketing)
-- Password hashes, tokens and encrypted values are placeholders, not real secrets.
SELECT EXISTS (SELECT 1 FROM users) AS already_loaded \gset
\if :already_loaded
\echo dm_identity sample data already present, skipping
\quit
\endif

INSERT INTO users (email, phone, password_hash, status, last_login_at, created_at) VALUES
  ('john.daily@example.com', '+60102486720', '$argon2id$v=19$m=65536,t=3,p=4$SAMPLE$notarealhash1', 'active',  '2026-11-23 09:55+08', '2026-01-12 09:00+08'),
  ('nur.aina@example.com',   '+60123456789', NULL,                                                   'active',  '2026-11-22 20:10+08', '2026-03-04 14:20+08'),
  ('ravi.kumar@example.com', '+60198765432', '$argon2id$v=19$m=65536,t=3,p=4$SAMPLE$notarealhash3', 'active',  '2026-11-20 08:30+08', '2026-06-18 11:45+08'),
  (NULL,                     '+60176543210', NULL,                                                   'active',  '2026-11-21 19:00+08', '2026-10-30 18:05+08');

INSERT INTO user_social_logins (user_id, provider, provider_subject) VALUES
  (1, 'google',   'google-oauth2|104558123456789012345'),
  (2, 'google',   'google-oauth2|109876543210987654321'),
  (4, 'facebook', 'fb|10223344556677889');

INSERT INTO staff_members (full_name, email, role_id, password_hash, is_active, invited_at, last_login_at)
SELECT s.full_name, s.email, r.id, s.password_hash, s.is_active, s.invited_at::timestamptz, s.last_login_at::timestamptz
  FROM (VALUES ('Aina Rahman',  'aina@dailymarket.com.my',  'owner',     '$argon2id$SAMPLE$staff1', true, '2026-01-02 09:00+08', '2026-11-23 08:15+08'),
               ('Kumar S.',     'kumar@dailymarket.com.my', 'packer',    '$argon2id$SAMPLE$staff2', true, '2026-02-10 09:00+08', '2026-11-23 06:50+08'),
               ('Siti Zainal',  'siti@dailymarket.com.my',  'support',   '$argon2id$SAMPLE$staff3', true, '2026-04-01 09:00+08', '2026-11-22 17:30+08'),
               ('Farid Hassan', 'farid@dailymarket.com.my', 'marketing', NULL,                      true, '2026-11-20 10:00+08', NULL)) AS s(full_name, email, role_code, password_hash, is_active, invited_at, last_login_at)
  JOIN roles r ON r.code = s.role_code
 ORDER BY s.invited_at;

INSERT INTO refresh_tokens (user_id, staff_member_id, family_id, token_hash, user_agent, expires_at) VALUES
  (1,    NULL, '6f1c2a9e-0b7d-4e55-9a51-2b0f7c3d8e11', digest('sample-refresh-1', 'sha256'), 'DailyMarket/2.0 (Android 15)', now() + interval '30 days'),
  (2,    NULL, '0a7e5d3c-2f1b-4c88-8d0e-5b9a6c4e2f22', digest('sample-refresh-2', 'sha256'), 'Mozilla/5.0 (iPhone)',          now() + interval '30 days'),
  (NULL, 1,    'c3b2a190-8e7f-4d6c-a5b4-1c2d3e4f5a33', digest('sample-refresh-3', 'sha256'), 'Mozilla/5.0 (Windows NT 10.0)', now() + interval '7 days');

INSERT INTO password_reset_tokens (user_id, token_hash, expires_at, used_at, created_at) VALUES
  (1, digest('sample-reset-1', 'sha256'), '2026-11-10 10:30+08', '2026-11-10 10:12+08', '2026-11-10 10:00+08'),
  (3, digest('sample-reset-2', 'sha256'), '2026-11-18 21:30+08', NULL,                  '2026-11-18 21:00+08'),
  (1, digest('sample-reset-3', 'sha256'), now() + interval '30 minutes', NULL,          now());
