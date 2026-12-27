import type { Session } from "@/api/types";

/** Only same-site paths are allowed as ?next= (no "//evil.com", no absolute URLs). */
export function safeNext(next: string | null | undefined, fallback = "/"): string {
  if (!next || !next.startsWith("/") || next.startsWith("//") || next.startsWith("/\\")) return fallback;
  if (next.startsWith("/login") || next.startsWith("/reset-password") || next.startsWith("/forgot-password")) return fallback;
  return next;
}

/** Where to go after logging in: staff → /admin, customers → ?next= (or home). */
export function destinationFor(session: Pick<Session, "admin">, next: string | null | undefined): string {
  if (session.admin) return safeNext(next, "/admin").startsWith("/admin") ? safeNext(next, "/admin") : "/admin";
  const to = safeNext(next, "/");
  return to.startsWith("/admin") ? "/" : to;
}
