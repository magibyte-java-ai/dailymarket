-- Sample data for dm_care: four problem reports (one open) and three contact tickets.
-- DM-888801 was delivered 2026-11-15 15:20, DM-888802 on 2026-11-25 11:40.
SELECT EXISTS (SELECT 1 FROM claims) AS already_loaded \gset
\if :already_loaded
\echo dm_care sample data already present, skipping
\quit
\endif

INSERT INTO claims (claim_number, order_id, order_number, customer_id, customer_name, requested_resolution, note, order_delivered_at, created_at) VALUES
  ('CLM-466123', 1, 'DM-888801', 1, 'John Daily', 'wallet',   'One sea bass smelled off.',             '2026-11-15 15:20+08', '2026-11-16 09:00+08'),
  ('CLM-466124', 2, 'DM-888802', 2, 'Nur Aina',   'original', 'One pack arrived torn and leaking.',    '2026-11-25 11:40+08', '2026-11-25 18:00+08'),
  ('CLM-466125', 1, 'DM-888801', 1, 'John Daily', 'wallet',   'The grouper felt lighter than 480 g.',  '2026-11-15 15:20+08', '2026-11-16 09:10+08'),
  ('CLM-466126', 2, 'DM-888802', 2, 'Nur Aina',   'original', 'Pack weighed 470 g instead of 500 g.',  '2026-11-25 11:40+08', '2026-11-26 09:30+08');

INSERT INTO claim_items (claim_id, order_item_id, line_number, item_name, quantity, reason, amount)
SELECT c.id, i.item_id, i.line, i.name, i.qty, i.reason, i.amount
  FROM (VALUES ('CLM-466123', 2, 1, 'Whole Sea Bass',             1, 'Not fresh / spoiled', 14.40),
               ('CLM-466124', 3, 0, 'Tiger Prawns',               1, 'Damaged or leaking',             32.00),
               ('CLM-466125', 1, 0, 'Wild Grouper | Kerapu Liar', 1, 'Weight much lower than ordered',         1.80),
               ('CLM-466126', 3, 0, 'Tiger Prawns',               1, 'Weight much lower than ordered',         3.00)) AS i(claim, item_id, line, name, qty, reason, amount)
  JOIN claims c ON c.claim_number = i.claim;

INSERT INTO claim_photos (claim_id, position, image_url)
SELECT c.id, p.pos, p.url
  FROM (VALUES ('CLM-466123', 0, 'claims/CLM-466123-1.jpg'),
               ('CLM-466124', 0, 'claims/CLM-466124-1.jpg'),
               ('CLM-466124', 1, 'claims/CLM-466124-2.jpg')) AS p(claim, pos, url)
  JOIN claims c ON c.claim_number = p.claim;

INSERT INTO claim_resolutions (claim_id, decision, refund_amount, refund_destination, reply, resolved_by_staff_id, created_at)
SELECT c.id, r.decision, r.amount, r.dest, r.reply, 3, r.at::timestamptz
  FROM (VALUES ('CLM-466123', 'approved', 5.00, 'wallet',   'Sorry about that! RM5.00 is in your wallet.',             '2026-11-17 10:00+08'),
               ('CLM-466125', 'rejected', 0.00, NULL,       'Our packing scale shows 480 g; you were charged for 480 g.', '2026-11-17 10:05+08'),
               ('CLM-466126', 'approved', 3.00, 'original', 'Refunded RM3.00 to your bank account.',                   '2026-11-26 09:50+08')) AS r(claim, decision, amount, dest, reply, at)
  JOIN claims c ON c.claim_number = r.claim;

INSERT INTO contact_tickets (ticket_number, customer_id, sender_name, sender_email, message, status, assigned_staff_id, created_at) VALUES
  ('CS-20261123-0042', NULL, 'Aina',       'aina@example.com',       'Do you deliver to Cyberjaya on Sundays?',            'closed',      3,    '2026-11-23 10:15+08'),
  ('CS-20261126-0001', 1,    'John Daily', 'john.daily@example.com', 'Can I change my delivery slot for DM-888804?',       'in_progress', 3,    '2026-11-26 08:30+08'),
  ('CS-20261126-0002', NULL, 'Hafiz M.',   'hafiz@example.com',      'Do you sell live mud crabs in bulk for events?',     'new',         NULL, '2026-11-26 14:05+08');

INSERT INTO ticket_counters (ticket_date, last_number) VALUES
  ('2026-11-23', 42),
  ('2026-11-25', 17),
  ('2026-11-26', 2);
