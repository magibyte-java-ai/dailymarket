-- Production reference data: COD settings, FPX banks and e-wallets.
INSERT INTO payment_settings (id, is_cod_enabled, cod_max_amount, intent_ttl_minutes) VALUES (1, true, 300.00, 15);

INSERT INTO payment_providers (payment_method, code, name, sort_order) VALUES
  ('fpx', 'maybank2u',  'Maybank2u',          1),
  ('fpx', 'cimb',       'CIMB Clicks',        2),
  ('fpx', 'publicbank', 'Public Bank',        3),
  ('fpx', 'rhb',        'RHB Now',            4),
  ('fpx', 'hongleong',  'Hong Leong Connect', 5),
  ('fpx', 'ambank',     'AmOnline',           6),
  ('fpx', 'bankislam',  'Bank Islam',         7),
  ('fpx', 'bsn',        'BSN',                8),
  ('ewallet', 'tng',       'Touch ''n Go eWallet', 1),
  ('ewallet', 'grabpay',   'GrabPay',              2),
  ('ewallet', 'shopeepay', 'ShopeePay',            3),
  ('ewallet', 'boost',     'Boost',                4);
