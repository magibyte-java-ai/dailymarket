import { useState } from "react";
import { Link } from "react-router";
import { Package } from "lucide-react";
import { EmptyState, ErrorState, LoadingBlock } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { useMyOrders } from "../api";
import { OrderCard } from "../components/OrderCard";
import { AccountHeader, Pager } from "../components/parts";
import { useDocumentTitle } from "../hooks";

const PAGE_SIZE = 20;

/** My Orders (prototype account.js ordersSection): every order, newest first, with a small progress bar. */
export default function OrdersPage() {
  const { t } = useI18n();
  useDocumentTitle(t("My Orders"));
  return (
    <>
      <AccountHeader title="My Orders" />
      <OrdersSection />
    </>
  );
}

export function OrdersSection() {
  const { t } = useI18n();
  const [page, setPage] = useState(1);
  const { data, isPending, isError, error, refetch, isPlaceholderData } = useMyOrders({ page, pageSize: PAGE_SIZE });

  if (isPending) return <LoadingBlock />;
  if (isError) return <ErrorState error={error} onRetry={() => void refetch()} />;
  if (!data.items.length)
    return (
      <EmptyState
        icon={<Package className="size-10 text-brand-600" />}
        title={t("No orders yet")}
        text={t("Your orders will appear here.")}
        action={<Link to="/shop" className="btn btn-primary">{t("Start shopping")}</Link>}
      />
    );
  return (
    <>
      <ul className={isPlaceholderData ? "space-y-3 opacity-60" : "space-y-3"} aria-busy={isPlaceholderData}>
        {data.items.map((o) => <OrderCard key={o.id} order={o} />)}
      </ul>
      <Pager page={page} pageSize={data.meta.pageSize} total={data.meta.total} onPage={setPage} label={t("Order pages")} />
    </>
  );
}
