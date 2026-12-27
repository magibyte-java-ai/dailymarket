import { Link, useNavigate, useSearchParams } from "react-router";
import { isApiError } from "@/api/errors";
import { EmptyState, ErrorState, LoadingBlock } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { useClaims, useOrder } from "../api";
import { ClaimForm } from "../components/ClaimForm";
import { AccountHeader, BackLink } from "../components/parts";
import { useDocumentTitle } from "../hooks";
import { canReportProblem, CLAIM_WINDOW_DAYS } from "../status";

/**
 * Report a problem (prototype customer-ext.js #/report?order=): /account/claims?order=<id>, opened from the order page
 * within 3 days of delivery. Sent reports show on the order page.
 */
export default function ClaimsPage() {
  const { t } = useI18n();
  useDocumentTitle(t("Report a problem"));
  const [params] = useSearchParams();
  const orderId = params.get("order");
  const back = orderId ? `/account/orders/${encodeURIComponent(orderId)}` : "/account/orders";
  return (
    <>
      <AccountHeader title="Report a problem" back={{ to: back }} />
      {orderId ? (
        <Report orderId={orderId} />
      ) : (
        <EmptyState icon="🧾" title={t("Order not found")} text={t("Open the order from My Orders to report a problem.")} action={<Link to="/account/orders" className="btn btn-primary">{t("My Orders")}</Link>} />
      )}
    </>
  );
}

function Report({ orderId }: { orderId: string }) {
  const { t } = useI18n();
  const navigate = useNavigate();
  const { data: order, isPending, isError, error, refetch } = useOrder(orderId);
  const claims = useClaims();
  const orderPage = `/account/orders/${encodeURIComponent(orderId)}`;
  if (isPending || claims.isPending) return <LoadingBlock />;
  if (isError)
    return isApiError(error) && error.status === 404 ? (
      <EmptyState icon="🧾" title={t("Order not found")} text={t("Open the order from My Orders to report a problem.")} action={<Link to="/account/orders" className="btn btn-primary">{t("My Orders")}</Link>} />
    ) : (
      <ErrorState error={error} onRetry={() => void refetch()} />
    );
  if (!canReportProblem(order))
    return (
      <EmptyState
        icon="🧾"
        title={t("Can't report this order")}
        text={t("Problems can be reported within {n} days of delivery. Chat with us if you need help.", { n: CLAIM_WINDOW_DAYS })}
        action={<Link to={orderPage} className="btn btn-primary">{t("Back to order")}</Link>}
      />
    );
  return (
    <div className="space-y-4">
      <BackLink to={orderPage}>{t("Order {id}", { id: orderId })}</BackLink>
      <p className="text-sm text-stone-600">{t("Tell us which items weren't right. Most reports are sorted within 24 hours.")}</p>
      <ClaimForm
        order={order}
        existing={(claims.data ?? []).filter((c) => c.orderId === orderId)}
        onDone={() => navigate(orderPage)}
        cancelTo={orderPage}
      />
    </div>
  );
}
