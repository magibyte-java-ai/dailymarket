import { delay, http, HttpResponse, type DefaultBodyType, type HttpResponseResolver, type PathParams } from "msw";
import { ENDPOINTS, type EndpointKey } from "@/api/endpoints";
import type { Lang } from "@/api/types";
import { sessions, users, type MockUser } from "./shared";

/*
 * Helpers for writing mock handlers that behave like the Spring Boot backend:
 * same paths (from the endpoint table), { data, meta } envelopes, RFC 7807 problems, auth from the token.
 *
 *   route("orders.get", async ({ request, params }) => {
 *     const user = requireCustomer(request);
 *     const order = orders().find((o) => o.id === params.id && o.customerId === user.id);
 *     if (!order) return notFound("order", params.id);
 *     return ok(toOrderView(order));
 *   });
 */
const BASE = (import.meta.env.VITE_API_BASE_URL as string | undefined) ?? "/v1";

type Resolver = HttpResponseResolver<PathParams, DefaultBodyType, DefaultBodyType>;

export function route(key: EndpointKey, resolver: Resolver) {
  const { method, path } = ENDPOINTS[key];
  const fn = { GET: http.get, POST: http.post, PUT: http.put, PATCH: http.patch, DELETE: http.delete }[method];
  return fn(BASE + path, async (info) => {
    await delay(120 + Math.random() * 240); // feel like a network
    try {
      return await resolver(info);
    } catch (e) {
      if (e instanceof Response) return e;
      console.error(`[mock] ${key} failed`, e);
      return problem(500, "SERVER_ERROR", "SERVER_ERROR", "Mock handler crashed: " + (e as Error).message);
    }
  });
}

// ---- responses ----
export const ok = <T>(data: T, init?: ResponseInit) => HttpResponse.json({ data } as never, init);
export const created = <T>(data: T, location?: string) =>
  HttpResponse.json({ data } as never, { status: 201, headers: location ? { Location: location } : undefined });
export const noContent = () => new HttpResponse(null, { status: 204 });

/** Pages a full list using ?page=1&pageSize=20 (1-based), like the backend. */
export function paged<T>(request: Request, items: T[], extraMeta: Record<string, unknown> = {}) {
  const q = new URL(request.url).searchParams;
  const page = Math.max(1, Number(q.get("page") ?? 1) || 1);
  const pageSize = Math.min(100, Math.max(1, Number(q.get("pageSize") ?? 20) || 20));
  const slice = items.slice((page - 1) * pageSize, page * pageSize);
  return HttpResponse.json({ data: slice, meta: { page, pageSize, total: items.length, ...extraMeta } } as never);
}

export function problem(status: number, code: string, reason: string, detail: string, fields?: Record<string, string>) {
  return HttpResponse.json(
    { type: `https://api.dailymarket.com.my/problems/${code.toLowerCase().replace(/_/g, "-")}`, title: code, status, detail, code, reason, ...(fields ? { fields } : {}) } as never,
    { status, headers: { "Content-Type": "application/problem+json" } },
  );
}
export const notFound = (entity: string, id: unknown) => problem(404, "NOT_FOUND", "NOT_FOUND", `${entity} ${String(id)} was not found`);
export const invalid = (fields: Record<string, string>) => problem(400, "VALIDATION_FAILED", "VALIDATION_FAILED", "Some fields need fixing", fields);
export const rule = (reason: string, detail: string) => problem(422, "BUSINESS_RULE", reason, detail);
export const conflict = (reason: string, detail: string) => problem(409, "CONFLICT", reason, detail);

// ---- request helpers ----
export async function body<T = Record<string, unknown>>(request: Request): Promise<T> {
  try {
    return (await request.json()) as T;
  } catch {
    return {} as T;
  }
}

export const query = (request: Request) => new URL(request.url).searchParams;

export function lang(request: Request): Lang {
  const l = request.headers.get("Accept-Language") ?? "en";
  return (["zh", "ms"].includes(l) ? l : "en") as Lang;
}

/** The logged-in user from the Bearer token, or null for guests. */
export function currentUser(request: Request): MockUser | null {
  const token = request.headers.get("Authorization")?.replace(/^Bearer /, "");
  if (!token) return null;
  const s = sessions().find((x) => x.token === token);
  if (!s || new Date(s.expiresAt).getTime() < Date.now()) return null;
  return users().find((u) => u.id === s.userId) ?? null;
}

/** Logged-in customer, or throws 401/403 (handled by route()). */
export function requireCustomer(request: Request): MockUser {
  const u = currentUser(request);
  if (!u) throw problem(401, "UNAUTHENTICATED", "UNAUTHENTICATED", "Please log in to continue");
  if (u.kind !== "customer") throw problem(403, "FORBIDDEN", "FORBIDDEN", "Customer account required");
  return u;
}

/** Staff with an optional permission, or throws 401/403. */
export function requireAdmin(request: Request, permission?: string): MockUser {
  const u = currentUser(request);
  if (!u) throw problem(401, "UNAUTHENTICATED", "UNAUTHENTICATED", "Please log in to continue");
  if (u.kind !== "staff") throw problem(403, "FORBIDDEN", "FORBIDDEN", "You don't have permission to do this");
  if (permission && !(u.permissions ?? []).some((p) => p === "*" || p === permission)) {
    throw problem(403, "FORBIDDEN", "FORBIDDEN", `Your role doesn't include "${permission}"`);
  }
  return u;
}

/** The cart id: c-<customerId> for customers, the X-Cart-Id header for guests (null if none yet). */
export function cartKey(request: Request): string | null {
  const u = currentUser(request);
  if (u?.kind === "customer") return `c-${u.id}`;
  return request.headers.get("X-Cart-Id");
}
