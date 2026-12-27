import type { ReactNode } from "react";
import { Link, useNavigate, useSearchParams } from "react-router";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { toast } from "sonner";
import { ConfirmButton, PageHeader } from "@/components/admin/parts";
import { ErrorState, LoadingBlock } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";
import { useAdminCategories, useDeletePromotion, usePromotions, useSavePromotion } from "../api";
import { applyApiErrors, RequirePerm, toastError, usePageTitle } from "../components/common";
import type { PromotionAdmin, PromotionType } from "../types";

const today = () => new Date().toISOString().slice(0, 10);

export default function PromotionsAdminPage() {
  return (
    <RequirePerm perm="marketing">
      <Promotions />
    </RequirePerm>
  );
}

/** Admin › Promotions: automatic promotions (no code). The form opens above the list (?view=new or ?edit=id). */
function Promotions() {
  const { t } = useI18n();
  usePageTitle(t("Promotions"));
  const [params] = useSearchParams();
  const promos = usePromotions();
  const del = useDeletePromotion();
  const editId = params.get("edit");
  const creating = params.get("view") === "new";

  if (promos.isPending) return <LoadingBlock />;
  if (promos.error) return <ErrorState error={promos.error} onRetry={() => void promos.refetch()} />;
  const list = promos.data ?? [];
  const editing = editId ? list.find((p) => p.id === editId) : undefined;

  const typeText = (x: PromotionAdmin) => {
    if (x.legacyType === "fixed") return t("{v} off each · {n} product(s)", { v: formatRM(x.value), n: x.productIds.length });
    if (x.type === "percent") return `${x.value}% ${t("off")} ${x.category ? `${t("category")} ${x.category}` : t("{n} product(s)", { n: x.productIds.length })}`;
    if (x.type === "bxgy") return `${t("Buy {x} get {y} free", { x: x.buy, y: x.get })} · ${x.productIds.length ? x.productIds.join(", ") : x.category}`;
    return t("Spend {min}, save {v}", { min: formatRM(x.min), v: formatRM(x.value) });
  };
  const badge = (x: PromotionAdmin): [string, string] =>
    x.state === "live" ? [t("LIVE"), "bg-green-50 text-green-700"] : x.active ? [t("SCHEDULED / ENDED"), "bg-muted text-muted-foreground"] : [t("OFF"), "bg-muted text-muted-foreground"];

  return (
    <div className="space-y-4">
      <PageHeader title={t("Promotions")} />
      {(creating || editing) && <PromotionForm key={editing?.id ?? "new"} promo={editing} />}
      {editId && !editing && <p className="text-sm text-muted-foreground">{t("Promotion not found.")}</p>}
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm text-muted-foreground">{t("Applied automatically in the cart (no code). Product cards show a 🔥 badge while live.")}</p>
        <Link to="/admin/promotions?view=new" className="btn btn-primary">+ {t("New promotion")}</Link>
      </div>
      {list.length > 0 && (
        <ul className="card divide-y p-0">
          {list.map((x) => {
            const [label, cls] = badge(x);
            return (
              <li key={x.id} className="flex flex-wrap items-center justify-between gap-3 p-4">
                <div className="min-w-0">
                  <p className="font-semibold">{x.name} <span className={cn("ml-1 rounded-full px-2 py-0.5 text-[10px] font-bold", cls)}>{label}</span></p>
                  <p className="text-xs text-muted-foreground">
                    {typeText(x)}
                    {(x.startsAt || x.endsAt) && ` · ${x.startsAt || t("now")} → ${x.endsAt || t("no end")}`}
                  </p>
                </div>
                <div className="flex gap-2">
                  <Link to={`/admin/promotions?edit=${encodeURIComponent(x.id)}`} className="btn btn-secondary btn-sm">{t("Edit")}</Link>
                  <ConfirmButton className="btn btn-ghost btn-sm text-destructive" title={t("Delete {name}?", { name: x.name })} confirmLabel={t("Delete")} onConfirm={() => del.mutate(x.id, { onSuccess: () => toast.success(t("Promotion deleted.")) })}>
                    {t("Delete")}
                  </ConfirmButton>
                </div>
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}

const schema = z
  .object({
    name: z.string().trim().min(1, "Give the promotion a name."),
    type: z.enum(["percent", "bxgy", "threshold"]),
    category: z.string(),
    productIds: z.string(),
    value: z.string(),
    min: z.string(),
    buy: z.string(),
    get: z.string(),
    startsAt: z.string(),
    endsAt: z.string(),
    active: z.boolean(),
  })
  .superRefine((v, ctx) => {
    const ids = v.productIds.split(",").map((s) => s.trim()).filter(Boolean);
    if (v.type === "percent" && !v.category && !ids.length) ctx.addIssue({ code: "custom", path: ["category"], message: "Choose a category or products for % off." });
    if (v.type === "bxgy" && !ids.length) ctx.addIssue({ code: "custom", path: ["productIds"], message: "Enter the product ID for Buy X get Y." });
    if (v.endsAt && v.startsAt && v.endsAt < v.startsAt) ctx.addIssue({ code: "custom", path: ["endsAt"], message: "End date must be after the start date." });
  });
type Values = z.infer<typeof schema>;

function PromotionForm({ promo }: { promo?: PromotionAdmin }) {
  const { t } = useI18n();
  const navigate = useNavigate();
  const save = useSavePromotion();
  const categories = useAdminCategories();
  const { register, handleSubmit, setError, formState: { errors } } = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: {
      name: promo?.name ?? "", type: promo?.type ?? "percent", category: promo?.category ?? "", productIds: (promo?.productIds ?? []).join(", "),
      value: String(promo?.value ?? 10), min: String(promo?.min ?? 0), buy: String(promo?.buy ?? 2), get: String(promo?.get ?? 1),
      startsAt: promo ? promo.startsAt : today(), endsAt: promo?.endsAt ?? "", active: promo?.active ?? true,
    },
  });
  const onSubmit = handleSubmit((v) =>
    save.mutate(
      {
        id: promo?.id ?? "new",
        input: {
          name: v.name.trim(), type: v.type as PromotionType, category: v.category, productIds: v.productIds.split(",").map((s) => s.trim()).filter(Boolean),
          value: Number(v.value) || 0, min: Number(v.min) || 0, buy: Number(v.buy) || 1, get: Number(v.get) || 1, startsAt: v.startsAt, endsAt: v.endsAt, active: v.active,
        },
      },
      {
        onSuccess: (p) => {
          toast.success(t("{name} saved.", { name: p.name }));
          navigate("/admin/promotions");
        },
        onError: (err) => !applyApiErrors(err, setError, ["name", "type", "category", "productIds", "value", "min", "buy", "get", "startsAt", "endsAt"]) && toastError(err),
      },
    ),
  );
  const field = (name: keyof Values, label: string, input: ReactNode, cls = "") => (
    <label className={cn("field", cls)}>
      <span className="field-label">{label}</span>
      {input}
      {errors[name] && <span className="field-error" role="alert">{errors[name]?.message}</span>}
    </label>
  );
  return (
    <form onSubmit={onSubmit} noValidate className="card space-y-4">
      <h2 className="card-title">{promo ? t("Edit promotion") : t("New automatic promotion")}</h2>
      <div className="grid gap-4 sm:grid-cols-2">
        {field("name", t("Name shown to shoppers"), <input className={cn("input", errors.name && "input-invalid")} placeholder="e.g. Flash sale: 20% off prawns" {...register("name")} />, "sm:col-span-2")}
        {field("type", t("Type"), (
          <select className="input" {...register("type")}>
            <option value="percent">{t("% off products or a category")}</option>
            <option value="bxgy">{t("Buy X get Y free")}</option>
            <option value="threshold">{t("Spend RM X, save RM Y")}</option>
          </select>
        ))}
        {field("category", t("Category (for % off)"), (
          <select className={cn("input", errors.category && "input-invalid")} {...register("category")}>
            <option value="">{t("— none —")}</option>
            {(categories.data ?? []).map((c) => <option key={c.id} value={c.id}>{c.label}</option>)}
          </select>
        ))}
        <label className="field sm:col-span-2">
          <span className="field-label">{t("Product IDs (comma separated)")}</span>
          <input className={cn("input font-mono", errors.productIds && "input-invalid")} placeholder="e.g. kembung, tiger-prawns" {...register("productIds")} />
          <span className="field-hint">{t("For % off (instead of a category) or Buy X get Y.")}</span>
          {errors.productIds && <span className="field-error" role="alert">{errors.productIds.message}</span>}
        </label>
        {field("value", t("% off / RM saved"), <input type="number" step="0.01" className="input" {...register("value")} />)}
        {field("min", t("Minimum spend (RM)"), <input type="number" step="0.01" className="input" {...register("min")} />)}
        {field("buy", t("Buy (X)"), <input type="number" min="1" className="input" {...register("buy")} />)}
        {field("get", t("Get free (Y)"), <input type="number" min="1" className="input" {...register("get")} />)}
        {field("startsAt", t("Starts"), <input type="date" className="input" {...register("startsAt")} />)}
        {field("endsAt", t("Ends"), <input type="date" className={cn("input", errors.endsAt && "input-invalid")} {...register("endsAt")} />)}
      </div>
      <label className="flex items-center gap-2 text-sm"><input type="checkbox" className="size-4 accent-brand-600" {...register("active")} /> {t("Active")}</label>
      <div className="flex justify-end gap-2">
        <Link to="/admin/promotions" className="btn btn-outline">{t("Cancel")}</Link>
        <button className="btn btn-primary" disabled={save.isPending}>{t("Save promotion")}</button>
      </div>
    </form>
  );
}
