import { useMemo, useRef, useState, type ReactNode } from "react";
import { Link, useNavigate } from "react-router";
import { toast } from "sonner";
import { PageHeader } from "@/components/admin/parts";
import { ErrorState, LoadingBlock } from "@/components/common/states";
import { errorMessage, isApiError } from "@/api/errors";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { useAdminCategories, useAllProductIds, useImportProducts, useOptionLibrary } from "../api";
import { downloadText, RequirePerm, usePageTitle } from "../components/common";
import { analyseCsv, CSV_COLUMNS, CSV_SAMPLE, CSV_TEMPLATE } from "../lib/csv";

export default function ProductImportPage() {
  return (
    <RequirePerm perm="catalog">
      <ImportView />
    </RequirePerm>
  );
}

function Card({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className="card">
      <h2 className="card-title mb-4">{title}</h2>
      {children}
    </section>
  );
}

/** Prototype "Bulk upload": 1. get the template, 2. upload or paste, 3. review and import. */
function ImportView() {
  const { t } = useI18n();
  usePageTitle(t("Bulk upload"));
  const navigate = useNavigate();
  const categories = useAdminCategories();
  const library = useOptionLibrary();
  const ids = useAllProductIds();
  const importer = useImportProducts();
  const [text, setText] = useState("");
  /** the CSV that was checked; "" + checked = "Choose a file or paste CSV text first." */
  const [checked, setChecked] = useState<string | null>(null);
  const [update, setUpdate] = useState(true);
  const [over, setOver] = useState(false);
  const fileInput = useRef<HTMLInputElement>(null);

  const analysis = useMemo(() => {
    if (checked == null) return null;
    if (!checked.trim()) return { fatal: t("Choose a file or paste CSV text first."), rows: [] };
    if (!categories.data || !library.data || !ids.data) return null;
    const known = new Set(ids.data);
    return analyseCsv(checked, { categories: categories.data, optionLibrary: library.data, exists: (id) => known.has(id), updateExisting: update });
  }, [checked, categories.data, library.data, ids.data, update, t]);
  const valid = analysis?.rows.filter((r) => r.product) ?? [];

  const readFile = (file: File | undefined) => {
    if (!file) return;
    if (!/\.csv$/i.test(file.name) && file.type !== "text/csv") return toast.error(t("Please choose a .csv file."));
    const reader = new FileReader();
    reader.onload = () => {
      const csv = String(reader.result);
      setText(csv);
      setChecked(csv);
      toast.success(t("{name} loaded.", { name: file.name }));
    };
    reader.readAsText(file);
  };

  const runImport = () =>
    importer.mutate(
      { csv: checked ?? "", updateExisting: update },
      {
        onSuccess: (r) => {
          const n = r.created + r.updated;
          toast.success(t("Imported {n} product(s) ({created} new, {updated} updated).", { n, created: r.created, updated: r.updated }));
          navigate("/admin/products");
        },
        onError: (e) => toast.error(isApiError(e) && e.fields.csv ? e.fields.csv : errorMessage(e)),
      },
    );

  const copyTemplate = () =>
    (navigator.clipboard ? navigator.clipboard.writeText(CSV_TEMPLATE) : Promise.reject(new Error("no clipboard"))).then(
      () => toast.success(t("Template copied. Paste it into a spreadsheet.")),
      () => {
        setText(CSV_TEMPLATE);
        toast(t("Template placed in the box below."));
      },
    );

  if (categories.isPending || library.isPending) return <LoadingBlock />;
  if (categories.error || library.error) return <ErrorState error={categories.error ?? library.error} onRetry={() => void Promise.all([categories.refetch(), library.refetch()])} />;

  return (
    <div>
      <PageHeader title={t("Products")} />
      <div className="space-y-5">
        <Link to="/admin/products" className="text-sm text-muted-foreground hover:text-brand-700">← {t("All products")}</Link>

        <Card title={t("1. Get the template")}>
          <p className="text-sm text-muted-foreground">
            {t("One product per row. Required columns:")} <strong>name, category, price, stock</strong>. <code>unit</code> {t("is")} <code>weight</code> ({t("uses")} <code>base_weight_g</code> + <code>options</code>, {t("50 g steps")}) {t("or")} <code>fixed</code> ({t("uses")} <code>size_label</code>).{" "}
            {t("Use ; between tags, cuts, packaging and sauces (e.g.")} <code>Whole Fish;Fillet;Cutlet</code>, <code>Vacuum Pack</code>, <code>Chilli Sauce</code>){t("; option prices use the defaults and can be changed per product afterwards. Category accepts an ID or name:")}{" "}
            {(categories.data ?? []).map((c, i) => <span key={c.id}>{i ? ", " : ""}<code>{c.id}</code></span>)}.
          </p>
          <div className="mt-3 flex flex-wrap gap-2">
            <button type="button" className="btn btn-outline" onClick={() => { downloadText("dailymarket-products-template.csv", CSV_TEMPLATE + "\n"); toast.success(t("Template downloaded.")); }}>
              ⬇ {t("Download CSV template")}
            </button>
            <button type="button" className="btn btn-outline" onClick={() => void copyTemplate()}>{t("Copy template")}</button>
            <button type="button" className="btn btn-outline" onClick={() => { setText(CSV_SAMPLE); setChecked(CSV_SAMPLE); }}>{t("Load sample data")}</button>
          </div>
          <details className="mt-3 text-xs text-muted-foreground">
            <summary className="cursor-pointer font-semibold">{t("All columns")}</summary>
            <p className="mt-1 font-mono">{CSV_COLUMNS.join(", ")}</p>
          </details>
        </Card>

        <Card title={t("2. Upload or paste your CSV")}>
          <label
            onDragOver={(e) => { e.preventDefault(); setOver(true); }}
            onDragLeave={() => setOver(false)}
            onDrop={(e) => { e.preventDefault(); setOver(false); readFile(e.dataTransfer.files[0]); }}
            className={cn("flex cursor-pointer flex-col items-center justify-center gap-1 rounded-xl border-2 border-dashed p-6 text-center hover:border-brand-600 focus-within:border-brand-600", over ? "border-brand-600 bg-brand-50" : "border-input")}
          >
            <span className="text-2xl" aria-hidden>📄</span>
            <span className="text-sm font-semibold">{t("Choose a .csv file")}</span>
            <span className="text-xs text-muted-foreground">{t("UTF-8, up to 500 rows. Excel: File → Save As → CSV UTF-8.")}</span>
            <input ref={fileInput} type="file" accept=".csv,text/csv" className="sr-only" onChange={(e) => { readFile(e.target.files?.[0]); e.target.value = ""; }} />
          </label>
          <p className="my-3 text-center text-xs text-muted-foreground">{t("or paste below")}</p>
          <label className="sr-only" htmlFor="csv-text">{t("CSV text")}</label>
          <textarea id="csv-text" rows={7} spellCheck={false} value={text} onChange={(e) => setText(e.target.value)} placeholder={`${CSV_COLUMNS.slice(0, 8).join(",")}…`} className="input h-auto py-2 font-mono text-xs" />
          <div className="mt-3 flex flex-wrap items-center justify-between gap-2">
            <label className="flex items-center gap-2 text-sm">
              <input type="checkbox" checked={update} onChange={(e) => setUpdate(e.target.checked)} className="size-4 accent-brand-600" /> {t("Update existing products with the same ID")}
            </label>
            <button type="button" className="btn btn-primary" onClick={() => setChecked(text)}>{t("Check file")}</button>
          </div>
        </Card>

        {analysis && (
          <Card title={t("3. Review and import")}>
            {analysis.fatal ? (
              <div role="alert" className="rounded-xl border border-red-200 bg-red-50 p-3 text-sm text-red-700">{analysis.fatal}</div>
            ) : (
              <>
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <p className="text-sm" aria-live="polite">
                    <strong>{analysis.rows.length}</strong> {t("rows")} · <span className="text-green-700">{t("{n} ready", { n: valid.length })}</span> · <span className="text-destructive">{t("{n} with errors", { n: analysis.rows.length - valid.length })}</span>
                  </p>
                  <button type="button" className="btn btn-primary" disabled={!valid.length || importer.isPending} onClick={runImport}>
                    {t("Import {n} product(s)", { n: valid.length })}
                  </button>
                </div>
                <div className="mt-3 overflow-x-auto rounded-xl border">
                  <table className="w-full text-left text-xs">
                    <thead className="bg-muted/60 text-muted-foreground uppercase">
                      <tr>{[t("Line"), t("Name"), t("Category"), t("Price"), t("Stock"), t("Action"), t("Status")].map((h) => <th key={h} className="px-3 py-2 font-medium">{h}</th>)}</tr>
                    </thead>
                    <tbody>
                      {analysis.rows.map((r) => (
                        <tr key={r.line} className={cn("border-t", r.errors.length && "bg-red-50/60")}>
                          <td className="px-3 py-2">{r.line}</td>
                          <td className="px-3 py-2 font-semibold">{r.name}</td>
                          <td className="px-3 py-2">{r.category}</td>
                          <td className="px-3 py-2">{r.price}</td>
                          <td className="px-3 py-2">{r.stock}</td>
                          <td className="px-3 py-2">{r.action === "update" ? t("Update") : t("New")}</td>
                          <td className="px-3 py-2">
                            {r.errors.length ? (
                              <ul className="list-disc pl-4 text-destructive">{r.errors.map((m) => <li key={m}>{m}</li>)}</ul>
                            ) : (
                              <span className="font-semibold text-green-700">✓ {t("Ready")}</span>
                            )}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </>
            )}
          </Card>
        )}
      </div>
    </div>
  );
}
