import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { toast } from "sonner";
import { errorMessage, isApiError } from "@/api/errors";
import { useAuth } from "@/auth/AuthProvider";
import { useTitle } from "@/features/catalog/useTitle";
import { usePickupStores } from "@/features/delivery/api";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { useSendContact } from "../api";

const contactSchema = z.object({
  name: z.string().trim().min(1, "Enter your name"),
  email: z.string().trim().email("Enter a valid email address"),
  message: z.string().trim().min(10, "Write at least 10 characters.").max(2000),
});
type Values = z.infer<typeof contactSchema>;

/** /contact (prototype account.js DM.views.contact): intro and our stores, plus the message form (contact.send). */
export default function ContactPage() {
  const { t } = useI18n();
  useTitle(t("Contact us"));
  const { user, isAdmin } = useAuth();
  const stores = usePickupStores();
  const send = useSendContact();
  const [formError, setFormError] = useState<string | null>(null);
  const { register, handleSubmit, setError, reset, formState: { errors } } = useForm<Values>({
    resolver: zodResolver(contactSchema),
    defaultValues: { name: !isAdmin ? (user?.name ?? "") : "", email: !isAdmin ? (user?.email ?? "") : "", message: "" },
  });

  const onSubmit = handleSubmit((v) => {
    setFormError(null);
    send.mutate(v, {
      onSuccess: (r) => {
        toast.success(t("Message sent."), { description: t("Your reference is {id}.", { id: r.ticketId }) });
        reset({ ...v, message: "" });
      },
      onError: (e) => {
        if (isApiError(e) && Object.keys(e.fields).length) {
          for (const [k, msg] of Object.entries(e.fields)) {
            if (k in contactSchema.shape) setError(k as keyof Values, { message: msg });
            else setFormError(msg);
          }
        } else setFormError(errorMessage(e));
      },
    });
  });

  const err = (name: keyof Values) =>
    errors[name] ? <span className="field-error" role="alert">{t(errors[name]?.message ?? "")}</span> : null;

  return (
    <div className="mx-auto grid max-w-5xl gap-8 px-4 py-10 lg:grid-cols-2">
      <div>
        <h1 className="text-2xl font-bold">{t("Contact us")}</h1>
        <p className="mt-3 text-stone-600">{t("Questions about an order, delivery or our seafood? Send us a message or chat on WhatsApp.")}</p>
        <ul className="mt-6 space-y-2 text-sm">
          {(stores.data?.stores ?? []).map((s) => (
            <li key={s.id}>
              <strong>{s.name}</strong>
              <br />
              {s.address}
              {s.hours && (
                <>
                  <br />
                  <span className="text-stone-500">{s.hours}</span>
                </>
              )}
            </li>
          ))}
        </ul>
      </div>
      <form onSubmit={onSubmit} noValidate className="h-fit space-y-3 rounded-2xl border border-stone-200 bg-white p-6">
        <div>
          <input {...register("name")} autoComplete="name" placeholder={t("Name")} aria-label={t("Name")} className={cn("input", errors.name && "input-invalid")} aria-invalid={!!errors.name} />
          {err("name")}
        </div>
        <div>
          <input {...register("email")} type="email" autoComplete="email" placeholder={t("Email address")} aria-label={t("Email address")} className={cn("input", errors.email && "input-invalid")} aria-invalid={!!errors.email} />
          {err("email")}
        </div>
        <div>
          <textarea {...register("message")} rows={4} placeholder={t("Message")} aria-label={t("Message")} className={cn("input h-auto py-2", errors.message && "input-invalid")} aria-invalid={!!errors.message} />
          {err("message")}
        </div>
        {formError && <p className="field-error" role="alert">{formError}</p>}
        <button type="submit" className="btn btn-primary btn-block" disabled={send.isPending}>{send.isPending ? t("Sending…") : t("Send message")}</button>
      </form>
    </div>
  );
}
