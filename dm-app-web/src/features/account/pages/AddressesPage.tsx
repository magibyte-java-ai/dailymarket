import { useState } from "react";
import { Link, useSearchParams } from "react-router";
import { MapPin, Pencil, Trash2 } from "lucide-react";
import { toast } from "sonner";
import { errorMessage } from "@/api/errors";
import type { Address } from "@/api/types";
import { useAuth } from "@/auth/AuthProvider";
import { EmptyState, ErrorState, LoadingBlock, Spinner } from "@/components/common/states";
import { Dialog, DialogContent, DialogDescription, DialogTitle } from "@/components/ui/dialog";
import { useI18n } from "@/i18n";
import { useAddresses, useDeleteAddress, useSaveAddress } from "../api";
import { AddressForm } from "../components/AddressForm";
import { AccountHeader, addressText, BackLink } from "../components/parts";
import { useDocumentTitle } from "../hooks";

/**
 * My Addresses (prototype account.js addressesSection): list, set preferred, delete; the add / edit form is its own
 * page (prototype #/account/addresses/new and /<id>; here ?edit=new|<id>). The preferred one is used first at checkout.
 */
export default function AddressesPage() {
  const { t } = useI18n();
  const { user } = useAuth();
  const { data: list, isPending, isError, error, refetch } = useAddresses();
  const [params, setParams] = useSearchParams();
  const editing = params.get("edit");
  const [deleting, setDeleting] = useState<Address | null>(null);
  const save = useSaveAddress();
  useDocumentTitle(t(editing === "new" ? "Add new address" : editing ? "Edit address" : "My Addresses"));

  const closeEditor = () =>
    setParams((p) => {
      p.delete("edit");
      return p;
    });

  if (editing) {
    const existing = editing === "new" ? null : list?.find((a) => a.id === editing);
    let body;
    if (isPending) body = <LoadingBlock />;
    else if (isError) body = <ErrorState error={error} onRetry={() => void refetch()} />;
    else if (editing !== "new" && !existing)
      body = <EmptyState icon={<MapPin className="size-10 text-brand-600" />} title={t("Address not found")} text={t("It may have been deleted.")} action={<Link to="/account/addresses" className="btn btn-primary">{t("My Addresses")}</Link>} />;
    else
      body = (
        <>
          <BackLink to="/account/addresses">{t("My Addresses")}</BackLink>
          <AddressForm
            key={editing}
            address={existing ?? null}
            defaults={{ fullName: user?.name ?? "", phone: user?.phone ?? "", firstAddress: list.length === 0 }}
            onDone={closeEditor}
          />
        </>
      );
    return (
      <>
        <AccountHeader title={editing === "new" ? "Add new address" : "Edit address"} back={{ to: "/account/addresses" }} />
        {body}
      </>
    );
  }

  const makePreferred = (a: Address) =>
    save.mutate(
      { ...a, line2: a.line2 ?? "", preferred: true },
      { onSuccess: () => toast.success(t("{label} is now your preferred address.", { label: a.label })), onError: (e) => toast.error(errorMessage(e)) },
    );

  const add = <Link to="?edit=new" className="btn btn-primary">+ {t("Add new address")}</Link>;

  let body;
  if (isPending) body = <LoadingBlock />;
  else if (isError) body = <ErrorState error={error} onRetry={() => void refetch()} />;
  else
    body = (
      <>
        <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
          <p className="text-sm text-stone-600">
            {list.length
              ? list.length === 1
                ? t("1 saved address. The preferred one is used first at checkout.")
                : t("{n} saved addresses. The preferred one is used first at checkout.", { n: list.length })
              : t("Save your home, office or family addresses for faster checkout.")}
          </p>
          {add}
        </div>
        {list.length ? (
          <ul className="space-y-3">
            {list.map((a) => (
              <li key={a.id} className="card flex flex-col gap-3 p-4 sm:flex-row sm:items-start sm:justify-between">
                <div className="min-w-0 text-sm leading-relaxed">
                  <p className="flex flex-wrap items-center gap-2 font-semibold">
                    {a.label}
                    {a.preferred && <span className="rounded bg-brand-50 px-1.5 py-0.5 text-[10px] font-bold uppercase text-brand-700">{t("Preferred")}</span>}
                  </p>
                  <p>{a.fullName} · {a.phone}</p>
                  <p className="text-stone-600">{addressText(a)}</p>
                  <p className={a.zone ? "mt-1 text-xs text-brand-700" : "mt-1 text-xs text-amber-700"}>
                    {a.zone ? t("Zone {id} · {name}", { id: a.zone.id, name: a.zone.name }) : t("Outside our delivery area (Self Pickup only)")}
                  </p>
                </div>
                <div className="flex shrink-0 flex-wrap gap-2">
                  {!a.preferred && (
                    <button type="button" className="btn btn-outline btn-sm" onClick={() => makePreferred(a)} disabled={save.isPending}>
                      {t("Set as preferred")}
                    </button>
                  )}
                  <Link to={`?edit=${encodeURIComponent(a.id)}`} className="btn btn-secondary btn-sm" aria-label={t("Edit {label}", { label: a.label })}>
                    <Pencil className="size-3.5" /> {t("Edit")}
                  </Link>
                  <button type="button" className="btn btn-ghost btn-sm text-rose-600 hover:bg-rose-50 hover:text-rose-700" onClick={() => setDeleting(a)} aria-label={t("Delete {label}", { label: a.label })}>
                    <Trash2 className="size-3.5" /> {t("Delete")}
                  </button>
                </div>
              </li>
            ))}
          </ul>
        ) : (
          <EmptyState icon={<MapPin className="size-10 text-brand-600" />} title={t("No saved addresses")} text={t("Add one now and it will be ready at checkout.")} action={add} />
        )}
      </>
    );

  return (
    <>
      <AccountHeader title="My Addresses" />
      {body}
      {deleting && <DeleteAddressDialog address={deleting} list={list ?? []} onClose={() => setDeleting(null)} />}
    </>
  );
}

function DeleteAddressDialog({ address, list, onClose }: { address: Address; list: Address[]; onClose: () => void }) {
  const { t } = useI18n();
  const del = useDeleteAddress();
  const others = list.filter((a) => a.id !== address.id);
  const confirm = () =>
    del.mutate(address.id, {
      onSuccess: (r) => {
        const next = address.preferred ? others.find((a) => a.id === r.preferredAddressId) : null;
        toast.success(
          next
            ? t("{label} deleted. {next} is now your preferred address.", { label: address.label, next: next.label })
            : t("{label} deleted.", { label: address.label }),
        );
        onClose();
      },
    });
  return (
    <Dialog open onOpenChange={(o) => !o && !del.isPending && onClose()}>
      <DialogContent className="max-w-md">
        <DialogTitle>{t("Delete “{label}”?", { label: address.label })}</DialogTitle>
        <DialogDescription>{addressText(address)}</DialogDescription>
        {address.preferred && others.length > 0 && <p className="text-sm text-amber-700">{t("This is your preferred address. Another saved address will become preferred.")}</p>}
        <div className="flex justify-end gap-2">
          <button type="button" className="btn btn-outline" onClick={onClose} disabled={del.isPending}>{t("Cancel")}</button>
          <button type="button" className="btn btn-danger" disabled={del.isPending} onClick={confirm}>
            {del.isPending && <Spinner className="text-white" />} {t("Delete address")}
          </button>
        </div>
      </DialogContent>
    </Dialog>
  );
}
