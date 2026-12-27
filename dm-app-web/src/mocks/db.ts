/*
 * The mock API's database: named slices of plain data, seeded from the prototype (src/mocks/seed/*.json)
 * on first use and persisted to localStorage, so data you create in the browser (orders, reviews, products…)
 * survives a reload, like the prototype. Admin › Settings can reset it (resetMockDb()).
 *
 * Each domain defines its own slices next to its handlers:
 *   export const orders = defineSlice<Order[]>("orders", () => seedOrders());
 *   orders().push(o); persist();
 */
const STORAGE_KEY = "dm.mockdb.v1";

type Seed<T> = () => T;
const seeds = new Map<string, Seed<unknown>>();
let state: Record<string, unknown> = load();
let saveTimer: ReturnType<typeof setTimeout> | undefined;

function load(): Record<string, unknown> {
  try {
    return JSON.parse(localStorage.getItem(STORAGE_KEY) ?? "{}");
  } catch {
    return {};
  }
}

/** Declares a slice; returns its getter. The seed runs once (first use), then the data lives in localStorage. */
export function defineSlice<T>(name: string, seed: Seed<T>): () => T {
  if (seeds.has(name)) throw new Error(`Mock slice "${name}" defined twice`);
  seeds.set(name, seed as Seed<unknown>);
  return () => {
    if (!(name in state)) {
      state[name] = structuredClone(seed());
      persist();
    }
    return state[name] as T;
  };
}

/** Saves all slices (debounced). Call after every change. */
export function persist() {
  clearTimeout(saveTimer);
  saveTimer = setTimeout(() => {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
    } catch (e) {
      console.warn("[mock] could not save the mock database", e);
    }
  }, 50);
}

/** Back to the prototype's seed data. */
export function resetMockDb() {
  state = {};
  try {
    localStorage.removeItem(STORAGE_KEY);
  } catch {
    /* ignore */
  }
}

/** Sequential ids per prefix that survive reloads: nextId("ord") → 1, 2, 3… */
export const counters = defineSlice<Record<string, number>>("counters", () => ({}));
export function nextId(prefix: string, start = 1): number {
  const c = counters();
  c[prefix] = (c[prefix] ?? start - 1) + 1;
  persist();
  return c[prefix];
}

export const nowIso = () => new Date().toISOString();
