import { useRef, useState, type FormEvent } from "react";
import { Link, useNavigate } from "react-router";
import { toast } from "sonner";
import { errorMessage } from "@/api/errors";
import { DataTable, type Column } from "@/components/admin/DataTable";
import { ConfirmButton } from "@/components/admin/parts";
import { useListParams } from "@/components/admin/useListParams";
import { ErrorState, LoadingBlock } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { formatDate, formatDateTime, formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";
import { useAddCustomerNote, useCustomer, useCustomers, useDeleteCustomerNote, useUpdateCustomer, useWalletAdjust } from "../api";
import { AdminTitle, useDocumentTitle } from "../components/common";
import { Guard } from "../components/Guard";
import { ORDER_STATUS_LABEL } from "../logic";
import type { CustomerDetail, CustomerRow } from "../types";

/**
 * "Customers" (prototype admin-ops.js customers): the list (biggest spenders first) and, when one is picked
 * (?c=id), their orders, staff notes and store credit beside it.
 */
export default function CustomersAdminPage() {
  const { t } = useI18n();
  useDocumentTitle(t("Customers"));
  return (
    <div className="space-y-6">
      <AdminTitle>{t("Customers")}</AdminTitle>
      <Guard perm="customers">
        <Customers />
      </Guard>
    </div>
  );
}

function Customers() {
  const { t, lang } = useI18n();
  const navigate = useNavigate();
  const list = useListParams({ sort: "spent,desc" });
  const sel = list.get("c");
  const q = list.get("q");
  // picking a customer (?c=) doesn't reload the list
  const customers = useCustomers({ q: q || undefined, page: list.page, pageSize: list.pageSize, sort: list.sort || undefined });
  const [text, setText] = useState(q);

  const open = (id: string) => `/admin/customers?c=${encodeURIComponent(id)}${q ? `&q=${encodeURIComponent(q)}` : ""}`;
  const columns: Column<CustomerRow>[] = [
    {
      key: "name", header: t("Customer"),
      cell: (x) => (
        <div>
          <Link to={open(x.id)} className="font-semibold text-brand-700 hover:underline">{x.name}</Link>
          {x.blocked && <span aria-label={t("Blocked")}> 🚫</span>}
          <span className="block text-xs text-stone-500">{x.email || x.phone}</span>
        </div>
      ),
    },
    { key: "orders", header: t("Orders"), cell: (x) => x.orders },
    { key: "spent", header: t("Spent"), cell: (x) => formatRM(x.spent) },
    { key: "last", header: t("Last order"), cell: (x) => <span className="text-xs">{x.last ? formatDate(x.last, lang) : "—"}</span> },
  ];

  const search = (e: FormEvent) => {
    e.preventDefault();
    navigate(text.trim() ? `/admin/customers?q=${encodeURIComponent(text.trim())}` : "/admin/customers");
  };

  return (
    <div className="space-y-4">
      <form role="search" onSubmit={search} className="flex gap-2">
        <input className="input max-w-xs" value={text} onChange={(e) => setText(e.target.value)} placeholder={t("Search name, e-mail, phone")} aria-label={t("Search customers")} />
        <button className="btn btn-outline">{t("Search")}</button>
      </form>
      <div className="grid gap-4 lg:grid-cols-[1fr_24rem]">
        <div className="min-w-0">
          <DataTable
            columns={columns}
            rows={customers.data?.items}
            rowKey={(x) => x.id}
            meta={customers.data?.meta}
            loading={customers.isFetching}
            error={customers.error}
            onRetry={() => void customers.refetch()}
            onPageChange={list.setPage}
            rowClassName={(x) => x.id === sel && "bg-brand-50"}
            empty={{ title: t("No customers found") }}
          />
        </div>
        <div>{sel ? <CustomerPanel key={sel} id={sel} /> : <div className="card text-sm text-stone-500">{t("Select a customer to see orders, notes and wallet.")}</div>}</div>
      </div>
    </div>
  );
}

function CustomerPanel({ id }: { id: string }) {
  const q = useCustomer(id);
  if (q.isLoading) return <div className="card"><LoadingBlock /></div>;
  if (q.error || !q.data) return <div className="card"><ErrorState error={q.error} onRetry={() => void q.refetch()} /></div>;
  return <CustomerView c={q.data} />;
}

function CustomerView({ c }: { c: CustomerDetail }) {
  const { t, lang } = useI18n();
  const update = useUpdateCustomer(c.id);

  return (
    <section className="card space-y-3">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <h2 className="text-lg font-bold">
            {c.name}
            {c.blocked && <span className="ml-1 rounded bg-rose-100 px-1.5 text-[10px] font-bold text-rose-700 uppercase">{t("Blocked")}</span>}
          </h2>
          <p className="text-xs text-stone-500">{c.email || t("no e-mail")} · {c.phone || t("no phone")}</p>
        </div>
        {c.blocked ? (
          <button type="button" className="btn btn-outline btn-sm" disabled={update.isPending} onClick={() => update.mutate({ blocked: false }, { onSuccess: () => toast.success(t("Customer unblocked.")) })}>
            {t("Unblock")}
          </button>
        ) : (
          <ConfirmButton className="btn btn-ghost btn-sm text-rose-600" title={t("Block {name} from ordering?", { name: c.name })} description={t("They can still sign in, but can't place new orders until you unblock them.")} confirmLabel={t("Block ordering")} disabled={update.isPending}
            onConfirm={() => update.mutate({ blocked: true }, { onSuccess: () => toast.success(t("Customer blocked from ordering.")) })}>
            {t("Block ordering")}
          </ConfirmButton>
        )}
      </div>
      <div className="grid grid-cols-2 gap-2 text-sm sm:grid-cols-4">
        {([[t("Orders"), c.orderCount], [t("Spent"), formatRM(c.spent)], [t("Points"), c.points], [t("Wallet"), formatRM(c.wallet)]] as const).map(([l, v]) => (
          <div key={l} className="rounded-lg bg-stone-50 p-2">
            <p className="text-[11px] text-stone-500">{l}</p>
            <p className="font-bold">{v}</p>
          </div>
        ))}
      </div>
      <ul className="divide-y divide-stone-100 text-xs">
        {c.orders.map((o) => (
          <li key={o.id} className="flex justify-between py-1.5">
            <Link to={`/admin/orders/${encodeURIComponent(o.id)}`} className="text-brand-700 underline">{o.id}</Link>
            <span>{formatDate(o.createdAt, lang)} · {t(ORDER_STATUS_LABEL[o.status])} · {formatRM(o.total)}</span>
          </li>
        ))}
      </ul>
      <NotesSection c={c} />
      <WalletSection c={c} />
    </section>
  );
}

function NotesSection({ c }: { c: CustomerDetail }) {
  const { t, lang } = useI18n();
  const add = useAddCustomerNote(c.id);
  const del = useDeleteCustomerNote(c.id);
  const [text, setText] = useState("");
  return (
    <div className="space-y-2 border-t border-stone-100 pt-3">
      <h3 className="text-sm font-bold">{t("Staff notes")}</h3>
      <p className="rounded-lg bg-stone-50 px-3 py-2 text-xs text-stone-600">
        <span aria-hidden="true">🔒 </span><strong>{t("Only staff can see these")}</strong> {t("(never the customer). They also appear on this customer's orders, so packers and drivers see them, e.g. “allergic to shellfish” or “leave at the guardhouse”.")}
      </p>
      {c.notes.length ? (
        <ul className="space-y-1.5">
          {c.notes.map((n) => (
            <li key={`${n.index}-${n.at}`} className="flex items-start justify-between gap-2 rounded-lg border border-stone-200 p-2 text-sm">
              <span>{n.text}<span className="block text-[11px] text-stone-500">{n.by} · {formatDateTime(n.at, lang)}</span></span>
              <ConfirmButton className="shrink-0 text-xs text-rose-600 hover:underline" title={t("Remove this note?")} description={n.text} confirmLabel={t("Remove")} disabled={del.isPending}
                onConfirm={() => del.mutate(n.index, { onSuccess: () => toast.success(t("Note removed.")) })}>
                {t("Remove")}
              </ConfirmButton>
            </li>
          ))}
        </ul>
      ) : (
        <p className="text-xs text-stone-500">{t("No notes yet.")}</p>
      )}
      <form
        className="space-y-2"
        onSubmit={(e) => {
          e.preventDefault();
          if (!text.trim()) return void toast.error(t("Write a note first."));
          add.mutate(text.trim(), { onSuccess: () => { setText(""); toast.success(t("Note saved. Only staff can see it.")); } });
        }}
      >
        <label className="field">
          <span className="field-label">{t("Add a note")}</span>
          <textarea className="input" rows={2} maxLength={500} value={text} onChange={(e) => setText(e.target.value)} placeholder={t("e.g. Prefers morning slots. Call before delivery.")} />
        </label>
        <div className="text-right"><button className="btn btn-outline btn-sm" disabled={add.isPending}>{t("Save note")}</button></div>
      </form>
    </div>
  );
}

const WALLET_REASONS = ["Sorry your delivery was late", "Goodwill for a missing item", "Birthday treat from DailyMarket", "Correction: credit added by mistake"];

function WalletSection({ c }: { c: CustomerDetail }) {
  const { t } = useI18n();
  const wallet = useWalletAdjust(c.id);
  const key = useRef(crypto.randomUUID());
  const [op, setOp] = useState<"add" | "remove">("add");
  const [amount, setAmount] = useState("");
  const [note, setNote] = useState("");

  const submit = (e: FormEvent) => {
    e.preventDefault();
    const a = Math.round(Number(amount) * 100) / 100;
    if (!(a > 0)) return void toast.error(t("Enter an amount more than 0."));
    if (!note.trim()) return void toast.error(t("Add the reason the customer will see."));
    if (op === "remove" && a > c.wallet) return void toast.error(t("You can remove up to {rm}.", { rm: formatRM(c.wallet) }));
    wallet.mutate({ amount: op === "add" ? a : -a, note: note.trim(), idempotencyKey: key.current }, {
      onSuccess: () => {
        toast.success(t(op === "add" ? "{rm} added to the wallet." : "{rm} taken from the wallet.", { rm: formatRM(a) }));
        key.current = crypto.randomUUID();
        setAmount("");
        setNote("");
      },
      onError: (err) => toast.error(errorMessage(err)),
    });
  };

  return (
    <div className="space-y-3 border-t border-stone-100 pt-3">
      <div className="flex items-baseline justify-between">
        <h3 className="text-sm font-bold">{t("Store credit (wallet)")}</h3>
        <span className="text-sm">{t("Balance")} <strong>{formatRM(c.wallet)}</strong></span>
      </div>
      <p className="text-xs text-stone-600">
        {t("Give credit as goodwill or compensation (e.g. a late delivery), or take back credit given by mistake. The customer gets a notification, sees the amount and your reason in")} <strong>{t("My Rewards › Wallet")}</strong>{t(", and can spend it at checkout.")}
      </p>
      <form className="space-y-3" onSubmit={submit} noValidate>
        <div className="grid grid-cols-2 gap-2" role="radiogroup" aria-label={t("Add or remove credit")}>
          {(["add", "remove"] as const).map((k) => (
            <label key={k} className={cn("flex cursor-pointer items-center justify-center gap-2 rounded-lg border py-2 text-sm font-semibold focus-within:ring-2 focus-within:ring-brand-600", op === k ? "border-brand-600 bg-brand-50 text-brand-700" : "border-stone-300")}>
              <input type="radio" name={`op-${c.id}`} value={k} checked={op === k} onChange={() => setOp(k)} className="sr-only" />
              {k === "add" ? t("Add credit") : t("Remove credit")}
            </label>
          ))}
        </div>
        <label className="field">
          <span className="field-label">{t("Amount (RM)")}</span>
          <input className="input" type="number" step="0.01" min="0.01" inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} placeholder={t("e.g. 10.00")} />
        </label>
        <label className="field">
          <span className="field-label">{t("Reason the customer will see")}</span>
          <input className="input" list="wallet-reasons" maxLength={120} value={note} onChange={(e) => setNote(e.target.value)} placeholder={t("e.g. Sorry your delivery was late")} />
          <datalist id="wallet-reasons">{WALLET_REASONS.map((r) => <option key={r} value={r} />)}</datalist>
        </label>
        <button className="btn btn-secondary btn-block" disabled={wallet.isPending}>{t("Apply")}</button>
      </form>
      {c.walletTxns.length > 0 && (
        <div>
          <p className="text-[11px] font-semibold tracking-wide text-stone-500 uppercase">{t("Recent wallet activity")}</p>
          <ul className="mt-1 space-y-1 text-xs">
            {c.walletTxns.slice(0, 5).map((x) => (
              <li key={x.id} className="flex justify-between gap-2">
                <span className="truncate">{x.note}</span>
                <span className={cn("shrink-0 font-semibold", x.amount < 0 ? "text-rose-600" : "text-emerald-700")}>{x.amount < 0 ? "−" : "+"}{formatRM(Math.abs(x.amount))}</span>
              </li>
            ))}
          </ul>
        </div>
      )}
    </div>
  );
}
