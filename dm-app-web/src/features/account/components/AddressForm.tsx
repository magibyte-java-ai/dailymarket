import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import { errorMessage, isApiError } from "@/api/errors";
import type { Address } from "@/api/types";
import { Spinner } from "@/components/common/states";
import { useDeliveryQuote } from "@/features/delivery/api";
import { useI18n } from "@/i18n";
import { isPostcode } from "@/lib/format";
import { cn } from "@/lib/utils";
import { useSaveAddress } from "../api";
import { applyFieldErrors } from "../hooks";
import { addressSchema, MY_STATES, type AddressFormOutput, type AddressFormValues } from "../schemas";

const FIELDS = ["label", "fullName", "phone", "line1", "line2", "city", "state", "postcode"] as const;

interface Props {
  /** the address being edited, or null to add one */
  address: Address | null;
  defaults: { fullName: string; phone: string; firstAddress: boolean };
  onDone: () => void;
}

/** Add / edit an address (prototype account.js addressFormPage). Validates like the backend; API field errors map back. */
export function AddressForm({ address, defaults, onDone }: Props) {
  const { t } = useI18n();
  const save = useSaveAddress();
  const { register, handleSubmit, setError, watch, formState: { errors } } = useForm<AddressFormValues, unknown, AddressFormOutput>({
    resolver: zodResolver(addressSchema),
    defaultValues: address
      ? { ...address, line2: address.line2 ?? "", state: (MY_STATES as readonly string[]).includes(address.state) ? (address.state as AddressFormValues["state"]) : "Kuala Lumpur", preferred: !!address.preferred }
      : { label: "", fullName: defaults.fullName, phone: defaults.phone, line1: "", line2: "", city: "", state: "Kuala Lumpur", postcode: "", preferred: defaults.firstAddress },
  });
  const postcode = (watch("postcode") ?? "").trim();
  const zone = useDeliveryQuote(postcode);
  const zoneHint = !postcode
    ? t("We deliver across KL and the Klang Valley")
    : !isPostcode(postcode) || zone.isPending
      ? undefined
      : zone.data?.zone
        ? t("Zone {id} · {name}", { id: zone.data.zone.id, name: zone.data.zone.name })
        : t("Outside our delivery area (Self Pickup only)");

  const submit = handleSubmit((values) =>
    save.mutate(
      { id: address?.id, ...values },
      {
        onSuccess: (saved) => {
          toast.success(
            saved.zone
              ? t("{label} saved · Zone {zone}: {name}.", { label: saved.label, zone: saved.zone.id, name: saved.zone.name })
              : t("{label} saved · outside our delivery area (Self Pickup only).", { label: saved.label }),
          );
          onDone();
        },
        onError: (e) => {
          if (isApiError(e) && applyFieldErrors(e.fields, setError, FIELDS)) return;
          setError("root", { message: errorMessage(e) });
        },
      },
    ),
  );

  const field = (name: (typeof FIELDS)[number], label: string, o: { req?: boolean; auto?: string; mode?: "numeric" | "tel"; type?: string; ph?: string; wide?: boolean; hint?: string } = {}) => {
    const err = errors[name]?.message;
    const id = `addr-${name}`;
    return (
      <label className={cn("field", o.wide && "sm:col-span-2")} htmlFor={id}>
        <span className="field-label">
          {label}
          {o.req && <span className="text-rose-600"> *</span>}
        </span>
        <input
          id={id} type={o.type ?? "text"} autoComplete={o.auto} inputMode={o.mode} placeholder={o.ph}
          className={cn("input", err && "input-invalid")} aria-invalid={!!err} aria-describedby={err ? `${id}-err` : undefined}
          {...register(name)}
        />
        {err ? <span id={`${id}-err`} className="field-error" role="alert">{t(err)}</span> : o.hint ? <span className="field-hint">{o.hint}</span> : null}
      </label>
    );
  };

  return (
    <form onSubmit={submit} noValidate className="card space-y-5">
      <div className="grid items-start gap-4 sm:grid-cols-2">
        {field("label", t("Label"), { req: true, ph: t("e.g. My Home, Office, Mum's house") })}
        {field("fullName", t("Recipient name"), { req: true, auto: "name" })}
        {field("phone", t("Mobile number"), { req: true, type: "tel", auto: "tel", ph: t("e.g. 012 345 6789") })}
        {field("postcode", t("Postcode"), { req: true, mode: "numeric", auto: "postal-code", ph: t("5 digits"), hint: zoneHint })}
        {field("line1", t("Address line 1"), { req: true, wide: true, auto: "address-line1", ph: t("Unit, building, street") })}
        {field("line2", t("Address line 2"), { wide: true, auto: "address-line2", ph: t("Area, landmark (optional)") })}
        {field("city", t("City"), { req: true, auto: "address-level2" })}
        <label className="field" htmlFor="addr-state">
          <span className="field-label">{t("State")}<span className="text-rose-600"> *</span></span>
          <select id="addr-state" autoComplete="address-level1" className={cn("input", errors.state && "input-invalid")} aria-invalid={!!errors.state} {...register("state")}>
            {MY_STATES.map((s) => <option key={s} value={s}>{s}</option>)}
          </select>
          {errors.state && <span className="field-error" role="alert">{t(errors.state.message ?? "")}</span>}
        </label>
      </div>
      <label className="flex items-center gap-2 text-sm">
        <input type="checkbox" className="size-4 accent-brand-600" {...register("preferred")} /> {t("Use as my preferred delivery address")}
      </label>
      {errors.root && <p className="field-error" role="alert">{errors.root.message}</p>}
      <div className="flex flex-col-reverse gap-2 border-t border-stone-100 pt-4 sm:flex-row sm:justify-end">
        <button type="button" className="btn btn-outline" onClick={onDone} disabled={save.isPending}>{t("Cancel")}</button>
        <button className="btn btn-primary" disabled={save.isPending}>
          {save.isPending && <Spinner className="text-white" />} {address ? t("Save address") : t("Add address")}
        </button>
      </div>
    </form>
  );
}
