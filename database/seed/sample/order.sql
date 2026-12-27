-- Sample data for dm_order: four orders that exercise the main journeys.
--   DM-888801 John  · delivered · card · grouper (weighed, fillet + vacuum) + 2 sea bass · SAVE10
--   DM-888802 Aina  · delivered · FPX  · 2 tiger prawn packs, scheduled, FRESH5 + flash sale, prawns substituted
--   DM-888803 Ravi  · ready for pickup · cash on delivery · 2 herbal chicken (SST 5 %)
--   DM-888804 John  · canceled · e-wallet + 500 points + RM10 wallet · special delivery with handling requests
-- Every total satisfies chk_orders_total and chk_order_items_line_total.
SELECT EXISTS (SELECT 1 FROM orders) AS already_loaded \gset
\if :already_loaded
\echo dm_order sample data already present, skipping
\quit
\endif

INSERT INTO orders (order_number, customer_id, contact_name, contact_email, contact_phone, language_code, status, status_changed_at,
                    payment_method, payment_provider, payment_status, paid_at,
                    subtotal_amount, coupon_code, coupon_discount, promotion_discount, shipping_fee, shipping_discount, sst_amount,
                    points_redeemed, points_discount, wallet_amount, total_amount, weight_hold_amount, is_hold_released, final_amount,
                    points_to_earn, substitution_preference, customer_note, pdpa_consent, marketing_consent, cancel_reason, quote_id, idempotency_key, created_at) VALUES
  ('DM-888801', 1, 'John Daily', 'john.daily@example.com', '0102486720', 'en', 'delivered', '2026-11-15 15:20+08',
   'card', 'Visa •••• 4242', 'paid', '2026-11-14 10:03+08',
   73.80, 'SAVE10', 7.38, 0.00, 8.00, 0.00, 0.00, 0, 0.00, 0.00, 74.42, 4.50, true, 72.62,
   74, 'similar', 'Call me at the lobby', true, true, NULL, 'b9f6a1c2-3d4e-4f50-8a1b-2c3d4e5f6071', 'idem-sample-888801', '2026-11-14 10:02+08'),
  ('DM-888802', 2, 'Nur Aina', 'nur.aina@example.com', '0123456789', 'ms', 'delivered', '2026-11-25 11:40+08',
   'fpx', 'Public Bank', 'partially_refunded', '2026-11-20 19:46+08',
   64.00, 'FRESH5', 5.00, 9.60, 12.00, 0.00, 0.00, 0, 0.00, 0.00, 61.40, 0.00, false, NULL,
   61, 'call', NULL, true, false, NULL, 'c0a7b2d3-4e5f-4061-9b2c-3d4e5f607182', 'idem-sample-888802', '2026-11-20 19:45+08'),
  ('DM-888803', 3, 'Ravi Kumar', 'ravi.kumar@example.com', '0198765432', 'en', 'in_transit', '2026-11-24 09:30+08',
   'cod', NULL, 'cod_due', NULL,
   37.80, NULL, 0.00, 0.00, 0.00, 0.00, 1.89, 0, 0.00, 0.00, 39.69, 0.00, false, NULL,
   39, 'refund', NULL, true, false, NULL, 'd1b8c3e4-5f60-4172-8c3d-4e5f60718293', 'idem-sample-888803', '2026-11-22 18:20+08'),
  ('DM-888804', 1, 'John Daily', 'john.daily@example.com', '0102486720', 'en', 'canceled', '2026-11-22 09:40+08',
   'ewallet', 'tng', 'refunded', '2026-11-22 09:11+08',
   48.90, 'SAVE10', 4.89, 0.00, 15.00, 0.00, 0.00, 500, 5.00, 10.00, 44.01, 4.89, true, NULL,
   0, 'similar', NULL, true, true, 'Ordered by mistake', NULL, 'idem-sample-888804', '2026-11-22 09:10+08');

INSERT INTO order_items (order_id, line_number, product_id, variant_id, product_slug, sku, product_name, variant_label, image_url,
                         quantity, unit_price, unit_options_price, discount_amount, tax_class, tax_rate_percent, tax_amount, line_total,
                         is_weighed, estimated_grams, actual_grams, final_line_total, substitution_preference, outcome, substitute_name, is_reviewed)
SELECT o.id, i.line, i.product_id, i.variant_id, i.slug, i.sku, i.name, i.label, i.image,
       i.qty, i.unit, i.extra, 0.00, i.tax_class, i.tax_rate, i.tax, i.line_total,
       i.weighed, i.est, i.actual, i.final, i.sub, i.outcome, i.sub_name, i.reviewed
  FROM (VALUES
    ('DM-888801', 0, 1, 1, 'wild-grouper',   'WILD-GROUPER-500G',   'Wild Grouper | Kerapu Liar',     '500 g',         'products/wild-grouper.webp',  1, 39.00, 6.00, 'exempt', 0.00, 0.00, 45.00, true,  500, 480, 43.20, 'similar', 'as_ordered',  NULL,                    true),
    ('DM-888801', 1, 3, 4, 'sea-bass',       'SEA-BASS-SMALL',      'Whole Sea Bass',                 'Small (600 g)', 'products/seabass-whole.webp', 2, 12.40, 2.00, 'exempt', 0.00, 0.00, 28.80, false, NULL, NULL, NULL, 'similar', 'as_ordered',  NULL,                    true),
    ('DM-888802', 0, 2, 3, 'tiger-prawns',   'TIGER-PRAWNS-500G',   'Tiger Prawns',                   '500 g pack',    'products/tiger-prawn.webp',   2, 32.00, 0.00, 'exempt', 0.00, 0.00, 64.00, false, NULL, NULL, NULL, 'call',    'substituted', 'Tiger Prawns (Medium)', true),
    ('DM-888803', 0, 4, 5, 'herbal-chicken', 'HERBAL-CHICKEN-450G', 'Herbal Chicken (Ready to Cook)', '450 g pack',    NULL,                          2, 18.90, 0.00, 'sst',    5.00, 1.89, 37.80, false, NULL, NULL, NULL, 'refund',  'as_ordered',  NULL,                    false),
    ('DM-888804', 0, 1, 2, 'wild-grouper',   'WILD-GROUPER-550G',   'Wild Grouper | Kerapu Liar',     '550 g',         'products/wild-grouper.webp',  1, 42.90, 6.00, 'exempt', 0.00, 0.00, 48.90, true,  550, NULL, NULL, 'similar', 'pending',     NULL,                    false)
  ) AS i(order_number, line, product_id, variant_id, slug, sku, name, label, image, qty, unit, extra, tax_class, tax_rate, tax, line_total, weighed, est, actual, final, sub, outcome, sub_name, reviewed)
  JOIN orders o ON o.order_number = i.order_number
 ORDER BY o.id, i.line;

INSERT INTO order_item_options (order_item_id, option_group_code, option_choice_code, option_name, price)
SELECT i.id, x.group_code, x.choice_code, x.name, x.price
  FROM (VALUES ('DM-888801', 0, 'cutting',   'fillet',      'Fillet',      6.00),
               ('DM-888801', 0, 'packaging', 'vacuum-pack', 'Vacuum Pack', 0.00),
               ('DM-888801', 1, 'cutting',   'whole-fish',  'Whole Fish',  2.00),
               ('DM-888804', 0, 'cutting',   'cutlet',      'Cutlet',      6.00)) AS x(order_number, line, group_code, choice_code, name, price)
  JOIN orders o ON o.order_number = x.order_number
  JOIN order_items i ON i.order_id = o.id AND i.line_number = x.line;

INSERT INTO order_status_history (order_id, from_status, to_status, actor_type, actor_id, actor_name, note, created_at)
SELECT o.id, h.from_status, h.to_status, h.actor_type, h.actor_id, h.actor_name, h.note, h.at::timestamptz
  FROM (VALUES ('DM-888801', 'pending_payment', 'ordered',    'customer', 1, 'John Daily',  NULL,                 '2026-11-14 10:03+08'),
               ('DM-888801', 'ordered',         'confirmed',  'staff',    3, 'Siti Zainal', NULL,                 '2026-11-14 10:20+08'),
               ('DM-888801', 'confirmed',       'packed',     'staff',    2, 'Kumar S.',    NULL,                 '2026-11-15 08:15+08'),
               ('DM-888801', 'packed',          'in_transit', 'staff',    2, 'Kumar S.',    NULL,                 '2026-11-15 09:40+08'),
               ('DM-888801', 'in_transit',      'delivered',  'driver',   1, 'Ahmad Faizal', NULL,                '2026-11-15 15:20+08'),
               ('DM-888802', 'pending_payment', 'ordered',    'customer', 2, 'Nur Aina',    NULL,                 '2026-11-20 19:46+08'),
               ('DM-888802', 'in_transit',      'delivered',  'driver',   2, 'Lee Wei Ming', NULL,                '2026-11-25 11:40+08'),
               ('DM-888803', NULL,              'ordered',    'customer', 3, 'Ravi Kumar',  NULL,                 '2026-11-22 18:21+08'),
               ('DM-888803', 'packed',          'in_transit', 'staff',    2, 'Kumar S.',    'Ready for pickup at DailyMart Ara Damansara', '2026-11-24 09:30+08'),
               ('DM-888804', 'pending_payment', 'ordered',    'customer', 1, 'John Daily',  NULL,                 '2026-11-22 09:11+08'),
               ('DM-888804', 'ordered',         'canceled',   'customer', 1, 'John Daily',  'Ordered by mistake', '2026-11-22 09:40+08')) AS h(order_number, from_status, to_status, actor_type, actor_id, actor_name, note, at)
  JOIN orders o ON o.order_number = h.order_number;

INSERT INTO order_fulfillments (order_id, fulfillment_type, delivery_method, zone_code, delivery_date, slot_label, recipient_name, recipient_phone,
                                address_line1, address_line2, city, state, postcode, delivery_notes, pickup_store_code, shipment_id)
SELECT o.id, f.ftype, f.method, f.zone, f.day::date, f.slot, f.recipient, f.phone, f.line1, f.line2, f.city, f.state, f.postcode, f.notes, f.store, f.shipment
  FROM (VALUES ('DM-888801', 'delivery', 'standard',  'A', NULL,         NULL,                    'John Daily', '0102486720', 'D10, Daily Residences', 'Jalan Sri Daily 1', 'Kuala Lumpur', 'Kuala Lumpur', '50480', 'Call me at the lobby', NULL, 1),
               ('DM-888802', 'delivery', 'scheduled', 'B', '2026-11-25', 'Morning (9 am – 1 pm)', 'Nur Aina',   '0123456789', 'No 8, Jalan Genting Klang 3', 'Taman Setapak Indah', 'Kuala Lumpur', 'Kuala Lumpur', '53300', NULL, NULL, 2),
               ('DM-888803', 'pickup',   'pickup',    'C', '2026-11-24', '10am – 12pm',           NULL,         NULL,         NULL, NULL, NULL, NULL, NULL, NULL, 'ara-damansara', 3),
               ('DM-888804', 'delivery', 'special',   'A', '2026-11-27', '8 am – 10 am',          'John Daily', '0102486720', 'D10, Daily Residences', 'Jalan Sri Daily 1', 'Kuala Lumpur', 'Kuala Lumpur', '50480', 'Festive dinner', NULL, NULL)
       ) AS f(order_number, ftype, method, zone, day, slot, recipient, phone, line1, line2, city, state, postcode, notes, store, shipment)
  JOIN orders o ON o.order_number = f.order_number;

INSERT INTO order_fulfillment_handling (order_id, handling_code)
SELECT o.id, h.code FROM orders o CROSS JOIN (VALUES ('clean'), ('ice'), ('call')) AS h(code) WHERE o.order_number = 'DM-888804';

INSERT INTO order_adjustments (order_id, order_item_id, amount, charged_from_hold, settlement, note, staff_member_id, staff_name, created_at)
SELECT o.id, i.id, a.amount, 0.00, a.settlement, a.note, a.staff_id, a.staff_name, a.at::timestamptz
  FROM (VALUES ('DM-888801', 0,    -1.80,  'none',   'Weighed 480 g: captured RM72.62 and released the rest of the hold', 2, 'Kumar S.',    '2026-11-15 08:15+08'),
               ('DM-888802', 0,    -4.00,  'refund', 'Substituted with Tiger Prawns (Medium)',                          2, 'Kumar S.',    '2026-11-25 08:05+08'),
               ('DM-888802', NULL, -12.00, 'refund', 'Delivery fee waived: late delivery',                              3, 'Siti Zainal', '2026-11-25 14:00+08')) AS a(order_number, line, amount, settlement, note, staff_id, staff_name, at)
  JOIN orders o ON o.order_number = a.order_number
  LEFT JOIN order_items i ON i.order_id = o.id AND i.line_number = a.line;

INSERT INTO order_discounts (order_id, source, reference_code, name, amount)
SELECT o.id, d.source, d.code, d.name, d.amount
  FROM (VALUES ('DM-888801', 'coupon',    'SAVE10',          '10% Off. Weekly Saver',          7.38),
               ('DM-888802', 'coupon',    'FRESH5',          'RM5 Off. Fresh Pick',            5.00),
               ('DM-888802', 'promotion', 'flash-shellfish', 'Flash sale: 15% off shellfish',  9.60),
               ('DM-888804', 'coupon',    'SAVE10',          '10% Off. Weekly Saver',          4.89)) AS d(order_number, source, code, name, amount)
  JOIN orders o ON o.order_number = d.order_number;

INSERT INTO order_notes (order_id, body, staff_member_id, staff_name, created_at)
SELECT o.id, n.body, n.staff_id, n.staff_name, n.at::timestamptz
  FROM (VALUES ('DM-888801', 'Customer asked for extra ice.',              3, 'Siti Zainal', '2026-11-14 10:30+08'),
               ('DM-888802', 'Driver delayed by heavy rain on Jalan Genting Klang.', 3, 'Siti Zainal', '2026-11-25 10:15+08'),
               ('DM-888803', 'Customer will collect after 11 am.',         3, 'Siti Zainal', '2026-11-24 09:35+08')) AS n(order_number, body, staff_id, staff_name, at)
  JOIN orders o ON o.order_number = n.order_number;

INSERT INTO einvoice_requests (order_id, buyer_name, tin_encrypted, id_number_encrypted, buyer_email, billing_address, status, uin, qr_url, attempts, issued_at)
SELECT o.id, e.name, convert_to('SAMPLE-ENCRYPTED:' || e.tin, 'UTF8'), convert_to('SAMPLE-ENCRYPTED:' || e.idno, 'UTF8'), e.email, e.address,
       e.status, e.uin, e.qr, e.attempts, e.issued::timestamptz
  FROM (VALUES ('DM-888801', 'Daily Trading Sdn Bhd', 'C1234567890',   '202301012345', 'accounts@daily.example.com', 'D10, Daily Residences, 50480 Kuala Lumpur',      'issued',    'LHDN-1795466123', 'https://myinvois.hasil.gov.my/sample-qr', 1, '2026-11-15 16:00+08'),
               ('DM-888802', 'Nur Aina binti Ahmad',  'IG12345678090', '900101145678', 'nur.aina@example.com',       'No 8, Jalan Genting Klang 3, 53300 Kuala Lumpur', 'requested', NULL, NULL, 0, NULL),
               ('DM-888803', 'Ravi Kumar',            'IG98765432010', '880505105432', 'ravi.kumar@example.com',     '21, Jalan PJU 1A/3, 47301 Petaling Jaya',         'submitted', NULL, NULL, 1, NULL)) AS e(order_number, name, tin, idno, email, address, status, uin, qr, attempts, issued)
  JOIN orders o ON o.order_number = e.order_number;

INSERT INTO order_documents (order_id, document_type, storage_key)
SELECT o.id, d.dtype, d.key
  FROM (VALUES ('DM-888801', 'receipt',      'receipts/DM-888801.pdf'),
               ('DM-888801', 'packing_slip', 'slips/DM-888801.pdf'),
               ('DM-888802', 'receipt',      'receipts/DM-888802.pdf')) AS d(order_number, dtype, key)
  JOIN orders o ON o.order_number = d.order_number;

INSERT INTO checkout_sagas (order_id, current_step, state, deadline_at, last_error)
SELECT o.id, s.step, s.state, o.created_at + interval '15 minutes', s.err
  FROM (VALUES ('DM-888801', 'completed', 'completed', NULL),
               ('DM-888802', 'completed', 'completed', NULL),
               ('DM-888803', 'completed', 'completed', NULL),
               ('DM-888804', 'completed', 'completed', NULL)) AS s(order_number, step, state, err)
  JOIN orders o ON o.order_number = s.order_number;
