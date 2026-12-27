#!/usr/bin/env node
/*
 * Exports the HTML prototype's data (prototype/js) as JSON seed files for the mock API (src/mocks/seed/)
 * and copies its images to public/img. Run after the prototype's data changes:  npm run seed
 *
 * The prototype scripts are evaluated in a sandbox exactly as the browser would load them; nothing is
 * re-typed by hand, so the mock data stays identical to the prototype.
 */
const vm = require("vm");
const fs = require("fs");
const path = require("path");

const root = path.resolve(__dirname, "..", "..");
const protoJs = path.join(root, "prototype", "js");
const outDir = path.resolve(__dirname, "..", "src", "mocks", "seed");
const imgSrc = path.join(root, "prototype", "img");
const imgDst = path.resolve(__dirname, "..", "public", "img");

const noop = () => {};
const storage = new Map();
const ctx = {
  console, setTimeout, clearTimeout, setInterval: noop, clearInterval: noop,
  localStorage: { getItem: (k) => storage.get(k) ?? null, setItem: (k, v) => storage.set(k, String(v)), removeItem: (k) => storage.delete(k) },
  document: {
    addEventListener: noop, querySelector: () => null, querySelectorAll: () => [], getElementById: () => null,
    documentElement: { lang: "en" }, createElement: () => ({ style: {}, setAttribute: noop, appendChild: noop }), body: { appendChild: noop },
  },
  navigator: { language: "en" }, location: { hash: "", search: "" }, addEventListener: noop,
};
ctx.window = ctx;
vm.createContext(ctx);

function load(file, patch) {
  let src = fs.readFileSync(path.join(protoJs, file), "utf8");
  if (patch) src = patch(src);
  vm.runInContext(src, ctx, { filename: file });
}

load("api-spec.js");
load("api.js");
load("data.js");
// expose the private dictionaries
load("i18n.js", (s) => s.replace("const DICT = { en: {}, zh: ZH, ms: MS };", "const DICT = { en: {}, zh: ZH, ms: MS }; DM.__dict = DICT;"));
load("i18n-data.js", (s) => s.replace(/^  const (\w+) = \{/gm, "  const $1 = (DM.__i18n = DM.__i18n || {}).$1 = {"));
load("delivery.js", (s) => s.replace(/^  const (ZONES|CONFIG)\s*=/gm, "  const $1 = (DM.__delivery = DM.__delivery || {}).$1 ="));
load("store.js");
load("commerce-ext.js");

const DM = ctx.DM;
const D = DM.data;
const S = DM.store;

/** Deep-copies through JSON and rewrites "img/..." to "/img/..." so Vite serves them from public/. */
const json = (v) => JSON.parse(JSON.stringify(v, (k, x) => (typeof x === "string" && x.startsWith("img/") ? "/" + x : x)));
const write = (name, data) => {
  fs.writeFileSync(path.join(outDir, name), JSON.stringify(json(data), null, 1));
  console.log("wrote", name);
};
const plain = (obj) => Object.fromEntries(Object.entries(obj).filter(([, v]) => typeof v !== "function"));

fs.mkdirSync(outDir, { recursive: true });

const products = (S.getProducts ? S.getProducts() : D.products).map((p) => ({ ...p }));
write("catalog.json", {
  vendors: D.vendors,
  categories: D.categories,
  categoryPhotos: D.categoryPhotos,
  products,
  optionLibrary: D.optionLibrary,
  cutOptions: D.cutOptions,
  builtInProductIds: D.builtInProductIds,
  popularSearches: D.popularSearches,
  searchTerms: D.searchTerms,
});

let reviews = D.reviews;
try {
  const all = [];
  for (const p of products) {
    const r = S.getReviews ? S.getReviews(p.id) : [];
    if (Array.isArray(r)) all.push(...r.map((x) => ({ productId: p.id, ...x })));
  }
  if (all.length) reviews = all;
} catch (e) {
  console.warn("reviews via store failed:", e.message);
}
write("reviews.json", { reviews });

write("delivery.json", {
  shipping: D.shipping, shippingAliases: D.shippingAliases, specialDelivery: D.specialDelivery,
  locations: D.locations, pickupStores: D.pickupStores, pickupSlots: D.pickupSlots, states: D.states,
  zones: (DM.__delivery || {}).ZONES, config: (DM.__delivery || {}).CONFIG,
});
write("commerce.json", {
  coupons: D.coupons, demoCouponUsage: D.demoCouponUsage, paymentMethods: D.paymentMethods,
  banners: D.banners, bannerThemes: D.bannerThemes,
});
write("i18n.json", { languages: DM.languages, zh: DM.__dict.zh, ms: DM.__dict.ms, data: DM.__i18n || {} });
write("api-spec.json", { endpoints: DM.apiSpec.endpoints, models: DM.apiSpec.models, errorShape: DM.apiSpec.errorShape });

// endpoint table (method, path, description) from api.js
const apiSrc = fs.readFileSync(path.join(protoJs, "api.js"), "utf8");
const endpoints = {};
for (const m of apiSrc.matchAll(/^\s*"([\w.]+)":\s*\["(\w+)",\s*"([^"]+)",\s*"([^"]*)"\]/gm)) {
  endpoints[m[1]] = { method: m[2], path: m[3], description: m[4] };
}
write("endpoints.json", endpoints);
console.log(Object.keys(endpoints).length, "endpoints,", products.length, "products,", reviews.length, "reviews");

// images
function copyDir(src, dst) {
  fs.mkdirSync(dst, { recursive: true });
  for (const e of fs.readdirSync(src, { withFileTypes: true })) {
    const s = path.join(src, e.name), d = path.join(dst, e.name);
    if (e.isDirectory()) copyDir(s, d);
    else if (!fs.existsSync(d) || fs.statSync(d).size !== fs.statSync(s).size) fs.copyFileSync(s, d);
  }
}
if (fs.existsSync(imgSrc)) {
  copyDir(imgSrc, imgDst);
  console.log("copied images to public/img");
}
