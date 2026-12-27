import { Link, useNavigate, useSearchParams } from "react-router";
import { toast } from "sonner";
import { ConfirmButton, PageHeader, StatusBadge, type Tone } from "@/components/admin/parts";
import { ErrorState, LoadingBlock } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { useCoupons, useDeleteCoupon, useSaveCoupon } from "../api";
import { CouponForm } from "../components/CouponForm";
import { RequirePerm, usePageTitle } from "../components/common";
import type { CouponAdmin } from "../types";

const STATE: Record<CouponAdmin["state"], [string, Tone]> = {
  active: ["Active", "green"], "used-up": ["Fully used", "gray"], expired: ["Expired", "red"], upcoming: ["Upcoming", "blue"], off: ["Switched off", "gray"],
};

export default function CouponsAdminPage() {
  return (
    <RequirePerm perm="marketing">
      <Coupons />
    </RequirePerm>
  );
}

function Coupons() {
  const { t } = useI18n();
  usePageTitle(t("Coupons"));
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const coupons = useCoupons();
  const save = useSaveCoupon();
  const del = useDeleteCoupon();
  const editCode = params.get("edit")?.toUpperCase();
  const creating = params.get("view") === "new";

  if (coupons.isPending) return <LoadingBlock />;
  if (coupons.error) return <ErrorState error={coupons.error} onRetry={() => void coupons.refetch()} />;
  const list = coupons.data ?? [];
  const editing = editCode ? list.find((c) => c.code === editCode) : undefined;

  let body;
  if (editCode && !editing) {
    body = <p className="text-muted-foreground">{t("Coupon not found.")} <Link to="/admin/coupons" className="text-brand-700 underline">{t("Back to coupons")}</Link></p>;
  } else if (creating || editing) {
    body = (
      <CouponForm
        key={editing?.code ?? "new"}
        coupon={editing}
        saving={save.isPending}
        onSave={async (code, input) => {
          await save.mutateAsync({ code, input });
          toast.success(t(editing ? "{code} saved. Customers can use it now." : "{code} created. Customers can use it now.", { code }));
          navigate("/admin/coupons");
        }}
      />
    );
  } else {
    body = (
      <div className="space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <p className="text-sm text-muted-foreground">{t("{n} coupons · {a} active · usage counts are per customer", { n: list.length, a: list.filter((c) => c.state === "active").length })}</p>
          <Link to="/admin/coupons?view=new" className="btn btn-primary">+ {t("Create coupon")}</Link>
        </div>
        <div className="overflow-x-auto rounded-xl border bg-white">
          <table className="w-full text-left text-sm">
            <thead className="bg-muted/60 text-xs text-muted-foreground uppercase">
              <tr>
                {[t("Code"), t("Title / description"), t("Discount"), t("Min. spend"), t("Uses"), t("Expires"), t("Status")].map((h) => <th key={h} className="px-4 py-2 font-medium">{h}</th>)}
                <th className="px-4 py-2"><span className="sr-only">{t("Actions")}</span></th>
              </tr>
            </thead>
            <tbody>
              {list.map((c) => {
                const [label, tone] = STATE[c.state];
                return (
                  <tr key={c.code} className="border-t">
                    <td className="px-4 py-3"><span className="font-mono font-bold text-brand-700">{c.code}</span><span className="block text-xs text-muted-foreground">{c.custom ? <span className="font-semibold text-brand-700">{t("Added by admin")}</span> : t("Demo")}</span></td>
                    <td className="px-4 py-3 text-xs"><span className="font-semibold">{c.title}</span><span className="block text-muted-foreground">{c.label}</span></td>
                    <td className="px-4 py-3 text-xs">{c.type === "percent" ? t("{v}% off", { v: c.value }) : c.type === "fixed" ? t("{v} off", { v: formatRM(c.value) }) : t("Free delivery")}</td>
                    <td className="px-4 py-3 text-xs">{c.min ? formatRM(c.min) : "—"}</td>
                    <td className="px-4 py-3 text-xs tabular-nums">{c.used}/{c.maxUses}</td>
                    <td className="px-4 py-3 text-xs">{c.expiresAt || "—"}</td>
                    <td className="px-4 py-3"><StatusBadge tone={tone}>{t(label)}</StatusBadge></td>
                    <td className="px-4 py-3 text-right text-xs whitespace-nowrap">
                      <Link to={`/admin/coupons?edit=${encodeURIComponent(c.code)}`} className="font-semibold text-brand-700 hover:underline">{t("Edit")}</Link>
                      {c.custom && (
                        <ConfirmButton
                          className="ml-3 text-destructive hover:underline"
                          title={t("Delete {code}?", { code: c.code })}
                          description={t("Customers will no longer be able to apply this code.")}
                          confirmLabel={t("Delete")}
                          onConfirm={() => del.mutate(c.code, { onSuccess: () => toast.success(t("{code} deleted.", { code: c.code })) })}
                        >
                          {t("Delete")}
                        </ConfirmButton>
                      )}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      </div>
    );
  }

  return (
    <div>
      <PageHeader title={t("Coupons")} />
      {body}
    </div>
  );
}
