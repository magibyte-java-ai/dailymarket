import { Link } from "react-router";
import { WHATSAPP_URL } from "@/lib/config";
import { EmptyState, ErrorState } from "@/components/common/states";
import { useTitle } from "@/features/catalog/useTitle";
import { useI18n } from "@/i18n";
import { useFaq } from "../api";

/** /help (prototype customer-ext.js DM.views.help): FAQ from Admin › Help & policies, then ways to get more help. */
export default function HelpPage() {
  const { t } = useI18n();
  useTitle(t("Help centre"));
  const faq = useFaq();
  const items = faq.data ?? [];

  return (
    <div className="mx-auto max-w-3xl space-y-4 px-4 py-8">
      <h1 className="text-xl font-bold text-stone-900">{t("Help centre")}</h1>

      {faq.isPending ? (
        <div className="space-y-2" aria-busy="true">
          {Array.from({ length: 5 }, (_, i) => <div key={i} className="skeleton h-14 rounded-2xl" />)}
        </div>
      ) : faq.isError ? (
        <ErrorState error={faq.error} onRetry={() => faq.refetch()} />
      ) : items.length === 0 ? (
        <EmptyState icon="❓" title={t("No questions yet.")} text={t("Send us a message and we'll help.")} />
      ) : (
        <div className="space-y-2">
          {items.map((x) => (
            <details key={x.q} className="card p-4">
              <summary className="cursor-pointer list-none font-semibold">{t(x.q)}</summary>
              <p className="mt-2 text-sm whitespace-pre-line text-stone-700">{t(x.a)}</p>
            </details>
          ))}
        </div>
      )}

      <div className="card flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm">{t("Still need help?")}</p>
        <div className="flex gap-2">
          <a href={WHATSAPP_URL} target="_blank" rel="noopener noreferrer" className="btn btn-primary btn-sm">{t("WhatsApp us")}</a>
          <Link to="/contact" className="btn btn-outline btn-sm">{t("Contact form")}</Link>
          <Link to="/track" className="btn btn-outline btn-sm">{t("Track order")}</Link>
        </div>
      </div>
    </div>
  );
}
