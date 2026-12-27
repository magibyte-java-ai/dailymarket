-- Sample data for dm_catalog. Ids are stable on a fresh database:
--   products 1 wild-grouper, 2 tiger-prawns, 3 sea-bass, 4 herbal-chicken
--   variants 1 wild-grouper/500g, 2 wild-grouper/550g, 3 tiger-prawns/500g-pack, 4 sea-bass/small, 5 herbal-chicken/450g
SELECT EXISTS (SELECT 1 FROM products) AS already_loaded \gset
\if :already_loaded
\echo dm_catalog sample data already present, skipping
\quit
\endif

INSERT INTO vendors (code, name) VALUES
  ('v-ocean', 'Ocean Fresh Supplies Sdn Bhd'),
  ('v-farm',  'Green Valley Farm');

INSERT INTO categories (slug, name, emoji, image_url, tax_class, sort_order) VALUES
  ('fish',      'Fish',          '🐟', 'categories/fish.png',            'exempt', 1),
  ('shellfish', 'Shellfish',     '🦐', 'categories/shellfish.png',       'exempt', 2),
  ('chicken',   'Chicken',       '🍗', 'categories/chicken.png',         'exempt', 3),
  ('ready',     'Ready to Cook', '🍲', 'categories/seaweed-chicken.png', 'sst',    4);

INSERT INTO category_translations (category_id, language_code, name)
SELECT c.id, t.lang, t.name
  FROM (VALUES ('fish','zh','鱼'), ('fish','ms','Ikan'), ('shellfish','zh','贝类海鲜'), ('ready','ms','Sedia Dimasak')) AS t(slug, lang, name)
  JOIN categories c ON c.slug = t.slug;

INSERT INTO subcategories (category_id, slug, name, sort_order)
SELECT c.id, s.slug, s.name, s.sort
  FROM (VALUES ('fish','whole-fish','Whole fish',1), ('shellfish','prawns','Prawns & shrimp',1),
               ('ready','marinated','Marinated, ready to cook',1), ('chicken','breast-fillet','Breast & fillet',1)) AS s(category_slug, slug, name, sort)
  JOIN categories c ON c.slug = s.category_slug
 ORDER BY s.category_slug = 'fish' DESC, s.category_slug = 'shellfish' DESC, s.category_slug = 'ready' DESC;

INSERT INTO subcategory_translations (subcategory_id, language_code, name)
SELECT s.id, t.lang, t.name
  FROM (VALUES ('whole-fish','zh','整条鱼'), ('whole-fish','ms','Ikan sekor'), ('prawns','ms','Udang')) AS t(slug, lang, name)
  JOIN subcategories s ON s.slug = t.slug;

INSERT INTO products (slug, category_id, subcategory_id, vendor_id, name, description, nutrition_info, serving_suggestion, specs,
                      is_weighed, weight_step_grams, max_weight_options, compare_at_price, is_new, status, source)
SELECT p.slug, c.id, s.id, v.id, p.name, p.description, p.nutrition, p.serving, p.specs::jsonb,
       p.is_weighed, p.step, p.max_options, p.compare_at, p.is_new, 'active', 'added'
  FROM (VALUES
    ('wild-grouper',   'fish',      'whole-fish', 'v-daily', 'Wild Grouper | Kerapu Liar',
     'Wild-caught grouper with firm, sweet flesh. Pick whole, cutlet, fillet, slice or baby cut.',
     'High in protein and omega-3 fatty acids.', 'Steamed with ginger and soy.',
     '{"Origin":"Local coast","Storage":"Keep chilled 0–4 °C","Shelf life":"1 day","Packing":"Chilled tray"}',
     true, 50, 20, 44.00, false),
    ('tiger-prawns',   'shellfish', 'prawns',     'v-ocean', 'Tiger Prawns',
     'Shell-on tiger prawns, graded by count per kilo.', 'Rich in protein, low in fat.', 'Butter prawns or kam heong.',
     '{"Origin":"Perak","Storage":"Keep chilled 0–4 °C","Shelf life":"2 days","Packing":"500 g tray"}',
     false, NULL, NULL, 36.00, false),
    ('sea-bass',       'fish',      'whole-fish', 'v-daily', 'Whole Sea Bass',
     'Whole sea bass, scaled and gutted on request.', 'Lean white fish, high in protein.', 'Steamed Teochew style.',
     '{"Origin":"Langkawi farm","Storage":"Keep chilled 0–4 °C","Shelf life":"2 days","Packing":"Chilled tray"}',
     false, NULL, NULL, NULL, false),
    ('herbal-chicken', 'ready',     'marinated',  'v-farm',  'Herbal Chicken (Ready to Cook)',
     'Kampung chicken marinated in Chinese herbs. Steam for 45 minutes.', 'Contains dang gui and wolfberries.', 'Steam, then serve with rice.',
     '{"Origin":"Green Valley Farm","Storage":"Keep frozen","Shelf life":"6 months frozen","Packing":"450 g vacuum pack"}',
     false, NULL, NULL, NULL, true)) AS p(slug, category_slug, subcategory_slug, vendor_code, name, description, nutrition, serving, specs, is_weighed, step, max_options, compare_at, is_new)
  JOIN categories c ON c.slug = p.category_slug
  JOIN subcategories s ON s.slug = p.subcategory_slug AND s.category_id = c.id
  JOIN vendors v ON v.code = p.vendor_code
 ORDER BY array_position(ARRAY['wild-grouper','tiger-prawns','sea-bass','herbal-chicken'], p.slug);

INSERT INTO product_translations (product_id, language_code, name, description)
SELECT p.id, t.lang, t.name, t.description
  FROM (VALUES ('wild-grouper','zh','野生石斑','野生捕捞石斑鱼，肉质紧实鲜甜。'),
               ('wild-grouper','ms','Kerapu Liar','Kerapu tangkapan liar dengan isi yang pejal dan manis.'),
               ('tiger-prawns','zh','老虎虾','带壳老虎虾，按每公斤只数分级。'),
               ('sea-bass','ms','Ikan Siakap Sekor','Ikan siakap sekor, boleh disiang atas permintaan.')) AS t(slug, lang, name, description)
  JOIN products p ON p.slug = t.slug;

INSERT INTO tags (name) VALUES ('Wild Caught'), ('Local coast'), ('Halal'), ('Frozen');

INSERT INTO product_tags (product_id, tag_id)
SELECT p.id, t.id
  FROM (VALUES ('wild-grouper','Wild Caught'), ('wild-grouper','Local coast'), ('tiger-prawns','Halal'),
               ('herbal-chicken','Halal'), ('herbal-chicken','Frozen')) AS x(slug, tag)
  JOIN products p ON p.slug = x.slug
  JOIN tags t ON t.name = x.tag;

INSERT INTO product_variants (product_id, code, sku, label, grams, price, is_price_point, sort_order)
SELECT p.id, v.code, v.sku, v.label, v.grams, v.price, v.is_point, v.sort
  FROM (VALUES ('wild-grouper','500g','WILD-GROUPER-500G','500 g',500,39.00,true,1),
               ('wild-grouper','550g','WILD-GROUPER-550G','550 g',550,42.90,false,2),
               ('tiger-prawns','500g-pack','TIGER-PRAWNS-500G','500 g pack',500,32.00,true,1),
               ('sea-bass','small','SEA-BASS-SMALL','Small (600 g)',NULL,12.40,true,1),
               ('herbal-chicken','450g','HERBAL-CHICKEN-450G','450 g pack',450,18.90,true,1)) AS v(slug, code, sku, label, grams, price, is_point, sort)
  JOIN products p ON p.slug = v.slug
 ORDER BY p.id, v.sort;

INSERT INTO option_choice_translations (option_choice_id, language_code, name)
SELECT c.id, t.lang, t.name
  FROM (VALUES ('whole-fish','zh','整条'), ('fillet','zh','鱼片'), ('cutlet','ms','Potong stik')) AS t(code, lang, name)
  JOIN option_choices c ON c.code = t.code;

INSERT INTO product_option_groups (product_id, option_group_id, sort_order)
SELECT p.id, g.id, x.sort
  FROM (VALUES ('wild-grouper','cutting',1), ('wild-grouper','packaging',2), ('sea-bass','cutting',1), ('tiger-prawns','packaging',1)) AS x(slug, group_code, sort)
  JOIN products p ON p.slug = x.slug
  JOIN option_groups g ON g.code = x.group_code;

INSERT INTO product_option_choices (product_id, option_group_id, option_choice_id, price)
SELECT p.id, c.option_group_id, c.id, x.price
  FROM (VALUES ('wild-grouper','whole-fish',2.00), ('wild-grouper','fillet',6.00), ('wild-grouper','cutlet',6.00),
               ('wild-grouper','vacuum-pack',0.00), ('sea-bass','whole-fish',2.00)) AS x(slug, choice_code, price)
  JOIN products p ON p.slug = x.slug
  JOIN option_choices c ON c.code = x.choice_code;

INSERT INTO media_assets (purpose, storage_key, content_type, width_px, height_px, size_bytes, uploaded_by_staff_id) VALUES
  ('product', 'products/wild-grouper.webp',        'image/webp', 900, 900, 81234, 1),
  ('product', 'products/wild-grouper-cutlet.webp', 'image/webp', 900, 900, 74410, 1),
  ('product', 'products/tiger-prawn.webp',         'image/webp', 900, 675, 66802, 1),
  ('product', 'products/seabass-whole.webp',       'image/webp', 900, 675, 58110, 1);

INSERT INTO product_images (product_id, media_asset_id, position, cut_option_choice_id)
SELECT p.id, m.id, x.pos, c.id
  FROM (VALUES ('wild-grouper','products/wild-grouper.webp',0,'whole-fish'),
               ('wild-grouper','products/wild-grouper-cutlet.webp',1,'cutlet'),
               ('tiger-prawns','products/tiger-prawn.webp',0,NULL),
               ('sea-bass','products/seabass-whole.webp',0,NULL)) AS x(slug, key, pos, cut)
  JOIN products p ON p.slug = x.slug
  JOIN media_assets m ON m.storage_key = x.key
  LEFT JOIN option_choices c ON c.code = x.cut;

INSERT INTO product_import_jobs (staff_member_id, update_existing, status, created_count, updated_count, failures, finished_at, created_at) VALUES
  (1, false, 'completed', 2, 0, '[]', '2026-11-03 10:02+08', '2026-11-03 10:00+08'),
  (1, true,  'completed', 0, 3, '[{"line":5,"errors":["Unknown category \"meat\".","Price must be more than 0."]}]', '2026-11-10 16:41+08', '2026-11-10 16:40+08'),
  (4, false, 'queued',    0, 0, '[]', NULL, now());
