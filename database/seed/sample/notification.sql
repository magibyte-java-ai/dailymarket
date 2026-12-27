-- Sample data for dm_notification.
SELECT EXISTS (SELECT 1 FROM notifications) AS already_loaded \gset
\if :already_loaded
\echo dm_notification sample data already present, skipping
\quit
\endif

INSERT INTO notifications (customer_id, notification_type, template_id, title, body, link_url, order_number, source_event_id, read_at, created_at)
SELECT n.customer_id, n.ntype, t.id, n.title, n.body, n.link, n.order_number, n.event_id::uuid, n.read_at::timestamptz, n.at::timestamptz
  FROM (VALUES (1, 'order', 'order.delivered',        'Delivered',                     'Order DM-888801 was delivered. Rate your items!',        '#/account/orders/DM-888801', 'DM-888801', '1d0c6e2a-0001-4a5b-9c1d-000000000001', '2026-11-15 16:00+08', '2026-11-15 15:21+08'),
               (2, 'order', 'order.delivered',        'Delivered',                     'Order DM-888802 was delivered. Rate your items!',        '#/account/orders/DM-888802', 'DM-888802', '1d0c6e2a-0001-4a5b-9c1d-000000000002', NULL,                  '2026-11-25 11:41+08'),
               (3, 'order', 'order.ready_for_pickup', 'Ready for pickup',              'Order DM-888803 is ready. Collection code K7Q2.',       '#/account/orders/DM-888803', 'DM-888803', '1d0c6e2a-0001-4a5b-9c1d-000000000003', NULL,                  '2026-11-24 09:31+08'),
               (1, 'promo', NULL,                     'Flash sale: 15% off shellfish', 'Prawns, crabs and squid, ends 30 Nov.',                 '#/shop?cat=shellfish',       NULL,        '1d0c6e2a-0001-4a5b-9c1d-000000000004', NULL,                  '2026-11-23 08:00+08')
       ) AS n(customer_id, ntype, template_code, title, body, link, order_number, event_id, read_at, at)
  LEFT JOIN notification_templates t ON t.code = n.template_code
 ORDER BY n.at;

INSERT INTO notification_deliveries (notification_id, channel, provider, provider_message_id, status, attempts, last_error, created_at)
SELECT n.id, d.channel, d.provider, d.msg_id, d.status, d.attempts, d.err, n.created_at
  FROM (VALUES ('DM-888801', 'push',     'FCM',               'fcm-0a1b2c3d', 'delivered', 1, NULL),
               ('DM-888801', 'whatsapp', 'WhatsApp Cloud API', 'wamid.HBgM01', 'delivered', 1, NULL),
               ('DM-888802', 'sms',      'Twilio',            NULL,           'failed',    3, 'Unreachable handset'),
               ('DM-888803', 'email',    'Amazon SES',        'ses-77f0a91e', 'sent',      1, NULL)) AS d(order_number, channel, provider, msg_id, status, attempts, err)
  JOIN notifications n ON n.order_number = d.order_number;

INSERT INTO customer_channel_preferences (customer_id, topic, channel, is_enabled, source_version) VALUES
  (1, 'order', 'push',     true, 3),
  (1, 'order', 'whatsapp', true, 3),
  (1, 'promo', 'email',    true, 3),
  (2, 'order', 'sms',      true, 1),
  (3, 'stock', 'email',    true, 1);

INSERT INTO device_tokens (customer_id, platform, token_hash, token_encrypted, last_seen_at) VALUES
  (1, 'android', digest('sample-device-1', 'sha256'), convert_to('SAMPLE-ENCRYPTED:fcm-token-1', 'UTF8'), '2026-11-23 09:55+08'),
  (2, 'ios',     digest('sample-device-2', 'sha256'), convert_to('SAMPLE-ENCRYPTED:apns-token-2', 'UTF8'), '2026-11-22 20:10+08'),
  (3, 'web',     digest('sample-device-3', 'sha256'), convert_to('SAMPLE-ENCRYPTED:webpush-3', 'UTF8'),   '2026-11-20 08:30+08');
