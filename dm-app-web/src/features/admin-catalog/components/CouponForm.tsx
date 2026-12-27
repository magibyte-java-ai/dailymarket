import type { ReactNode } from "react";
import { Link } from "react-router";
import { useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { isApiError } from "@/api/errors";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";
import type { CouponAdmin, CouponInput } from "../types";
import { applyApiErrors, toastError } from "./common";

const iso = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
const today = () => iso(new Date());

/** Coupon rules (prototype submitCoupon), mirrored by the mock API's validateCoupon. */
export const couponSchema = (isNew: boolean) =>
  z
    .object({
      code: z.string().trim().regex(/^[A-Za-z0-9]{4,15}$/, "4–15 letters or numbers, no spaces."),
      title: z.string().trim().min(1, "Title is required."),
      label: z.string().trim().min(1, "Description is required."),
      type: z.enum(["percent", "fixed", "shipping"]),
      value: z.string(),
      min: z.string(),
      maxUses: z.string(),
      expiresAt: z.string(),
    })
    .superRefine((v, ctx) => {
      const add = (path: string, message: string) => ctx.addIssue({ code: "custom", path: [path], message });
      const val = Number(v.value);
      const min = v.min.trim() === "" ? 0 : Number(v.min);
      if (v.type === "percent" && !(Number.isInteger(val) && val >= 1 && val <= 90)) add("value", "Percentage must be a whole number from 1 to 90.");
      if (v.type === "fixed" && !(val > 0)) add("value", "Amount must be more than 0.");
      if (!(min >= 0)) add("min", "Minimum spend must be 0 or more.");
      if (v.type === "fixed" && val > 0 && min > 0 && val >= min) add("value", "Amount off should be less than the minimum spend.");
      const max = Number(v.maxUses);
      if (!(Number.isInteger(max) && max >= 1 && max <= 99)) add("maxUses", "Uses per customer must be 1–99.");
      if (!/^\d{4}-\d{2}-\d{2}$/.test(v.expiresAt)) add("expiresAt", "Choose an expiry date.");
      else if (isNew && v.expiresAt < today()) add("expiresAt", "Expiry date can't be in the past.");
    });

export type CouponFormValues = z.infer<ReturnType<typeof couponSchema>>;

function defaults(c?: CouponAdmin): CouponFormValues {
  const exp = new Date();
  exp.setDate(exp.getDate() + 30);
  return c
    ? { code: c.code, title: c.title ?? "", label: c.label ?? "", type: c.type, value: String(c.value), min: String(c.min), maxUses: String(c.maxUses || 1), expiresAt: c.expiresAt?.slice(0, 10) ?? "" }
    : { code: "", title: "", label: "", type: "percent", value: "10", min: "0", maxUses: "1", expiresAt: iso(exp) };
}

/**
 * Create / edit a coupon with the "How customers see it" preview (prototype couponForm). `onSave` gets the code and
 * API body and should throw the ApiError on failure (field errors are placed on the inputs).
 */
export function CouponForm({ coupon, onSave, saving }: { coupon?: CouponAdmin; onSave: (code: string, input: CouponInput) => Promise<unknown>; saving?: boolean }) {
  const { t } = useI18n();
  const isNew = !coupon;
  const { register, handleSubmit, control, setError, formState: { errors } } = useForm<CouponFormValues>({ resolver: zodResolver(couponSchema(isNew)), defaultValues: defaults(coupon) });
  const v = useWatch({ control }) as CouponFormValues;
  const errorCount = Object.keys(errors).length;

  const onSubmit = handleSubmit(async (f) => {
    const code = f.code.trim().toUpperCase();
    try {
      await onSave(code, {
        title: f.title.trim(), label: f.label.trim(), type: f.type, value: f.type === "shipping" ? 0 : Number(f.value), min: Number(f.min || 0),
        maxUses: Number(f.maxUses), expiresAt: f.expiresAt, ...(isNew ? { isNew: true } : {}),
      });
    } catch (err) {
      if (isApiError(err) && err.reason === "CODE_TAKEN") setError("code", { message: err.message });
      else if (!applyApiErrors(err, setError)) toastError(err);
    }
  });

  const inp = (name: keyof CouponFormValues) => cn("input", errors[name] && "input-invalid");
  const field = (name: keyof CouponFormValues, label: string, input: ReactNode, required = true) => (
    <label className="field">
      <span className="field-label">{label}{required && <span className="text-destructive"> *</span>}</span>
      {input}
      {errors[name] && <span className="field-error" role="alert">{errors[name]?.message}</span>}
    </label>
  );
  return (
    <form onSubmit={onSubmit} noValidate className="space-y-5">
      <Link to="/admin/coupons" className="text-sm text-muted-foreground hover:text-brand-700">← {t("All coupons")}</Link>
      {errorCount > 0 && <div role="alert" className="rounded-xl border border-red-200 bg-red-50 p-3 text-sm text-red-700">{t("Please fix {n} field(s) below.", { n: errorCount })}</div>}
      <div className="grid gap-5 lg:grid-cols-[1fr_18rem]">
        <section className="card">
          <h2 className="card-title mb-4">{isNew ? t("Create coupon") : t("Edit {code}", { code: coupon.code })}</h2>
          <div className="grid gap-4 sm:grid-cols-2">
            {field("code", t("Coupon code"), <input className={cn(inp("code"), "font-mono uppercase", !isNew && "bg-muted")} readOnly={!isNew} placeholder="e.g. RAYA20" {...register("code")} />)}
            {field("title", t("Title shown to customers"), <input className={inp("title")} placeholder="e.g. 20% Off. Raya Feast!" {...register("title")} />)}
            {field("label", t("Description"), <input className={inp("label")} placeholder="e.g. 20% off orders over RM80" {...register("label")} />)}
            {field("type", t("Discount type"), (
              <select className="input" {...register("type")}>
                <option value="percent">{t("% off")}</option>
                <option value="fixed">{t("RM off")}</option>
                <option value="shipping">{t("Free delivery")}</option>
              </select>
            ))}
            {v.type !== "shipping" && field("value", v.type === "percent" ? t("Percentage (%)") : t("Amount (RM)"), <input type="number" min="0" step={v.type === "percent" ? 1 : 0.01} className={inp("value")} {...register("value")} />)}
            {field("min", t("Minimum spend (RM)"), <input type="number" min="0" step="0.01" className={inp("min")} {...register("min")} />, false)}
            {field("maxUses", t("Uses per customer"), <input type="number" min="1" max="99" className={inp("maxUses")} {...register("maxUses")} />)}
            {field("expiresAt", t("Valid until (inclusive)"), <input type="date" min={today()} className={inp("expiresAt")} {...register("expiresAt")} />)}
          </div>
        </section>
        <aside className="space-y-3 lg:sticky lg:top-20 lg:self-start">
          <section className="card">
            <h2 className="card-title mb-4">{t("How customers see it")}</h2>
            <div className="rounded-xl bg-muted p-3 text-xs">
              <p className="text-sm font-bold">{v.title || t("Coupon title")}</p>
              <p className="font-mono text-brand-700">{(v.code || "CODE").toUpperCase()}</p>
              <p className="text-muted-foreground">{v.label || t("Description")}</p>
              <p className="mt-1 text-muted-foreground">{t("Min. Spend")} {formatRM(Number(v.min) || 0)} · {t("Use by")} {v.expiresAt || "—"} · {t("Used")} 0/{v.maxUses || 1}</p>
            </div>
          </section>
          <button className="btn btn-primary btn-block" disabled={saving}>{isNew ? t("Create coupon") : t("Save coupon")}</button>
          <Link to="/admin/coupons" className="block text-center text-sm text-muted-foreground hover:underline">{t("Cancel")}</Link>
        </aside>
      </div>
    </form>
  );
}
