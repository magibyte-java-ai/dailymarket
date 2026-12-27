import type { ReactNode } from "react";
import { useFormContext, type FieldPath } from "react-hook-form";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import type { CheckoutValues } from "../schema";

/** The prototype's state list (data.js states). */
export const MY_STATES = ["Kuala Lumpur", "Selangor", "Putrajaya", "Negeri Sembilan", "Melaka", "Johor", "Pahang", "Perak", "Penang", "Kedah", "Perlis", "Kelantan", "Terengganu"];

/** Nested error message for a checkout field. */
export function useFieldError(name: FieldPath<CheckoutValues>): string | undefined {
  const { getFieldState, formState } = useFormContext<CheckoutValues>();
  return getFieldState(name, formState).error?.message;
}

/**
 * Text input bound to the checkout form, placeholder-only like the prototype (the placeholder is also its accessible
 * name). Errors are listed in the "Please fix the following" box; the field turns red.
 */
export function PlainInput({ name, placeholder, type = "text", autoComplete, inputMode, className }: {
  name: FieldPath<CheckoutValues>;
  placeholder: string;
  type?: string;
  autoComplete?: string;
  inputMode?: "text" | "numeric" | "tel" | "email";
  className?: string;
}) {
  const { t } = useI18n();
  const { register } = useFormContext<CheckoutValues>();
  const err = useFieldError(name);
  return (
    <input
      id={`co-${name.replace(/\./g, "-")}`}
      type={type}
      autoComplete={autoComplete ?? "off"}
      inputMode={inputMode}
      placeholder={t(placeholder)}
      aria-label={t(placeholder)}
      aria-invalid={!!err}
      className={cn("input", err && "input-invalid", className)}
      {...register(name)}
    />
  );
}

/** Labelled input (e-Invoice details: `field / field-label`). */
export function TextField({ name, label, placeholder, className }: { name: FieldPath<CheckoutValues>; label: string; placeholder?: string; className?: string }) {
  const { t } = useI18n();
  const { register } = useFormContext<CheckoutValues>();
  const err = useFieldError(name);
  return (
    <label className={cn("field", className)}>
      <span className="field-label">{t(label)}</span>
      <input placeholder={placeholder ? t(placeholder) : undefined} aria-invalid={!!err} className={cn("input", err && "input-invalid")} {...register(name)} />
    </label>
  );
}

export function SectionTitle({ children }: { children: ReactNode }) {
  return <p className="mt-6 border-t border-stone-100 pt-5 text-sm font-semibold first:mt-0 first:border-0 first:pt-0">{children}</p>;
}
