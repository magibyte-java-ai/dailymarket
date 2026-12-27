import { ApiError } from "./errors";
import { ENDPOINTS, type EndpointKey } from "./endpoints";
import { cartIdStore, languageStore, sessionStore } from "./session";
import type { PageMeta, Session } from "./types";

const BASE = (import.meta.env.VITE_API_BASE_URL as string | undefined) ?? "/v1";
const TIMEOUT_MS = 15_000;

export type Query = Record<string, string | number | boolean | null | undefined | (string | number)[]>;

export interface CallOptions {
  /** Values for :placeholders in the path, e.g. { id: "DM-888801" }. */
  params?: Record<string, string | number>;
  query?: Query;
  /** JSON body, or FormData for uploads. */
  body?: unknown;
  /** Send an Idempotency-Key (true = generate one). Use it for place order, payment, refunds, wallet changes. */
  idempotencyKey?: string | boolean;
  headers?: Record<string, string>;
  signal?: AbortSignal;
}

/** Builds "/v1/orders/DM-1?x=1" for an endpoint key. */
export function url(key: EndpointKey, params: CallOptions["params"] = {}, query?: Query): string {
  let path: string = ENDPOINTS[key].path;
  path = path.replace(/:(\w+)/g, (_, name: string) => {
    const v = params[name];
    if (v == null) throw new Error(`Missing path param "${name}" for ${key}`);
    return encodeURIComponent(String(v));
  });
  const qs = new URLSearchParams();
  for (const [k, v] of Object.entries(query ?? {})) {
    if (v == null || v === "") continue;
    if (Array.isArray(v)) v.forEach((x) => qs.append(k, String(x)));
    else qs.set(k, String(v));
  }
  const s = qs.toString();
  return `${BASE}${path}${s ? `?${s}` : ""}`;
}

/** The last 50 calls from this tab, newest first (Admin › API settings shows "Recent calls"). */
export interface CallLogEntry {
  method: string;
  url: string;
  at: string;
  status?: number;
  error?: string;
}
export const callLog: CallLogEntry[] = [];
function logCall(entry: CallLogEntry) {
  callLog.unshift(entry);
  if (callLog.length > 50) callLog.length = 50;
}

let refreshing: Promise<Session | null> | null = null;

async function refreshSession(): Promise<Session | null> {
  const s = sessionStore.get();
  if (!s?.refreshToken) return null;
  refreshing ??= (async () => {
    try {
      const res = await fetch(url("auth.refresh"), {
        method: "POST",
        headers: { "Content-Type": "application/json", Accept: "application/json" },
        body: JSON.stringify({ refreshToken: s.refreshToken }),
      });
      if (!res.ok) throw new Error("refresh failed");
      const body = await res.json();
      const next = { ...s, ...(body.data as Session) };
      sessionStore.set(next);
      return next;
    } catch {
      sessionStore.set(null);
      return null;
    } finally {
      refreshing = null;
    }
  })();
  return refreshing;
}

async function send(key: EndpointKey, opts: CallOptions, retried = false): Promise<Response> {
  const { method } = ENDPOINTS[key];
  const headers: Record<string, string> = { Accept: "application/json", "Accept-Language": languageStore.get(), ...opts.headers };
  const session = sessionStore.get();
  if (session?.token) headers.Authorization = `Bearer ${session.token}`;
  const cartId = cartIdStore.get();
  if (cartId) headers["X-Cart-Id"] = cartId;
  if (opts.idempotencyKey) {
    headers["Idempotency-Key"] = opts.idempotencyKey === true ? crypto.randomUUID() : opts.idempotencyKey;
  }
  let body: BodyInit | undefined;
  if (opts.body instanceof FormData) body = opts.body;
  else if (opts.body !== undefined) {
    headers["Content-Type"] = "application/json";
    body = JSON.stringify(opts.body);
  }

  const timeout = AbortSignal.timeout(TIMEOUT_MS);
  const signal = opts.signal ? AbortSignal.any([opts.signal, timeout]) : timeout;
  let res: Response;
  const href = url(key, opts.params, opts.query);
  try {
    res = await fetch(href, { method, headers, body, signal });
    logCall({ method, url: href, at: new Date().toISOString(), status: res.status });
  } catch (e) {
    logCall({ method, url: href, at: new Date().toISOString(), error: "network error" });
    if (opts.signal?.aborted) throw e;
    throw ApiError.network(e);
  }

  const newCartId = res.headers.get("X-Cart-Id");
  if (newCartId && newCartId !== cartId && !newCartId.startsWith("c-")) cartIdStore.set(newCartId);

  if (res.status === 401 && session?.refreshToken && !retried && key !== "auth.refresh") {
    const next = await refreshSession();
    if (next) return send(key, opts, true);
  }
  if (!res.ok) throw await ApiError.fromResponse(res);
  return res;
}

/** Calls an endpoint and returns the envelope's `data`. 204 → undefined. */
export async function api<T>(key: EndpointKey, opts: CallOptions = {}): Promise<T> {
  const res = await send(key, opts);
  if (res.status === 204) return undefined as T;
  const type = res.headers.get("Content-Type") ?? "";
  if (!type.includes("json")) return (await res.text()) as T;
  const body = await res.json();
  return (body && typeof body === "object" && "data" in body ? body.data : body) as T;
}

/** Calls a paged list endpoint: { items, meta: { page, pageSize, total } }. */
export async function apiPage<T>(key: EndpointKey, opts: CallOptions = {}): Promise<Paged<T>> {
  const res = await send(key, opts);
  const body = await res.json();
  return { items: (body.data ?? []) as T[], meta: (body.meta ?? { page: 1, pageSize: (body.data ?? []).length, total: (body.data ?? []).length }) as PageMeta };
}

/** Downloads a file response (CSV export, receipt) as a Blob. */
export async function apiBlob(key: EndpointKey, opts: CallOptions = {}): Promise<{ blob: Blob; filename: string }> {
  const res = await send(key, { ...opts, headers: { Accept: "*/*", ...opts.headers } });
  const cd = res.headers.get("Content-Disposition") ?? "";
  const filename = /filename="?([^";]+)"?/.exec(cd)?.[1] ?? "download";
  return { blob: await res.blob(), filename };
}

export interface Paged<T> {
  items: T[];
  meta: PageMeta;
}
