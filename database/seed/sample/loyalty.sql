-- Sample data for dm_loyalty. John (1) ends with RM30.00 in his wallet and 1,314 points.
SELECT EXISTS (SELECT 1 FROM wallet_accounts) AS already_loaded \gset
\if :already_loaded
\echo dm_loyalty sample data already present, skipping
\quit
\endif

INSERT INTO wallet_accounts (customer_id, is_frozen) VALUES (1, false), (2, false), (3, false), (4, true);
INSERT INTO points_accounts (customer_id, tier) VALUES (1, 'silver'), (2, 'member'), (3, 'member'), (4, 'member');

-- Inserted in time order: the balance trigger checks each row against what came before.
INSERT INTO wallet_transactions (customer_id, transaction_type, amount, note, reference_type, reference_id, staff_member_id, created_at) VALUES
  (1, 'credit',    15.00, 'Sorry your delivery was late',          'staff',    'goodwill-2026-10-30', 3,    '2026-10-30 12:00+08'),
  (1, 'spend',    -10.00, 'Paid towards DM-888804',                'order',    'DM-888804',           NULL, '2026-11-22 09:10+08'),
  (1, 'restore',   10.00, 'Returned: DM-888804 was canceled',      'order',    'DM-888804',           NULL, '2026-11-22 09:40+08'),
  (1, 'referral',  10.00, 'Nur Aina completed her first order',   'referral', '1',                   NULL, '2026-11-25 11:45+08'),
  (1, 'refund',     5.00, 'Refund for problem report CLM-466123', 'claim',    'CLM-466123',          3,    '2026-11-17 10:00+08');

INSERT INTO points_transactions (customer_id, transaction_type, balance_bucket, points, note, reference_type, reference_id, expires_on, created_at) VALUES
  (1, 'earn',    'available', 1240, 'Welcome bonus + past orders',     'promotion', 'welcome-bonus', '2027-10-31', '2026-10-01 00:00+08'),
  (1, 'earn',    'pending',     74, 'Order DM-888801 placed',          'order',     'DM-888801',     NULL,         '2026-11-14 10:03+08'),
  (1, 'release', 'pending',    -74, 'Order DM-888801 delivered',       'order',     'DM-888801',     NULL,         '2026-11-15 15:20+08'),
  (1, 'release', 'available',   74, 'Order DM-888801 delivered',       'order',     'DM-888801',     '2027-11-15', '2026-11-15 15:20+08'),
  (1, 'redeem',  'available', -500, 'Used on DM-888804',               'order',     'DM-888804',     NULL,         '2026-11-22 09:10+08'),
  (1, 'restore', 'available',  500, 'Returned: DM-888804 was canceled', 'order',    'DM-888804',     NULL,         '2026-11-22 09:40+08'),
  (2, 'earn',    'pending',     61, 'Order DM-888802 placed',          'order',     'DM-888802',     NULL,         '2026-11-20 19:46+08');

INSERT INTO referral_codes (customer_id, code) VALUES (1, 'JOHNDAILY10'), (2, 'NURAINA10'), (3, 'RAVIK10');

INSERT INTO referrals (referral_code_id, referee_customer_id, status, qualifying_order_id, reward_amount, completed_at, created_at)
SELECT c.id, r.referee, r.status, r.order_id, 10.00, r.done::timestamptz, r.created::timestamptz
  FROM (VALUES ('JOHNDAILY10', 2, 'completed', 2,    '2026-11-25 11:45+08', '2026-03-04 14:20+08'),
               ('JOHNDAILY10', 4, 'joined',    NULL, NULL,                  '2026-10-30 18:05+08'),
               ('NURAINA10',   3, 'joined',    NULL, NULL,                  '2026-06-18 11:45+08')) AS r(code, referee, status, order_id, done, created)
  JOIN referral_codes c ON c.code = r.code
 ORDER BY r.created;

INSERT INTO referral_invites (referral_code_id, invitee_contact, invitee_name, status, referral_id)
SELECT c.id, i.contact, i.name, i.status, f.id
  FROM (VALUES ('JOHNDAILY10', 'nur.aina@example.com', 'Nur A.', 'completed', 2),
               ('JOHNDAILY10', '+60176543210',         'Mei L.', 'joined',    4),
               ('JOHNDAILY10', 'friend@example.com',   NULL,     'invited',   NULL)) AS i(code, contact, name, status, referee)
  JOIN referral_codes c ON c.code = i.code
  LEFT JOIN referrals f ON f.referee_customer_id = i.referee;
