-- Production reference data: the house vendor and the option library
-- (Cutting Type, Packaging Type, Sauces) used by the product editor.

INSERT INTO vendors (code, name) VALUES ('v-daily', 'Daily Market');

INSERT INTO option_groups (code, name, selection_type, is_cut, sort_order) VALUES
  ('cutting',   'Cutting Type',   'single', true,  1),
  ('packaging', 'Packaging Type', 'multi',  false, 2),
  ('sauces',    'Sauces',         'multi',  false, 3);

INSERT INTO option_group_translations (option_group_id, language_code, name)
SELECT g.id, t.lang, t.name
  FROM (VALUES ('cutting','zh','切法'), ('cutting','ms','Jenis Potongan'),
               ('packaging','zh','包装'), ('packaging','ms','Jenis Pembungkusan'),
               ('sauces','zh','酱料'), ('sauces','ms','Sos')) AS t(code, lang, name)
  JOIN option_groups g ON g.code = t.code;

INSERT INTO option_choices (option_group_id, code, name, default_price, sort_order)
SELECT g.id, c.code, c.name, c.price, c.sort
  FROM (VALUES ('cutting','whole-fish','Whole Fish',2.00,1), ('cutting','half-fillet','Half Fillet',4.00,2),
               ('cutting','cutlet','Cutlet',6.00,3), ('cutting','fillet','Fillet',6.00,4),
               ('cutting','slice','Slice',0.00,5), ('cutting','baby-cut','Baby Cut',3.00,6),
               ('cutting','whole','Whole',0.00,7), ('cutting','cut-8-pieces','Cut 8 pieces',0.00,8),
               ('cutting','cut-12-pieces','Cut 12 pieces',0.00,9),
               ('packaging','vacuum-pack','Vacuum Pack',0.00,1),
               ('sauces','chilli-sauce','Chilli Sauce',0.00,1)) AS c(group_code, code, name, price, sort)
  JOIN option_groups g ON g.code = c.group_code;
