import { useState } from "react";
import { Link, useSearchParams } from "react-router";
import { toast } from "sonner";
import { ArrowLeft } from "lucide-react";
import { PageHeader } from "@/components/admin/parts";
import { ErrorState, LoadingBlock } from "@/components/common/states";
import { isApiError } from "@/api/errors";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { useContentPage, useFaq, useSaveFaq, useSavePage } from "../api";
import { RequirePerm, toastError, usePageTitle } from "../components/common";
import type { ContentPage, FaqItem } from "../types";

/** Policy pages, in the prototype's order (privacy, terms, refunds, delivery), then the storefront's company pages. */
const PAGES = ["privacy", "terms", "returns", "delivery", "about", "careers"];

export default function ContentAdminPage() {
  return (
    <RequirePerm perm="settings">
      <Content />
    </RequirePerm>
  );
}

/** Admin › Help & policies: policy pages (list → edit one) and the help centre FAQ. */
function Content() {
  const { t } = useI18n();
  usePageTitle(t("Help & policies"));
  const [params] = useSearchParams();
  const slug = params.get("page");
  return (
    <div>
      <PageHeader title={t("Help & policies")} />
      {slug ? (
        <PageEditorLoader key={slug} slug={slug} />
      ) : (
        <div className="space-y-4">
          <section className="card">
            <h2 className="card-title mb-3">{t("Policy pages")}</h2>
            <ul className="divide-y">{PAGES.map((s) => <PageRow key={s} slug={s} />)}</ul>
          </section>
          <FaqLoader />
        </div>
      )}
    </div>
  );
}

function PageRow({ slug }: { slug: string }) {
  const { t } = useI18n();
  const page = useContentPage(slug);
  if (page.error) return null;
  return (
    <li className="flex items-center justify-between py-2">
      <span className="text-sm font-semibold">{page.data?.title ?? "…"} <span className="font-mono text-xs font-normal text-muted-foreground">/pages/{slug}</span></span>
      <Link to={`/admin/content?page=${slug}`} className="btn btn-secondary btn-sm">{t("Edit")}</Link>
    </li>
  );
}

function PageEditorLoader({ slug }: { slug: string }) {
  const page = useContentPage(slug);
  if (page.isPending) return <LoadingBlock />;
  if (page.error) return <ErrorState error={page.error} onRetry={() => void page.refetch()} />;
  return <PageEditor page={page.data} />;
}

function PageEditor({ page }: { page: ContentPage }) {
  const { t } = useI18n();
  const save = useSavePage();
  const [title, setTitle] = useState(page.title);
  const [body, setBody] = useState(page.body);
  const [errors, setErrors] = useState<Record<string, string>>({});
  return (
    <form
      className="card space-y-4"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate(
          { slug: page.slug, page: { title: title.trim(), body, i18n: page.i18n } },
          {
            onSuccess: () => {
              setErrors({});
              toast.success(t("Page saved."));
            },
            onError: (err) => (isApiError(err) && Object.keys(err.fields).length ? setErrors(err.fields) : toastError(err)),
          },
        );
      }}
    >
      <Link to="/admin/content" className="btn btn-link btn-sm"><ArrowLeft className="size-4" /> {t("Content")}</Link>
      <label className="field">
        <span className="field-label">{t("Title")}</span>
        <input className={cn("input", errors.title && "input-invalid")} value={title} onChange={(e) => setTitle(e.target.value)} />
        {errors.title && <span className="field-error" role="alert">{errors.title}</span>}
      </label>
      <label className="field">
        <span className="field-label">{t("Text (blank line = new paragraph)")}</span>
        <textarea rows={14} className={cn("input h-auto py-2", errors.body && "input-invalid")} value={body} onChange={(e) => setBody(e.target.value)} />
        {errors.body && <span className="field-error" role="alert">{errors.body}</span>}
      </label>
      <div className="flex justify-end gap-2">
        <a href={`/pages/${page.slug}`} target="_blank" rel="noreferrer" className="btn btn-outline">{t("Preview")}</a>
        <button className="btn btn-primary" disabled={save.isPending}>{t("Save page")}</button>
      </div>
    </form>
  );
}

function FaqLoader() {
  const faq = useFaq();
  if (faq.isPending) return <LoadingBlock />;
  if (faq.error) return <ErrorState error={faq.error} onRetry={() => void faq.refetch()} />;
  return <FaqEditor key={JSON.stringify(faq.data)} items={faq.data} />;
}

/** Edit each question in place, tick Remove to drop it, and add one new question per save (prototype). */
function FaqEditor({ items }: { items: FaqItem[] }) {
  const { t } = useI18n();
  const save = useSaveFaq();
  const [rows, setRows] = useState(() => items.map((f) => ({ ...f, del: false })));
  const [newQ, setNewQ] = useState("");
  const [newA, setNewA] = useState("");
  const edit = (i: number, patch: Partial<(typeof rows)[number]>) => setRows((l) => l.map((r, j) => (j === i ? { ...r, ...patch } : r)));

  return (
    <form
      className="card space-y-3"
      onSubmit={(e) => {
        e.preventDefault();
        const next: FaqItem[] = rows.filter((r) => !r.del && r.q.trim()).map(({ q, a, i18n }) => ({ q: q.trim(), a: a.trim(), i18n }));
        if (newQ.trim()) next.push({ q: newQ.trim(), a: newA.trim() });
        save.mutate(next, { onSuccess: () => toast.success(t("FAQ saved.")), onError: toastError });
      }}
    >
      <h2 className="card-title">
        {t("Help centre FAQ")} <a href="/help" target="_blank" rel="noreferrer" className="ml-2 text-xs font-normal text-brand-700 underline">{t("View")}</a>
      </h2>
      {rows.map((f, i) => (
        <div key={i} className="grid gap-2 rounded-lg border p-3">
          <input className="input font-semibold" aria-label={t("Question {n}", { n: i + 1 })} value={f.q} onChange={(e) => edit(i, { q: e.target.value })} />
          <textarea rows={2} className="input h-auto py-2" aria-label={t("Answer {n}", { n: i + 1 })} value={f.a} onChange={(e) => edit(i, { a: e.target.value })} />
          <label className="flex items-center gap-2 text-xs text-destructive"><input type="checkbox" className="size-4" checked={f.del} onChange={(e) => edit(i, { del: e.target.checked })} /> {t("Remove")}</label>
        </div>
      ))}
      <div className="grid gap-2 rounded-lg border border-dashed p-3">
        <input className="input" placeholder={t("New question")} aria-label={t("New question")} value={newQ} onChange={(e) => setNewQ(e.target.value)} />
        <textarea rows={2} className="input h-auto py-2" placeholder={t("Answer")} aria-label={t("New answer")} value={newA} onChange={(e) => setNewA(e.target.value)} />
      </div>
      <div className="text-right"><button className="btn btn-primary" disabled={save.isPending}>{t("Save FAQ")}</button></div>
    </form>
  );
}
