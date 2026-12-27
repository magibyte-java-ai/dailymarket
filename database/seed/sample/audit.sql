-- Sample data for dm_audit: staff actions behind the other sample files.
SELECT EXISTS (SELECT 1 FROM audit_events) AS already_loaded \gset
\if :already_loaded
\echo dm_audit sample data already present, skipping
\quit
\endif

INSERT INTO audit_events (event_id, service_name, actor_type, staff_member_id, staff_name, role_code, action, detail, entity_type, entity_id, before_state, after_state, created_at) VALUES
  ('7a1e0000-0000-4000-8000-000000000001', 'order',    'staff', 2, 'Kumar S.',    'packer',  'Weighed DM-888801',                  '480 g · captured RM72.62',   'order',  'DM-888801', '{"final":null}',   '{"final":72.62}',  '2026-11-15 08:15+08'),
  ('7a1e0000-0000-4000-8000-000000000002', 'order',    'staff', 3, 'Siti Zainal', 'support', 'Refund RM12.00 on DM-888802',        'original · Late delivery',   'order',  'DM-888802', NULL,               '{"refund":12.00}', '2026-11-25 14:01+08'),
  ('7a1e0000-0000-4000-8000-000000000003', 'loyalty',  'staff', 3, 'Siti Zainal', 'support', 'Wallet +RM15.00 for John Daily',     'Goodwill for late delivery', 'customer','1',         '{"balance":0}',    '{"balance":15.00}','2026-10-30 12:00+08'),
  ('7a1e0000-0000-4000-8000-000000000004', 'customer', 'staff', 1, 'Aina Rahman', 'owner',   'Blocked customer Mei Ling Tan',      'Repeated failed COD collections', 'customer', '4',     '{"blocked":false}','{"blocked":true}', '2026-11-01 09:30+08');
