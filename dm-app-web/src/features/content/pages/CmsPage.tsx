import { Link, useParams } from "react-router";
import { isApiError } from "@/api/errors";
import { EmptyState, ErrorState } from "@/components/common/states";
import { useTitle } from "@/features/catalog/useTitle";
import { useI18n } from "@/i18n";
import { usePage } from "../api";

/** The policy pages (prototype content.pages), listed under "Other policies". */
const POLICIES: [string, string][] = [
  ["privacy", "Privacy policy (PDPA)"],
  ["terms", "Terms of use"],
  ["returns", "Returns & refunds"],
  ["delivery", "Delivery policy"],
];
const ALIASES: Record<string, string> = { refunds: "returns", "returns-refunds": "returns" };

/** /pages/:slug (prototype customer-ext.js DM.views.legal): policy or company page. Blank lines separate paragraphs. */
export default function CmsPage() {
  const { slug = "" } = useParams();
  const { t } = useI18n();
  const page = usePage(slug);
  useTitle(page.data?.title ?? (page.isError ? t("Page not found") : null));
  const current = ALIASES[slug] ?? slug;

  if (page.isPending) {
    return (
      <div className="mx-auto max-w-3xl space-y-3 px-4 py-8" aria-busy="true">
        <div className="skeleton h-7 w-1/2 rounded" />
        {Array.from({ length: 4 }, (_, i) => <div key={i} className="skeleton h-16 rounded" />)}
      </div>
    );
  }
  if (page.isError) {
    return isApiError(page.error) && page.error.status === 404 ? (
      <div className="mx-auto max-w-3xl px-4 py-8">
        <EmptyState title={t("Page not found")} action={<Link to="/help" className="btn btn-primary">{t("Help centre")}</Link>} />
      </div>
    ) : (
      <ErrorState error={page.error} onRetry={() => page.refetch()} />
    );
  }

  const p = page.data;
  const others = POLICIES.filter(([s]) => s !== current);
  return (
    <article className="mx-auto max-w-3xl px-4 py-8">
      <h1 className="text-xl font-bold text-stone-900">{p.title}</h1>
      <div className="mt-4 space-y-3 text-sm leading-relaxed text-stone-700">
        {p.body.split(/\n\s*\n/).map((para, i) => (
          <p key={i} className="whitespace-pre-line">{para}</p>
        ))}
      </div>
      <p className="mt-6 text-xs text-stone-500">
        {t("Other policies")}:{" "}
        {others.map(([s, label], i) => (
          <span key={s}>
            {i > 0 && " · "}
            <Link to={`/pages/${s}`} className="text-brand-700 underline">{t(label)}</Link>
          </span>
        ))}
      </p>
    </article>
  );
}
