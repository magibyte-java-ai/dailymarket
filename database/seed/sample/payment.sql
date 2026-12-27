-- Sample data for dm_payment, matching the four dm_order sample orders.
-- Ledger per order (amounts in RM):
--   DM-888801 card    authorize 78.92 (74.42 + 4.50 weight hold) → capture 72.62 → void 6.30
--   DM-888802 FPX     authorize/capture 61.40 → refunds 4.00 (substitution), 12.00 (late fee), 3.00 (claim)
--   DM-888803 COD     nothing collected yet
--   DM-888804 e-wallet authorize/capture 44.01 → refund 44.01 (canceled)
SELECT EXISTS (SELECT 1 FROM payment_intents) AS already_loaded \gset
\if :already_loaded
\echo dm_payment sample data already present, skipping
\quit
\endif

INSERT INTO payment_intents (order_id, order_number, customer_id, payment_method, payment_provider_id, amount, weight_hold_amount,
                             status, gateway_transaction_id, paid_at, expires_at, created_at)
SELECT x.order_id, x.order_number, x.customer_id, x.method, p.id, x.amount, x.hold, x.status, x.gw, x.paid::timestamptz, x.expires::timestamptz, x.created::timestamptz
  FROM (VALUES (1, 'DM-888801', 1, 'card',    NULL,         74.42, 4.50, 'paid',               'T100001', '2026-11-14 10:03+08', '2026-11-14 10:17+08', '2026-11-14 10:02+08'),
               (2, 'DM-888802', 2, 'fpx',     'publicbank', 61.40, 0.00, 'partially_refunded', 'T100002', '2026-11-20 19:46+08', '2026-11-20 20:00+08', '2026-11-20 19:45+08'),
               (3, 'DM-888803', 3, 'cod',     NULL,         39.69, 0.00, 'cod_due',            NULL,      NULL,                  '2026-11-22 18:35+08', '2026-11-22 18:20+08'),
               (4, 'DM-888804', 1, 'ewallet', 'tng',        44.01, 4.89, 'refunded',           'T100004', '2026-11-22 09:11+08', '2026-11-22 09:25+08', '2026-11-22 09:10+08')
       ) AS x(order_id, order_number, customer_id, method, provider, amount, hold, status, gw, paid, expires, created)
  LEFT JOIN payment_providers p ON p.code = x.provider
 ORDER BY x.order_id;

INSERT INTO payment_transactions (payment_intent_id, transaction_type, amount, reference_type, reference_id, gateway_reference, created_at)
SELECT pi.id, t.ttype, t.amount, t.rtype, t.rid, t.gw, t.at::timestamptz
  FROM (VALUES ( 1, 'DM-888801', 'authorize', 78.92, 'order',        'DM-888801',  'T100001',   '2026-11-14 10:03:00+08'),
               ( 2, 'DM-888801', 'capture',   72.62, 'order',        'DM-888801',  'T100001-C', '2026-11-15 08:16:00+08'),
               ( 3, 'DM-888801', 'void',       6.30, 'order',        'DM-888801',  'T100001-V', '2026-11-15 08:16:01+08'),
               ( 4, 'DM-888802', 'authorize', 61.40, 'order',        'DM-888802',  'T100002',   '2026-11-20 19:46:00+08'),
               ( 5, 'DM-888802', 'capture',   61.40, 'order',        'DM-888802',  'T100002',   '2026-11-20 19:46:01+08'),
               ( 6, 'DM-888802', 'refund',     4.00, 'adjustment',   '2',          'R200001',   '2026-11-25 09:00:00+08'),
               ( 7, 'DM-888802', 'refund',    12.00, 'adjustment',   '3',          'R200002',   '2026-11-25 14:05:00+08'),
               ( 8, 'DM-888802', 'refund',     3.00, 'claim',        'CLM-466126', 'R200003',   '2026-11-26 10:00:00+08'),
               ( 9, 'DM-888804', 'authorize', 44.01, 'order',        'DM-888804',  'T100004',   '2026-11-22 09:11:00+08'),
               (10, 'DM-888804', 'capture',   44.01, 'order',        'DM-888804',  'T100004',   '2026-11-22 09:11:01+08'),
               (11, 'DM-888804', 'refund',    44.01, 'cancellation', 'DM-888804',  'R200004',   '2026-11-22 09:41:00+08')
       ) AS t(seq, order_number, ttype, amount, rtype, rid, gw, at)
  JOIN payment_intents pi ON pi.order_number = t.order_number
 ORDER BY t.seq;   -- ledger order matters: the trigger checks each row against the ones before it

INSERT INTO gateway_messages (payment_intent_id, direction, message_type, body, is_signature_valid, created_at)
SELECT pi.id, g.direction, g.mtype, g.body::jsonb, g.valid, g.at::timestamptz
  FROM (VALUES ('DM-888801', 'outbound', 'redirect', '{"MerchantCode":"M0000","RefNo":"DM-888801","Amount":"78.92","Currency":"MYR"}', NULL, '2026-11-14 10:02+08'),
               ('DM-888801', 'inbound',  'callback', '{"RefNo":"DM-888801","TransId":"T100001","Status":"1"}',                    true, '2026-11-14 10:03+08'),
               ('DM-888802', 'inbound',  'callback', '{"RefNo":"DM-888802","TransId":"T100002","Status":"1"}',                    true, '2026-11-20 19:46+08')) AS g(order_number, direction, mtype, body, valid, at)
  JOIN payment_intents pi ON pi.order_number = g.order_number;

INSERT INTO refunds (refund_number, payment_intent_id, amount, destination, reason, reference_type, reference_id, status, requested_by_staff_id, gateway_reference, completed_at, created_at)
SELECT r.num, pi.id, r.amount, 'original', r.reason, r.rtype, r.rid, 'completed', r.staff, r.gw, r.done::timestamptz, r.created::timestamptz
  FROM (VALUES ('RF-466101', 'DM-888802',  4.00, 'Substitution price difference', 'adjustment',   '2',          2,    'R200001', '2026-11-25 09:00+08', '2026-11-25 08:06+08'),
               ('RF-466102', 'DM-888802', 12.00, 'Delivery fee waived',           'adjustment',   '3',          3,    'R200002', '2026-11-25 14:05+08', '2026-11-25 14:01+08'),
               ('RF-466103', 'DM-888802',  3.00, 'Problem report CLM-466126',     'claim',        'CLM-466126', 3,    'R200003', '2026-11-26 10:00+08', '2026-11-26 09:50+08'),
               ('RF-466104', 'DM-888804', 44.01, 'Order canceled by customer',    'cancellation', 'DM-888804',  NULL, 'R200004', '2026-11-22 09:41+08', '2026-11-22 09:40+08')
       ) AS r(num, order_number, amount, reason, rtype, rid, staff, gw, done, created)
  JOIN payment_intents pi ON pi.order_number = r.order_number;
