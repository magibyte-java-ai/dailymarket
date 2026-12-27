import { useState, type FormEvent } from "react";
import { useNavigate } from "react-router";
import { toast } from "sonner";
import { errorMessage } from "@/api/errors";
import { useAuth } from "@/auth/AuthProvider";
import { useI18n } from "@/i18n";
import { useFindOrder } from "../api";

/**
 * The strip at the top of every admin page (prototype admin-ops.js adminActingBar): who is signed in, and
 * "Find order" for staff with the orders permission. An exact order number opens the order; anything else
 * searches Admin › Orders.
 */
export function ActingBar() {
  const { t } = useI18n();
  const { user, can } = useAuth();
  const navigate = useNavigate();
  const find = useFindOrder();
  const [q, setQ] = useState("");

  const submit = (e: FormEvent) => {
    e.preventDefault();
    const text = q.trim();
    if (!text) return;
    find.mutate(text, {
      onSuccess: (id) => {
        setQ("");
        navigate(id ? `/admin/orders/${encodeURIComponent(id)}` : `/admin/orders?q=${encodeURIComponent(text)}`);
      },
      onError: (err) => toast.error(errorMessage(err)),
    });
  };

  return (
    <div className="no-print flex flex-wrap items-center justify-between gap-2 rounded-xl bg-stone-100 px-3 py-2 text-xs">
      <span>
        {t("Signed in as")} <strong>{user?.name}</strong> · {user?.role}
      </span>
      {can("orders") && (
        <form role="search" onSubmit={submit} className="flex flex-1 items-center gap-1 sm:max-w-xs">
          <input className="input h-8 text-xs" value={q} onChange={(e) => setQ(e.target.value)} placeholder={t("Find order no., name, e-mail or phone")} aria-label={t("Find an order")} />
          <button className="btn btn-outline btn-sm" disabled={find.isPending}>{t("Find")}</button>
        </form>
      )}
    </div>
  );
}
