import { useState } from "react";
import { Link } from "react-router";
import { toast } from "sonner";
import type { OptionGroup } from "@/api/types";
import { ConfirmButton, PageHeader } from "@/components/admin/parts";
import { ErrorState, LoadingBlock } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { useOptionLibrary, useSaveOptionLibrary, type LibraryGroup } from "../api";
import { RequirePerm, usePageTitle } from "../components/common";

const strip = (groups: LibraryGroup[]): OptionGroup[] => groups.map((g) => ({ id: g.id, label: g.label, type: g.type, choices: g.choices.map((c) => ({ label: c.label, price: c.price })) }));
/** Prototype cleanPrice: RM0–RM999, 2 decimals; null when not valid. */
const cleanPrice = (v: string | number) => {
  const n = String(v).trim() === "" ? 0 : Number(v);
  return n >= 0 && n <= 999 ? Math.round(n * 100) / 100 : null;
};

export default function OptionsAdminPage() {
  return (
    <RequirePerm perm="catalog">
      <Options />
    </RequirePerm>
  );
}

/** Admin › Product Options: the option groups shown under a product's sizes (Cutting Type, Packaging Type, Sauces…). */
function Options() {
  const { t } = useI18n();
  usePageTitle(t("Product Options"));
  const library = useOptionLibrary();
  const save = useSaveOptionLibrary();
  const [newGroup, setNewGroup] = useState({ label: "", type: "multi" as OptionGroup["type"] });

  if (library.isPending) return <LoadingBlock />;
  if (library.error) return <ErrorState error={library.error} onRetry={() => void library.refetch()} />;
  const groups = library.data ?? [];

  const commit = (next: OptionGroup[], message: string, done?: () => void) =>
    save.mutate(next, {
      onSuccess: () => {
        toast.success(message);
        done?.();
      },
    });
  const update = (gid: string, fn: (g: OptionGroup) => OptionGroup) => strip(groups).map((g) => (g.id === gid ? fn(g) : g));

  const addChoice = (g: LibraryGroup, raw: string, rawPrice: string, done: () => void) => {
    const label = raw.trim();
    const price = cleanPrice(rawPrice);
    if (!label) return toast.error(t("Option name is required."));
    if (label.length > 40) return toast.error(t("Option name must be 40 characters or fewer."));
    if (price == null) return toast.error(t("Price must be between RM0 and RM999."));
    // Labels identify options in carts and orders, so they must be unique across all groups.
    const clash = groups.find((x) => x.choices.some((c) => c.label.toLowerCase() === label.toLowerCase()));
    if (clash) return toast.error(t("“{label}” already exists in {group}.", { label, group: clash.label }));
    commit(update(g.id, (x) => ({ ...x, choices: [...x.choices, { label, price }] })), t("{label} added to {group}.", { label, group: g.label }), done);
  };

  return (
    <div className="space-y-5">
      <PageHeader title={t("Product Options")} />
      <p className="text-sm text-muted-foreground">
        {t("Options appear on the product page under")} <strong>{t("Select Size")}</strong>: {t("Category › Subcategory › Product › Sizes › Options.")}{" "}
        {t("Add options here, then tick them on each product")} (<Link to="/admin/products" className="text-brand-700 underline">{t("Products")}</Link> › {t("Edit")} › {t("Product options")}). {t("The default price is used when an option is ticked; each product can change it.")}
      </p>
      {groups.map((g) => (
        <GroupCard
          key={g.id}
          group={g}
          busy={save.isPending}
          onAdd={(label, price, done) => addChoice(g, label, price, done)}
          onPrice={(label, raw, reset) => {
            const price = cleanPrice(raw);
            if (price == null) {
              reset();
              return toast.error(t("Price must be between RM0 and RM999."));
            }
            commit(update(g.id, (x) => ({ ...x, choices: x.choices.map((c) => (c.label === label ? { ...c, price } : c)) })), t("{label}: default {price}", { label, price: formatRM(price) }));
          }}
          onRemove={(label) => commit(update(g.id, (x) => ({ ...x, choices: x.choices.filter((c) => c.label !== label) })), t("{label} removed.", { label }))}
          onDelete={() => commit(strip(groups).filter((x) => x.id !== g.id), t("{group} group deleted.", { group: g.label }))}
        />
      ))}
      <section className="rounded-2xl border-2 border-dashed bg-white p-5">
        <h2 className="font-bold">{t("Add an option group")}</h2>
        <p className="text-xs text-muted-foreground">{t("For a new kind of choice, e.g. “Marinade” or “Gift Wrap”.")}</p>
        <form
          className="mt-3 flex flex-wrap items-end gap-2"
          onSubmit={(e) => {
            e.preventDefault();
            const label = newGroup.label.trim();
            if (!label) return toast.error(t("Group name is required."));
            if (label.length > 40) return toast.error(t("Group name must be 40 characters or fewer."));
            if (groups.some((x) => x.label.toLowerCase() === label.toLowerCase())) return toast.error(t("“{group}” already exists.", { group: label }));
            commit([...strip(groups), { id: "new", label, type: newGroup.type, choices: [] }], t("{group} group added. Now add its options.", { group: label }), () => setNewGroup({ label: "", type: "multi" }));
          }}
        >
          <label className="field min-w-40 flex-1">
            <span className="field-label">{t("Group name")}</span>
            <input className="input" required maxLength={40} placeholder="e.g. Marinade" value={newGroup.label} onChange={(e) => setNewGroup((s) => ({ ...s, label: e.target.value }))} />
          </label>
          <label className="field">
            <span className="field-label">{t("Shopper picks")}</span>
            <select className="input" value={newGroup.type} onChange={(e) => setNewGroup((s) => ({ ...s, type: e.target.value as OptionGroup["type"] }))}>
              <option value="multi">{t("Optional add-ons (tick any)")}</option>
              <option value="single">{t("Choose 1 (required)")}</option>
            </select>
          </label>
          <button className="btn btn-primary" disabled={save.isPending}>{t("Create group")}</button>
        </form>
      </section>
    </div>
  );
}

function GroupCard({ group: g, busy, onAdd, onPrice, onRemove, onDelete }: {
  group: LibraryGroup; busy: boolean; onAdd: (label: string, price: string, done: () => void) => void; onPrice: (label: string, price: string, reset: () => void) => void;
  onRemove: (label: string) => void; onDelete: () => void;
}) {
  const { t } = useI18n();
  const [label, setLabel] = useState("");
  const [price, setPrice] = useState("0");
  const used = g.usage ?? 0;
  const n = (x: number, one: string, many: string) => t(x === 1 ? one : many, { n: x });
  const typeText = g.type === "single" ? t("Choose 1 (required)") : t("Optional add-ons (tick any)");
  const canDelete = g.id !== "cutting" && !used;

  return (
    <section className="card" aria-labelledby={`og-${g.id}`}>
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <h2 id={`og-${g.id}`} className="font-bold">{g.label}</h2>
          <p className="text-xs text-muted-foreground">{typeText} · {n(g.choices.length, "{n} option", "{n} options")} · {t("on")} {n(used, "{n} product", "{n} products")}</p>
        </div>
        {canDelete && (
          <ConfirmButton className="text-xs font-semibold text-destructive hover:underline" title={t("Delete {group}?", { group: g.label })} confirmLabel={t("Delete group")} onConfirm={onDelete}>
            {t("Delete group")}
          </ConfirmButton>
        )}
      </div>
      {g.choices.length ? (
        <div className="mt-3 overflow-x-auto rounded-xl border">
          <table className="w-full text-left text-sm">
            <thead className="bg-muted/60 text-xs text-muted-foreground uppercase">
              <tr><th className="px-3 py-2 font-medium">{t("Option")}</th><th className="px-3 py-2 font-medium">{t("Default price")}</th><th className="px-3 py-2 font-medium">{t("Used on")}</th><th className="px-3 py-2"><span className="sr-only">{t("Actions")}</span></th></tr>
            </thead>
            <tbody>
              {g.choices.map((c) => {
                const uses = c.usage ?? 0;
                return (
                  <tr key={c.label} className="border-t">
                    <td className="px-3 py-2 font-semibold">{c.label}</td>
                    <td className="px-3 py-2">
                      <label className="flex items-center gap-1 text-xs text-muted-foreground">RM
                        <input
                          type="number"
                          step="0.01"
                          min="0"
                          defaultValue={c.price}
                          aria-label={t("{label} default price (RM)", { label: c.label })}
                          className="input h-8 w-20"
                          // saved when the value is committed (blur or Enter), like a native change event
                          onBlur={(e) => {
                            const el = e.currentTarget;
                            if (Number(el.value) !== c.price || el.value.trim() === "") onPrice(c.label, el.value, () => (el.value = String(c.price)));
                          }}
                          onKeyDown={(e) => e.key === "Enter" && e.currentTarget.blur()}
                        />
                      </label>
                    </td>
                    <td className="px-3 py-2 text-xs">{n(uses, "{n} product", "{n} products")}</td>
                    <td className="px-3 py-2 text-right text-xs">
                      {uses ? (
                        <span className="text-muted-foreground" title={t("Untick it on those products first")}>{t("In use")}</span>
                      ) : (
                        <button type="button" className="font-semibold text-destructive hover:underline" disabled={busy} onClick={() => onRemove(c.label)}>{t("Remove")}</button>
                      )}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      ) : (
        <p className="mt-3 rounded-xl bg-muted p-3 text-sm text-muted-foreground">{t("No options yet. Add the first one below.")}</p>
      )}
      <form
        className="mt-3 flex flex-wrap items-end gap-2"
        onSubmit={(e) => {
          e.preventDefault();
          onAdd(label, price, () => {
            setLabel("");
            setPrice("0");
          });
        }}
      >
        <label className="field min-w-40 flex-1">
          <span className="field-label">{t("Add option to {group}", { group: g.label })}</span>
          <input className="input" required maxLength={40} value={label} onChange={(e) => setLabel(e.target.value)} placeholder={g.id === "sauces" ? "e.g. Black Pepper Sauce" : g.id === "packaging" ? "e.g. Ice Box Pack" : "e.g. Butterfly Cut"} />
        </label>
        <label className="field w-28"><span className="field-label">{t("Price (RM)")}</span><input className="input" type="number" step="0.01" min="0" value={price} onChange={(e) => setPrice(e.target.value)} /></label>
        <button className="btn btn-secondary" disabled={busy}>+ {t("Add")}</button>
      </form>
    </section>
  );
}
