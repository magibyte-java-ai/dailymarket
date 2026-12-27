#!/usr/bin/env node
/* Generates the FULL demo data set from the clickable prototype (103 products):
 *   database/seed/demo/catalog.sql    → dm_catalog   categories, subcategories, products, translations,
 *                                                     tags, variants, option prices, photos
 *   database/seed/demo/inventory.sql  → dm_inventory opening stock + stock journal
 *   database/seed/demo/review.sql     → dm_review    demo reviews, store replies, photos, helpful votes
 *
 * Usage:  node database/seed/generate-demo-seed.cjs
 * Load:   .\database\setup.ps1 -LoadDemoData           (catalog first; setup.ps1 passes the
 *                                                       catalogue's ids to inventory and review)
 * Rules
 *  - Reads the prototype's own finished data (DM.data after data.js runs) and its translation
 *    helpers (DM.L, DM.t), so names match what the prototype shows.
 *  - No hand-made ids: rows are looked up by natural keys (slug, code). Inventory and review
 *    resolve product ids through the temp table catalog_ids that setup.ps1 creates.
 *  - Load-once: inserts use ON CONFLICT DO NOTHING, so loading again never overwrites admin edits.
 *  - Money is numeric ringgit (RM 18.90 → 18.90). Weighed products keep one stock pool in grams.
 */
'use strict';
const fs = require('fs');
const path = require('path');
const vm = require('vm');
const crypto = require('crypto');

const repo = path.resolve(__dirname, '..', '..');
const proto = path.join(repo, 'prototype');
const outDir = path.join(__dirname, 'demo');
const STOCK_STORE = 'mont-kiara';        // stock is held where orders are packed
const STEP_G = 50;
const MAX_PHOTOS = 8;
const MAX_BYTES = 5 * 1024 * 1024;
const TAXABLE = ['ready', 'frozen', 'dry'];   // SST categories (prototype RULES.taxableCategories)

// ---------- load the prototype ----------
let LANG = 'en';
const ctx = { console, localStorage: { getItem() { return null; }, setItem() {} } };
ctx.window = ctx;
ctx.DM = { store: { getLang: () => LANG } };
vm.createContext(ctx);
for (const f of ['data.js', 'i18n.js', 'i18n-data.js']) {
  vm.runInContext(fs.readFileSync(path.join(proto, 'js', f), 'utf8'), ctx, { filename: f });
}
const DM = ctx.DM;
const d = DM.data;
const inLang = (l, fn) => { LANG = l; try { return fn(); } finally { LANG = 'en'; } };

// ---------- helpers ----------
const q = (s) => (s == null ? 'NULL' : `'${String(s).replace(/'/g, "''")}'`);
const j = (o) => `${q(JSON.stringify(o))}::jsonb`;
const rm = (v) => Number(v).toFixed(2);
const slug = (s) => String(s).toLowerCase().replace(/&/g, 'and').replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '');
const customerId = (name) => BigInt('0x' + crypto.createHash('sha256').update('dm-demo-customer:' + name).digest('hex').slice(0, 13)).toString();
const warnings = [];
const misnamedWebp = new Set();
/** Translation for a language, or null when it just repeats English. */
const tr = (lang, fn) => { const en = inLang('en', fn); const v = inLang(lang, fn); return v && v !== en ? v : null; };

function imageInfo(rel) {
  const file = path.join(proto, rel);
  if (!fs.existsSync(file)) { warnings.push(`missing image ${rel}`); return null; }
  const buf = fs.readFileSync(file);
  // Detect the real format from the file's bytes (most prototype .png/.jpg files are really WebP).
  const isPng = buf.slice(0, 8).equals(Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]));
  const isJpeg = buf[0] === 0xff && buf[1] === 0xd8;
  const isWebp = buf.toString('ascii', 0, 4) === 'RIFF' && buf.toString('ascii', 8, 12) === 'WEBP';
  let width = 0, height = 0, type;
  if (isWebp) {
    type = 'image/webp';
    const chunk = buf.toString('ascii', 12, 16);
    if (chunk === 'VP8 ') { width = buf.readUInt16LE(26) & 0x3fff; height = buf.readUInt16LE(28) & 0x3fff; }
    else if (chunk === 'VP8L') {
      const [b0, b1, b2, b3] = [buf[21], buf[22], buf[23], buf[24]];
      width = 1 + (((b1 & 0x3f) << 8) | b0);
      height = 1 + (((b3 & 0x0f) << 10) | (b2 << 2) | ((b1 & 0xc0) >> 6));
    } else if (chunk === 'VP8X') { width = 1 + buf.readUIntLE(24, 3); height = 1 + buf.readUIntLE(27, 3); }
    if (path.extname(file).toLowerCase() !== '.webp') misnamedWebp.add(rel);
  } else if (isPng) {
    type = 'image/png'; width = buf.readUInt32BE(16); height = buf.readUInt32BE(20);
  } else if (isJpeg) {
    type = 'image/jpeg';
    let o = 2;
    while (o < buf.length) {
      if (buf[o] !== 0xff) { o++; continue; }
      const m = buf[o + 1];
      const len = buf.readUInt16BE(o + 2);
      if (m >= 0xc0 && m <= 0xcf && ![0xc4, 0xc8, 0xcc].includes(m)) { height = buf.readUInt16BE(o + 5); width = buf.readUInt16BE(o + 7); break; }
      o += 2 + len;
    }
  }
  if (!type || !width || !height) { warnings.push(`unreadable image ${rel}`); return null; }
  if (buf.length > MAX_BYTES) warnings.push(`${rel} is ${(buf.length / 1048576).toFixed(1)} MB (upload limit is 5 MB)`);
  return { key: rel.replace(/^img\//, ''), type, width, height, size: Math.min(buf.length, MAX_BYTES) };
}

const header = (title) => [
  `-- ${title}`,
  '-- GENERATED by database/seed/generate-demo-seed.cjs from prototype/js/data.js. Do not edit by hand.',
  '-- Load-once: inserts use ON CONFLICT DO NOTHING, so loading again changes nothing.',
  '',
];

// =====================================================================
// catalog
// =====================================================================
const cat = header(`Demo catalogue for dm_catalog (${d.products.length} products)`);
let variantCount = 0, photoCount = 0, choiceCount = 0;
const stockRows = [];
const media = new Set();

d.categories.forEach((c, ci) => {
  const image = c.image || (d.categoryPhotos && d.categoryPhotos[c.id] ? `img/categories/${d.categoryPhotos[c.id]}` : null);
  cat.push(`INSERT INTO categories (slug, name, emoji, image_url, tax_class, sort_order) VALUES (${q(c.id)}, ${q(c.label)}, ${q(c.emoji)}, ${q(image && image.replace(/^img\//, ''))}, ${q(TAXABLE.includes(c.id) ? 'sst' : 'exempt')}, ${ci + 1}) ON CONFLICT DO NOTHING;`);
  for (const lang of ['zh', 'ms']) {
    const name = tr(lang, () => DM.t(c.label));
    if (name) cat.push(`INSERT INTO category_translations (category_id, language_code, name) SELECT id, ${q(lang)}, ${q(name)} FROM categories WHERE slug = ${q(c.id)} ON CONFLICT DO NOTHING;`);
  }
  (c.subcategories || []).forEach((s, si) => {
    cat.push(`INSERT INTO subcategories (category_id, slug, name, sort_order) SELECT id, ${q(s.id)}, ${q(s.label)}, ${si + 1} FROM categories WHERE slug = ${q(c.id)} ON CONFLICT DO NOTHING;`);
    for (const lang of ['zh', 'ms']) {
      const name = tr(lang, () => DM.t(s.label));
      if (name) cat.push(`INSERT INTO subcategory_translations (subcategory_id, language_code, name) SELECT s.id, ${q(lang)}, ${q(name)} FROM subcategories s JOIN categories c ON c.id = s.category_id WHERE c.slug = ${q(c.id)} AND s.slug = ${q(s.id)} ON CONFLICT DO NOTHING;`);
    }
  });
});
const allTags = [...new Set(d.products.flatMap((p) => p.tags || []))];
cat.push(`INSERT INTO tags (name) VALUES ${allTags.map((t) => `(${q(t)})`).join(', ')} ON CONFLICT DO NOTHING;`);
const vendors = [...new Set(d.products.map((p) => p.vendorId || 'v-daily'))];
for (const v of vendors) {
  const name = ((d.vendors || []).find((x) => x.id === v) || {}).name || v;
  cat.push(`INSERT INTO vendors (code, name) VALUES (${q(v)}, ${q(name)}) ON CONFLICT DO NOTHING;`);
}
cat.push('');

const P = (slugValue) => `(SELECT id FROM products WHERE slug = ${q(slugValue)})`;
for (const p of d.products) {
  if (!/^[a-z0-9-]+$/.test(p.id)) throw new Error(`Product id not a valid slug: ${p.id}`);
  if (!p.subcategory) { warnings.push(`${p.id}: no subcategory, skipped`); continue; }
  const weighed = Array.isArray(p.weightPoints) && p.weightPoints.length > 0;
  const minPrice = Math.min(...p.variants.map((v) => Number(v.price)));
  const compareAt = p.compareAt && Number(p.compareAt) > minPrice ? rm(p.compareAt) : 'NULL';

  cat.push(`-- ${p.id}`);
  cat.push(
    'INSERT INTO products (slug, category_id, subcategory_id, vendor_id, name, description, nutrition_info, serving_suggestion, specs, ' +
      'is_weighed, weight_step_grams, max_weight_options, compare_at_price, is_new, status, source) ' +
      `SELECT ${q(p.id)}, c.id, s.id, v.id, ${q(p.name)}, ${q(p.description)}, ${q(p.info && p.info.nutrition)}, ${q(p.info && p.info.served)}, ${j(p.specs || {})}, ` +
      `${weighed}, ${weighed ? STEP_G : 'NULL'}, ${weighed ? Math.min(50, Number(p.maxOptions) || p.variants.length) : 'NULL'}, ${compareAt}, ${!!p.isNew}, 'active', 'demo' ` +
      `FROM categories c JOIN subcategories s ON s.category_id = c.id AND s.slug = ${q(p.subcategory)} JOIN vendors v ON v.code = ${q(p.vendorId || 'v-daily')} ` +
      `WHERE c.slug = ${q(p.category)} ON CONFLICT DO NOTHING;`
  );
  for (const lang of ['zh', 'ms']) {
    const name = tr(lang, () => DM.L.name(p));
    if (!name) continue;
    const desc = tr(lang, () => DM.L.desc(p));
    const nut = tr(lang, () => DM.L.info(p, 'nutrition'));
    const srv = tr(lang, () => DM.L.info(p, 'served'));
    cat.push(`INSERT INTO product_translations (product_id, language_code, name, description, nutrition_info, serving_suggestion) SELECT ${P(p.id)}, ${q(lang)}, ${q(name)}, ${q(desc)}, ${q(nut)}, ${q(srv)} ON CONFLICT DO NOTHING;`);
  }
  if ((p.tags || []).length) {
    cat.push(`INSERT INTO product_tags (product_id, tag_id) SELECT ${P(p.id)}, id FROM tags WHERE name IN (${p.tags.map(q).join(', ')}) ON CONFLICT DO NOTHING;`);
  }

  // every selectable size; is_price_point marks the weights the admin priced
  const points = new Set(weighed ? p.weightPoints.map((w) => w.g) : []);
  const codes = new Set();
  const rows = p.variants.map((v, vi) => {
    let code = slug(v.id);
    if (codes.has(code)) code = `${code}-${vi}`;
    codes.add(code);
    variantCount++;
    if (!weighed) stockRows.push({ slug: p.id, code, unit: 'each', qty: Number(v.stock) || 0 });
    return `(${q(code)}, ${q(`${p.id}-${code}`.toUpperCase())}, ${q(v.label)}, ${v.grams || 'NULL'}, ${rm(v.price)}, ${weighed ? points.has(v.grams) : true}, ${vi + 1})`;
  });
  cat.push(`INSERT INTO product_variants (product_id, code, sku, label, grams, price, is_price_point, sort_order) SELECT ${P(p.id)}, x.code, x.sku, x.label, x.grams::integer, x.price::numeric, x.is_price_point, x.sort_order FROM (VALUES ${rows.join(', ')}) AS x(code, sku, label, grams, price, is_price_point, sort_order) ON CONFLICT DO NOTHING;`);
  if (weighed) {
    // one pool in grams: the most any priced point represents (stock × grams)
    stockRows.push({ slug: p.id, code: null, unit: 'gram', qty: Math.max(...p.weightPoints.map((w) => (Number(w.stock) || 0) * w.g)) });
  }

  // option groups and this product's choice prices
  (p.optionGroups || []).forEach((g, gi) => {
    if (!g.choices || !g.choices.length) return;
    cat.push(`INSERT INTO product_option_groups (product_id, option_group_id, sort_order) SELECT ${P(p.id)}, id, ${gi + 1} FROM option_groups WHERE code = ${q(g.id)} ON CONFLICT DO NOTHING;`);
    const choices = g.choices.map((c) => `(${q(slug(c.label))}, ${rm(c.price || 0)})`);
    choiceCount += g.choices.length;
    cat.push(
      `INSERT INTO product_option_choices (product_id, option_group_id, option_choice_id, price) SELECT ${P(p.id)}, c.option_group_id, c.id, x.price ` +
        `FROM (VALUES ${choices.join(', ')}) AS x(code, price) JOIN option_choices c ON c.code = x.code JOIN option_groups g ON g.id = c.option_group_id AND g.code = ${q(g.id)} ON CONFLICT DO NOTHING;`
    );
  });

  // photos: cover first, max 8; cut photos linked to their cut choice
  const imgs = [...new Set(p.images || [])];
  if (imgs.length > MAX_PHOTOS) warnings.push(`${p.id}: ${imgs.length} photos, keeping the first ${MAX_PHOTOS}`);
  const cutFor = {};
  for (const [cut, img] of Object.entries(p.cutImages || {})) if (!(img in cutFor)) cutFor[img] = cut;
  imgs.slice(0, MAX_PHOTOS).forEach((rel, pos) => {
    const info = imageInfo(rel);
    if (!info) return;
    if (!media.has(info.key)) {
      media.add(info.key);
      cat.push(`INSERT INTO media_assets (purpose, storage_key, content_type, width_px, height_px, size_bytes) VALUES ('product', ${q(info.key)}, ${q(info.type)}, ${info.width}, ${info.height}, ${info.size}) ON CONFLICT DO NOTHING;`);
    }
    photoCount++;
    const cut = cutFor[rel];
    const cutSql = cut ? `(SELECT c.id FROM option_choices c JOIN option_groups g ON g.id = c.option_group_id WHERE g.is_cut AND c.code = ${q(slug(cut))})` : 'NULL';
    cat.push(`INSERT INTO product_images (product_id, media_asset_id, position, cut_option_choice_id) SELECT ${P(p.id)}, m.id, ${pos}, ${cutSql} FROM media_assets m WHERE m.storage_key = ${q(info.key)} ON CONFLICT DO NOTHING;`);
  });
  cat.push('');
}

// =====================================================================
// inventory (product ids come from catalog_ids, created by setup.ps1)
// =====================================================================
const inv = header('Demo opening stock for dm_inventory');
inv.push(`-- All stock is held at store '${STOCK_STORE}'. Packs: one row per size (units). Weighed: one pool per product (grams).`);
inv.push('WITH r (product_slug, variant_code, unit, on_hand) AS (VALUES');
inv.push(stockRows.map((r) => `  (${q(r.slug)}, ${q(r.code)}, ${q(r.unit)}, ${r.qty})`).join(',\n'));
inv.push('),');
inv.push('ins AS (');
inv.push('  INSERT INTO stock_levels (store_id, product_id, variant_id, unit, on_hand_quantity)');
inv.push(`  SELECT s.id, p.product_id, v.variant_id, r.unit, r.on_hand::integer`);
inv.push('    FROM r');
inv.push(`    JOIN stores s ON s.code = ${q(STOCK_STORE)}`);
inv.push('    JOIN (SELECT DISTINCT product_slug, product_id FROM catalog_ids) p ON p.product_slug = r.product_slug');
inv.push('    LEFT JOIN catalog_ids v ON v.product_slug = r.product_slug AND v.variant_code = r.variant_code');
inv.push('   WHERE r.variant_code IS NULL OR v.variant_id IS NOT NULL');
inv.push('  ON CONFLICT DO NOTHING');
inv.push('  RETURNING id, on_hand_quantity');
inv.push(')');
inv.push('INSERT INTO stock_movements (stock_level_id, quantity_change, on_hand_after, reason, note)');
inv.push("SELECT id, on_hand_quantity, on_hand_quantity, 'count', 'Opening stock (demo data)' FROM ins WHERE on_hand_quantity > 0;");

// =====================================================================
// reviews
// =====================================================================
const rev = header('Demo reviews for dm_review');
rev.push('-- Reviewer customer ids are derived from the reviewer name; those demo accounts do not exist in');
rev.push('-- dm_identity / dm_customer. order_id is NULL (no demo orders), so none show "Verified buyer".');
rev.push("-- Helpful counts become anonymous votes with voter_key 'g:demo-<review>-<n>'.");
rev.push('');
const slugs = new Set(d.products.map((p) => p.id));
const seenPair = new Set();
let reviewCount = 0, reviewPhotos = 0, replies = 0, votes = 0;
for (const r of d.buildSeedReviews()) {
  if (!slugs.has(r.productId)) { warnings.push(`review ${r.id}: unknown product ${r.productId}`); continue; }
  const pair = r.productId + '|' + r.author;
  if (seenPair.has(pair)) { warnings.push(`review ${r.id}: ${r.author} already reviewed ${r.productId}; skipped (one review per customer)`); continue; }
  seenPair.add(pair);
  const body = String(r.text || '').trim();
  if (body.length < 10) { warnings.push(`review ${r.id}: text shorter than 10 characters; skipped`); continue; }
  const cust = customerId(r.author);
  const product = `(SELECT DISTINCT product_id FROM catalog_ids WHERE product_slug = ${q(r.productId)})`;
  const me = `(SELECT id FROM reviews WHERE product_id = ${product} AND customer_id = ${cust})`;
  reviewCount++;
  rev.push(
    'INSERT INTO reviews (product_id, customer_id, author_name, rating, title, body, language_code, status, created_at) VALUES (' +
      [product, cust, q(r.author), Number(r.rating), q(r.title || null), q(body), q('en'), q(String(r.status || 'published').toLowerCase()), `${q(r.date)}::timestamptz`].join(', ') +
      ') ON CONFLICT DO NOTHING;'
  );
  if (r.reply && r.reply.text) {
    replies++;
    rev.push(`INSERT INTO review_replies (review_id, body, author_name, created_at) SELECT ${me}, ${q(r.reply.text)}, ${q(r.reply.by || 'DailyMarket')}, ${q(r.reply.at)}::timestamptz ON CONFLICT DO NOTHING;`);
  }
  (r.photos || []).filter((p) => !String(p).startsWith('data:')).slice(0, 6).forEach((p, pos) => {
    reviewPhotos++;
    rev.push(`INSERT INTO review_photos (review_id, position, image_url) SELECT ${me}, ${pos}, ${q(String(p).replace(/^img\//, ''))} ON CONFLICT DO NOTHING;`);
  });
  const helpful = Math.max(0, Number(r.helpful) || 0);
  if (helpful) {
    votes += helpful;
    rev.push(`INSERT INTO review_votes (review_id, voter_key) SELECT ${me}, 'g:demo-${r.id}-' || n FROM generate_series(1, ${helpful}) AS n ON CONFLICT DO NOTHING;`);
  }
}

// ---------- write ----------
fs.mkdirSync(outDir, { recursive: true });
fs.writeFileSync(path.join(outDir, 'catalog.sql'), cat.join('\n') + '\n');
fs.writeFileSync(path.join(outDir, 'inventory.sql'), inv.join('\n') + '\n');
fs.writeFileSync(path.join(outDir, 'review.sql'), rev.join('\n') + '\n');
console.log(`categories ${d.categories.length}, products ${d.products.length}, variants ${variantCount}, option prices ${choiceCount}, photos ${photoCount} (${media.size} files), stock rows ${stockRows.length}`);
console.log(`reviews ${reviewCount} (photos ${reviewPhotos}, store replies ${replies}, helpful votes ${votes})`);
if (misnamedWebp.size) console.log(`note: ${misnamedWebp.size} photo files are WebP despite a .png/.jpg name; stored with content_type image/webp`);
for (const w of warnings) console.log('warning:', w);
