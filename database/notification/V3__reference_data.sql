-- Production reference data: in-app templates (English) for the order journey.
INSERT INTO notification_templates (code, description) VALUES
  ('order.placed',           'Order received'),
  ('order.confirmed',        'Order confirmed by the store'),
  ('order.packed',           'Order weighed and packed'),
  ('order.out_for_delivery', 'Driver is on the way'),
  ('order.ready_for_pickup', 'Ready at the pickup store'),
  ('order.delivered',        'Delivered; ask for a review'),
  ('order.canceled',         'Order canceled'),
  ('stock.back',             'Back-in-stock alert'),
  ('wallet.credit',          'Store credit added'),
  ('claim.resolved',         'Problem report decided');

INSERT INTO notification_template_contents (template_id, channel, language_code, subject, body)
SELECT t.id, 'in_app', 'en', c.subject, c.body
  FROM (VALUES ('order.placed',           'Order placed',          'We received order {{orderId}} ({{total}}).'),
               ('order.confirmed',        'Order confirmed',       'Order {{orderId}} is confirmed and will be packed soon.'),
               ('order.packed',           'Packed',                'Order {{orderId}} is packed. Final amount {{finalTotal}}.'),
               ('order.out_for_delivery', 'Out for delivery',      'Order {{orderId}} is on the way with {{driver}}.'),
               ('order.ready_for_pickup', 'Ready for pickup',      'Order {{orderId}} is ready. Collection code {{code}}.'),
               ('order.delivered',        'Delivered',             'Order {{orderId}} was delivered. Rate your items!'),
               ('order.canceled',         'Order canceled',        'Order {{orderId}} was canceled. {{refundText}}'),
               ('stock.back',             'Back in stock',         '{{product}} is back in stock.'),
               ('wallet.credit',          'Wallet credit',         '{{amount}} was added to your wallet. {{note}}'),
               ('claim.resolved',         'Problem report update', '{{claimId}}: {{reply}}')) AS c(code, subject, body)
  JOIN notification_templates t ON t.code = c.code;
