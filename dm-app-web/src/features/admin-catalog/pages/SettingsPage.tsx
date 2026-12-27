import { useState } from "react";
import { ChevronDown, RotateCcw } from "lucide-react";
import { callLog } from "@/api/client";
import { ENDPOINTS, type EndpointKey } from "@/api/endpoints";
import { ConfirmButton, PageHeader } from "@/components/admin/parts";
import { LoadingBlock } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { useApiDocs, type ApiDocs } from "../api";
import { RequirePerm, usePageTitle } from "../components/common";

const MODE = (import.meta.env.VITE_API_MODE as string | undefined) === "mock" ? "mock" : "live";
const BASE = (import.meta.env.VITE_API_BASE_URL as string | undefined) ?? "/v1";
const METHOD_CLS: Record<string, string> = { GET: "bg-sky-50 text-sky-700", POST: "bg-emerald-50 text-emerald-700", PUT: "bg-amber-50 text-amber-800", PATCH: "bg-violet-50 text-violet-700", DELETE: "bg-rose-50 text-rose-700" };
const GROUPS: Record<string, string> = { auth: "Login", catalog: "Catalogue", cart: "Cart", wishlist: "Wishlist", promos: "Promotions", delivery: "Delivery", checkout: "Checkout", orders: "Orders", payments: "Payments", account: "Account", contact: "Contact", admin: "Admin" };
const AUTH: Record<string, [string, string]> = { public: ["Public", "bg-muted text-muted-foreground"], shopper: ["Guest or customer", "bg-sky-50 text-sky-700"], customer: ["Logged-in customer", "bg-brand-50 text-brand-700"], admin: ["Admin", "bg-violet-50 text-violet-700"] };

const Method = ({ m }: { m: string }) => <span className={cn("inline-block w-16 rounded px-1.5 py-0.5 text-center font-mono text-[10px] font-bold", METHOD_CLS[m] ?? "bg-muted")}>{m}</span>;
const Json = ({ v }: { v: unknown }) => <pre className="max-h-72 overflow-auto rounded-lg bg-stone-900 p-3 font-mono text-[11px] leading-relaxed text-stone-100">{JSON.stringify(v, null, 2)}</pre>;

export default function SettingsPage() {
  return (
    <RequirePerm perm="settings">
      <Settings />
    </RequirePerm>
  );
}

/** Admin › API settings (prototype admin-api.js): connection, conventions, every endpoint with examples, recent calls. */
function Settings() {
  const { t } = useI18n();
  usePageTitle(t("API settings"));
  const docs = useApiDocs();
  const [resetting, setResetting] = useState(false);
  const total = Object.keys(ENDPOINTS).length;

  /** Mock mode only: the mock database module is loaded on demand so it never ships in the live path. */
  const resetDemo = async () => {
    setResetting(true);
    const { resetMockDb } = await import("@/mocks/db");
    resetMockDb();
    window.location.reload();
  };

  return (
    <div className="space-y-5">
      <PageHeader title={t("API settings")} />
      <section className="card">
        <h2 className="card-title">{t("API connection")}</h2>
        <p className="card-sub">{t("Every place the app reads or changes data calls an API endpoint (src/api/endpoints.ts). In mock mode the calls are answered in this browser.")}</p>
        <div className="mt-4 grid gap-3 sm:grid-cols-[2fr_1fr]">
          <label className="field">
            <span className="field-label">{t("API base URL")}</span>
            <input className="input bg-muted font-mono" readOnly value={BASE} />
            <span className="field-hint">{t("Set at build time (VITE_API_BASE_URL).")}</span>
          </label>
          <label className="field">
            <span className="field-label">{t("Mode")}</span>
            <input className="input bg-muted" readOnly value={MODE === "mock" ? t("Mock (data in this browser)") : t("Live (send requests)")} />
            <span className="field-hint">{t("Set at build time (VITE_API_MODE).")}</span>
          </label>
        </div>
        {MODE === "mock" && (
          <div className="mt-4 flex flex-wrap items-center justify-between gap-3 rounded-xl bg-amber-50 p-3 text-sm text-amber-900">
            <p>{t("Mock data (orders, products, reviews you created…) is saved in this browser. Reset it to go back to the demo catalogue.")}</p>
            <ConfirmButton className="btn btn-outline btn-sm" disabled={resetting} title={t("Reset demo data?")} description={t("Everything created or changed in this browser is lost, and you'll need to log in again.")} confirmLabel={t("Reset")} onConfirm={() => void resetDemo()}>
              <RotateCcw className="size-4" /> {resetting ? t("Resetting…") : t("Reset demo data")}
            </ConfirmButton>
          </div>
        )}
      </section>

      <section className="card">
        <h2 className="card-title">{t("Conventions (all endpoints)")}</h2>
        <div className="mt-3 grid gap-4 text-xs leading-relaxed md:grid-cols-2">
          <ul className="list-disc space-y-1 pl-4">
            <li><strong>{t("Format:")}</strong> {t("JSON, UTF-8")} (<code>Content-Type: application/json</code>). {t("Photo upload uses multipart/form-data.")}</li>
            <li><strong>{t("Auth:")}</strong> {t("Public · Guest or customer (guests send X-Cart-Id) · Logged-in customer (Authorization: Bearer <token>) · Admin (staff with admin role).")}</li>
            <li><strong>{t("Language:")}</strong> <code>Accept-Language: en | zh | ms</code>. {t("Names, descriptions and messages come back translated.")}</li>
            <li><strong>{t("Money:")}</strong> {t("MYR numbers with 2 decimals.")} <strong>{t("Dates:")}</strong> <code>YYYY-MM-DD</code>; {t("times ISO 8601 with +08:00.")}</li>
            <li><strong>{t("Lists:")}</strong> <code>?page=1&amp;pageSize=20</code> → <code>meta {"{ page, pageSize, total }"}</code>.</li>
          </ul>
          <div>
            <p className="font-semibold">{t("Success")}</p>
            <Json v={{ data: "…", meta: { page: 1, pageSize: 20, total: 45 } }} />
            <p className="mt-2 font-semibold">{t("Error")}</p>
            {docs.data ? <Json v={docs.data.errorShape} /> : null}
            <p className="mt-1 text-muted-foreground">400 VALIDATION_FAILED · 401 UNAUTHENTICATED · 403 FORBIDDEN · 404 NOT_FOUND · 409 CONFLICT · 422 {t("business rule")} (OUT_OF_STOCK, PROMO_EXPIRED, SLOT_FULL…) · 429 RATE_LIMITED · 500 SERVER_ERROR</p>
          </div>
        </div>
      </section>

      <section className="card">
        <h2 className="card-title">{t("Endpoints")} <span className="text-sm font-normal text-muted-foreground">({total})</span></h2>
        <p className="card-sub">{t("Click an endpoint to see its request, response and errors. The name on the right is used in code: api(\"cart.addItem\", …). In mock mode the app receives answers like these examples.")}</p>
        <div className="mt-3">{docs.isPending ? <LoadingBlock /> : <EndpointGroups docs={docs.data} />}</div>
      </section>

      <RecentCalls />
    </div>
  );
}

function EndpointGroups({ docs }: { docs?: ApiDocs }) {
  const { t } = useI18n();
  const groups: Record<string, { key: EndpointKey; method: string; path: string }[]> = {};
  for (const [key, e] of Object.entries(ENDPOINTS) as [EndpointKey, { method: string; path: string }][]) {
    const g = GROUPS[key.split(".")[0]] ?? "Other";
    (groups[g] ??= []).push({ key, method: e.method, path: e.path });
  }
  return (
    <>
      {Object.entries(groups).map(([g, rows]) => (
        <details key={g} className="group border-b py-2" open={g === "Cart"}>
          <summary className="flex cursor-pointer list-none items-center justify-between py-1 text-sm font-semibold">
            {t(g)} <span className="text-xs font-normal text-muted-foreground">{t(rows.length === 1 ? "{n} endpoint" : "{n} endpoints", { n: rows.length })}</span>
          </summary>
          <div className="mt-1">{rows.map((r) => <EndpointDetail key={r.key} r={r} docs={docs} />)}</div>
        </details>
      ))}
    </>
  );
}

function EndpointDetail({ r, docs }: { r: { key: string; method: string; path: string }; docs?: ApiDocs }) {
  const { t } = useI18n();
  const s = docs?.specs[r.key] ?? {};
  const [authLabel, authCls] = AUTH[s.auth ?? ""] ?? ["—", "bg-muted"];
  const req = s.req ?? {};
  const status = s.status ?? 200;
  const part = (title: string, v?: Record<string, unknown>) => (v && Object.keys(v).length ? <><p className="mt-2 text-[11px] font-semibold tracking-wide text-muted-foreground uppercase">{title}</p><Json v={v} /></> : null);
  const multipart = !!req.body && Object.keys(req.body).some((k) => k.includes("multipart"));
  return (
    <details className="group/ep border-t">
      <summary className="flex cursor-pointer list-none flex-wrap items-center gap-2 py-2 text-xs hover:bg-muted/50">
        <Method m={r.method} />
        <span className="font-mono">{r.path}</span>
        <span className="min-w-0 flex-1 text-muted-foreground">{docs?.descriptions[r.key] ?? ""}</span>
        <span className={cn("rounded px-1.5 py-0.5 text-[10px] font-semibold", authCls)}>{t(authLabel)}</span>
        <span className="font-mono text-[10px] text-muted-foreground">{r.key}</span>
        <ChevronDown className="size-3.5 text-muted-foreground transition group-open/ep:rotate-180" />
      </summary>
      <div className="grid gap-4 pt-1 pb-4 lg:grid-cols-2">
        <div>
          <p className="text-xs font-bold">{t("Request")}</p>
          <p className="mt-1 font-mono text-[11px] text-muted-foreground">{r.method} {BASE}{r.path}</p>
          {part(t("Path parameters"), req.params)}
          {part(t("Query"), req.query)}
          {part(multipart ? t("Body (multipart/form-data)") : t("Body (JSON)"), req.body)}
          {!req.params && !req.query && !req.body && <p className="mt-2 text-xs text-muted-foreground">{t("No parameters or body.")}</p>}
        </div>
        <div>
          <p className="text-xs font-bold">{t("Response")} <span className="ml-1 rounded bg-emerald-50 px-1.5 py-0.5 font-mono text-[10px] text-emerald-700">{status}</span></p>
          {status === 204 ? <p className="mt-2 text-xs text-muted-foreground">{t("No content.")}</p> : <Json v={{ data: s.res, ...(s.meta ? { meta: s.meta } : {}) }} />}
          {s.errors?.length ? (
            <>
              <p className="mt-3 text-[11px] font-semibold tracking-wide text-muted-foreground uppercase">{t("Errors")}</p>
              <ul className="mt-1 space-y-1 text-xs">
                {s.errors.map(([code, key, msg]) => <li key={`${code}${key}`}><span className="rounded bg-rose-50 px-1.5 py-0.5 font-mono text-[10px] text-rose-700">{code} {key}</span> {msg}</li>)}
              </ul>
            </>
          ) : null}
        </div>
      </div>
    </details>
  );
}

function RecentCalls() {
  const { t } = useI18n();
  const calls = callLog.slice(0, 15);
  return (
    <section className="card">
      <h2 className="card-title">{t("Recent calls")}</h2>
      <p className="card-sub">{t("Last 15 calls from this browser tab.")}</p>
      <div className="mt-3">
        {calls.length ? (
          <ul className="divide-y text-xs">
            {calls.map((c, i) => (
              <li key={`${c.at}-${i}`} className="flex flex-wrap items-center gap-2 py-1.5">
                <Method m={c.method} />
                <span className="min-w-0 flex-1 truncate font-mono" title={c.url}>{c.url.replace(BASE, "")}</span>
                <span className="text-muted-foreground">{new Date(c.at).toLocaleTimeString()}</span>
                {MODE === "mock" ? <span className="rounded bg-muted px-1.5 text-[10px] text-muted-foreground">mock {c.status ?? ""}</span> : <span className="text-[10px]">{c.status ?? c.error ?? ""}</span>}
              </li>
            ))}
          </ul>
        ) : (
          <p className="text-sm text-muted-foreground">{t("No calls yet. Add something to the cart or save a product, then come back.")}</p>
        )}
      </div>
    </section>
  );
}
