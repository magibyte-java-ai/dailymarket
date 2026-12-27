-- Production reference data: the permission catalogue and built-in roles.

INSERT INTO permissions (code, label, sort_order) VALUES
  ('orders',    'Orders: view, move stages, adjust, refund', 1),
  ('catalog',   'Products, categories, options, inventory',  2),
  ('marketing', 'Coupons, promotions, banners',              3),
  ('customers', 'Customers, wallet credit, reviews',         4),
  ('reports',   'Reports & exports',                         5),
  ('settings',  'Delivery, content, staff, API settings',    6);

INSERT INTO roles (code, label, is_locked) VALUES
  ('owner',     'Owner',            true),
  ('manager',   'Store manager',    false),
  ('packer',    'Packer',           false),
  ('support',   'Customer service', false),
  ('marketing', 'Marketing',        false);

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
  FROM (VALUES ('owner','orders'),('owner','catalog'),('owner','marketing'),('owner','customers'),('owner','reports'),('owner','settings'),
               ('manager','orders'),('manager','catalog'),('manager','marketing'),('manager','customers'),('manager','reports'),
               ('packer','orders'),
               ('support','orders'),('support','customers'),
               ('marketing','marketing'),('marketing','reports')) AS m(role_code, permission_code)
  JOIN roles r ON r.code = m.role_code
  JOIN permissions p ON p.code = m.permission_code;
