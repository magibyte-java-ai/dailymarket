#!/usr/bin/env node
/* Generates database/ERD.md: Mermaid ER diagrams for all DailyMarket databases, read from the
 * LIVE databases' system catalogues (so they always match the migrations), plus a map of the
 * logical references between databases (parsed from the "→ dm_x.table.id" column comments in
 * the V2__schema.sql files, because cross-database foreign keys can't exist).
 *
 * Usage (needs psql on PATH, or PSQL=<path to psql>):
 *   $env:PGHOST='localhost'; $env:PGPORT='5432'; $env:PGUSER='postgres'; $env:PGPASSWORD='…'
 *   node database/tools/generate-erd.cjs            → writes database/ERD.md and database/erd.json
 */
'use strict';
const fs = require('fs');
const path = require('path');
const { execFileSync } = require('child_process');

const root = path.resolve(__dirname, '..');
const SERVICES = ['identity', 'customer', 'catalog', 'content', 'pricing', 'inventory', 'order', 'payment',
  'loyalty', 'delivery', 'review', 'care', 'notification', 'audit'];
const PLATFORM = new Set(['outbox_events', 'inbox_events', 'idempotency_keys', 'schema_migrations']);
const psql = process.env.PSQL || 'psql';

const META_SQL = `
WITH t AS (
  SELECT c.oid, c.relname, c.relkind = 'p' AS partitioned, obj_description(c.oid, 'pg_class') AS comment
    FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace AND n.nspname = 'public'
   WHERE c.relkind IN ('r','p') AND NOT c.relispartition
)
SELECT json_build_object(
  'tables', (SELECT json_agg(json_build_object(
      'name', t.relname, 'partitioned', t.partitioned, 'comment', t.comment,
      'columns', (SELECT json_agg(json_build_object(
          'name', a.attname, 'type', format_type(a.atttypid, a.atttypmod), 'notnull', a.attnotnull,
          'pk', EXISTS (SELECT 1 FROM pg_constraint k WHERE k.conrelid = t.oid AND k.contype = 'p' AND a.attnum = ANY (k.conkey)),
          'uk', EXISTS (SELECT 1 FROM pg_constraint k WHERE k.conrelid = t.oid AND k.contype = 'u' AND k.conkey = ARRAY[a.attnum]),
          'fk', EXISTS (SELECT 1 FROM pg_constraint k WHERE k.conrelid = t.oid AND k.contype = 'f' AND a.attnum = ANY (k.conkey))
        ) ORDER BY a.attnum)
        FROM pg_attribute a WHERE a.attrelid = t.oid AND a.attnum > 0 AND NOT a.attisdropped)
    ) ORDER BY t.relname) FROM t),
  'foreign_keys', (SELECT json_agg(json_build_object(
      'name', k.conname, 'child', ct.relname, 'parent', pt.relname,
      'columns', (SELECT json_agg(a.attname ORDER BY x.ord) FROM unnest(k.conkey) WITH ORDINALITY x(attnum, ord)
                    JOIN pg_attribute a ON a.attrelid = k.conrelid AND a.attnum = x.attnum),
      'nullable', EXISTS (SELECT 1 FROM unnest(k.conkey) x(attnum) JOIN pg_attribute a ON a.attrelid = k.conrelid AND a.attnum = x.attnum WHERE NOT a.attnotnull),
      'unique', EXISTS (SELECT 1 FROM pg_constraint u WHERE u.conrelid = k.conrelid AND u.contype IN ('u','p') AND u.conkey::int[] @> k.conkey::int[] AND u.conkey::int[] <@ k.conkey::int[]),
      'on_delete', k.confdeltype, 'on_update', k.confupdtype
    ) ORDER BY ct.relname, k.conname)
    FROM pg_constraint k
    JOIN pg_class ct ON ct.oid = k.conrelid AND NOT ct.relispartition
    JOIN pg_class pt ON pt.oid = k.confrelid
    JOIN pg_namespace n ON n.oid = ct.relnamespace AND n.nspname = 'public'
   WHERE k.contype = 'f'),
  'views', (SELECT json_agg(viewname ORDER BY viewname) FROM pg_views WHERE schemaname = 'public')
);`;

const ACTION = { a: 'NO ACTION', r: 'RESTRICT', c: 'CASCADE', n: 'SET NULL', d: 'SET DEFAULT' };

function shortType(t) {
  return t
    .replace(/timestamp with time zone/, 'timestamptz')
    .replace(/time without time zone/, 'time')
    .replace(/character varying/, 'varchar')
    .replace(/character\((\d+)\)/, 'char$1')
    .replace(/numeric\((\d+),(\d+)\)/, 'numeric_$1_$2')
    .replace(/\[\]$/, '_array')
    .replace(/[^A-Za-z0-9_]/g, '_');
}

// Logical (cross-database) references from the "-- → dm_x.table.id" comments in V2__schema.sql.
function crossReferences(svc) {
  const file = path.join(root, svc, 'V2__schema.sql');
  if (!fs.existsSync(file)) return [];
  const out = [];
  let table = null;
  for (const line of fs.readFileSync(file, 'utf8').split(/\r?\n/)) {
    const ct = line.match(/^CREATE TABLE (\w+)/);
    if (ct) table = ct[1];
    const ref = line.match(/^\s+(\w+)\s+.*?--.*?→\s*dm_(\w+)\.(\w+)\.(\w+)/);
    if (table && ref) out.push({ table, column: ref[1], targetDb: ref[2], targetTable: ref[3], targetColumn: ref[4] });
  }
  return out;
}

const model = {};
for (const svc of SERVICES) {
  const db = `dm_${svc}`;
  const raw = execFileSync(psql, ['-X', '-q', '-t', '-A', '-d', db, '-c', META_SQL], { encoding: 'utf8', env: { ...process.env, PGCLIENTENCODING: 'UTF8' } });
  const meta = JSON.parse(raw.trim());
  meta.tables = (meta.tables || []).filter((t) => !PLATFORM.has(t.name));
  meta.foreign_keys = (meta.foreign_keys || []).filter((f) => !PLATFORM.has(f.child));
  meta.views = meta.views || [];
  meta.cross = crossReferences(svc);
  model[db] = meta;
}

// ---------- render Markdown + Mermaid ----------
const md = [];
md.push('# DailyMarket DM 2.0: entity-relationship diagrams');
md.push('');
md.push('**Generated** by `database/tools/generate-erd.cjs` from the live databases\' system catalogues. Do not edit by hand: change the migrations, rebuild, and re-run the generator.');
md.push('');
md.push('* **Symbols:** `PK` primary key, `FK` foreign key, `UK` unique.');
md.push('* **Lines:** `||--o{` one-to-many, `||--o|` one-to-one, and `|o--o{` is an optional parent (nullable FK).');
md.push('* **Not shown:** every database also has the shared `outbox_events`, `inbox_events` and `idempotency_keys` tables (`common/V1__platform.sql`).');
md.push('* **Money:** `numeric_12_2` is `numeric(12,2)`, in MYR.');
md.push('');

// overview: databases and their logical references
md.push('## Databases and how they reference each other');
md.push('');
md.push('Each microservice owns one database. Arrows are **logical references** (an id stored in one database that points at a row owned by another). PostgreSQL can\'t enforce foreign keys across databases, so the services keep these in step through Kafka events.');
md.push('');
md.push('```mermaid');
md.push('flowchart LR');
for (const db of Object.keys(model)) {
  const m = model[db];
  const n = (k, word) => `${k} ${word}${k === 1 ? '' : 's'}`;
  md.push(`  ${db}["${db}<br/>${n(m.tables.length, 'table')} · ${n(m.views.length, 'view')}"]`);
}
const edges = {};
for (const [db, m] of Object.entries(model)) {
  for (const r of m.cross) {
    const key = `${db}->dm_${r.targetDb}`;
    (edges[key] ||= new Set()).add(`${r.targetTable}`);
  }
}
for (const [key, targets] of Object.entries(edges).sort()) {
  const [from, to] = key.split('->');
  md.push(`  ${from} -. "${[...targets].sort().join(', ')}" .-> ${to}`);
}
md.push('```');
md.push('');

for (const [db, m] of Object.entries(model)) {
  md.push(`## ${db}`);
  md.push('');
  md.push(`${m.tables.length} ${m.tables.length === 1 ? 'table' : 'tables'}${m.views.length ? `, views: ${m.views.map((v) => '`' + v + '`').join(', ')}` : ''}.`);
  md.push('');
  md.push('```mermaid');
  md.push('erDiagram');
  for (const t of m.tables) {
    md.push(`  ${t.name} {`);
    for (const c of t.columns) {
      const keys = [c.pk && 'PK', c.fk && 'FK', !c.pk && c.uk && 'UK'].filter(Boolean).join(', ');
      md.push(`    ${shortType(c.type)} ${c.name}${keys ? ' ' + keys : ''}`);
    }
    md.push('  }');
  }
  for (const f of m.foreign_keys) {
    const left = f.nullable ? '|o' : '||';
    const right = f.unique ? 'o|' : 'o{';
    md.push(`  ${f.parent} ${left}--${right} ${f.child} : "${f.columns.join(', ')}"`);
  }
  md.push('```');
  md.push('');
  if (m.foreign_keys.length) {
    md.push('| Foreign key | References | On delete | On update |');
    md.push('|---|---|---|---|');
    for (const f of m.foreign_keys) {
      md.push(`| \`${f.child}(${f.columns.join(', ')})\` | \`${f.parent}\` | ${ACTION[f.on_delete]} | ${ACTION[f.on_update]} |`);
    }
    md.push('');
  }
  if (m.cross.length) {
    md.push('References to other databases (logical, not enforced by PostgreSQL):');
    md.push('');
    md.push('| Column | Points at |');
    md.push('|---|---|');
    for (const r of m.cross) md.push(`| \`${r.table}.${r.column}\` | \`dm_${r.targetDb}.${r.targetTable}.${r.targetColumn}\` |`);
    md.push('');
  }
  const partitioned = m.tables.filter((t) => t.partitioned).map((t) => '`' + t.name + '`');
  const appendOnly = m.tables.filter((t) => (t.comment || '').startsWith('APPEND-ONLY')).map((t) => '`' + t.name + '`');
  if (partitioned.length) md.push(`Partitioned by month: ${partitioned.join(', ')}.  `);
  if (appendOnly.length) md.push(`Append-only (the app role can't UPDATE or DELETE): ${appendOnly.join(', ')}.`);
  md.push('');
}

fs.writeFileSync(path.join(root, 'ERD.md'), md.join('\n'));
fs.writeFileSync(path.join(root, 'erd.json'), JSON.stringify(model, null, 1));
const totals = Object.values(model).reduce((s, m) => ({ t: s.t + m.tables.length, f: s.f + m.foreign_keys.length, x: s.x + m.cross.length, v: s.v + m.views.length }), { t: 0, f: 0, x: 0, v: 0 });
console.log(`ERD.md written: ${Object.keys(model).length} databases, ${totals.t} tables, ${totals.v} views, ${totals.f} foreign keys, ${totals.x} cross-database references`);
