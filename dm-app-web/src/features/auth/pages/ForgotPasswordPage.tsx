import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { Link, useLocation } from "react-router";
import { Check } from "lucide-react";
import { errorMessage, isApiError } from "@/api/errors";
import { Spinner } from "@/components/common/states";
import { useDocumentTitle } from "@/features/account/hooks";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { usePasswordReset, type PasswordResetResult } from "../api";
import { resetRequestSchema } from "../schemas";
import "../i18n";

/** /forgot-password (prototype account.js resetView): e-mail a reset link (auth.passwordReset). */
export default function ForgotPasswordPage() {
  const { t } = useI18n();
  useDocumentTitle(t("Reset your password"));
  const location = useLocation();
  const initialEmail = (location.state as { email?: string } | null)?.email ?? "";
  const reset = usePasswordReset();
  const [sent, setSent] = useState<{ email: string; result: PasswordResetResult } | null>(null);
  const { register, handleSubmit, setError, formState: { errors } } = useForm<{ email: string }>({
    resolver: zodResolver(resetRequestSchema),
    defaultValues: { email: initialEmail },
  });

  const submit = handleSubmit(({ email }) =>
    reset.mutate(email, {
      onSuccess: (result) => setSent({ email, result }),
      onError: (e) => setError("email", { message: isApiError(e) && e.fields.email ? e.fields.email : errorMessage(e) }),
    }),
  );

  return (
    <div className="mx-auto max-w-sm px-4 py-8 md:py-12">
      <div className="rounded-2xl bg-white p-6 shadow-2xl ring-1 ring-stone-200">
        <h1 className="text-xl font-bold">{t("Reset your password")}</h1>
        <p className="mt-1 text-sm text-stone-600">{t("To reset your password, we need to send you an email.")}</p>
        <form onSubmit={submit} noValidate className="mt-4 space-y-3">
          <label className="field">
            <span className="field-label">{t("Email")}</span>
            <input
              type="email" inputMode="email" autoComplete="email" autoFocus={!sent}
              className={cn("input", errors.email && "input-invalid")} aria-invalid={!!errors.email}
              {...register("email")}
            />
            {errors.email && <span className="field-error" role="alert">{t(errors.email.message ?? "")}</span>}
          </label>
          {sent && (
            <div className="flex gap-2 rounded-lg bg-emerald-50 p-3 text-xs text-emerald-800" role="status">
              <span className="mt-0.5 flex size-4 shrink-0 items-center justify-center rounded-full bg-emerald-600 text-white">
                <Check className="size-3" />
              </span>
              <span>
                {t("Password reset e-mail sent to '{email}'. Remember to check your spam folder.", { email: sent.email })}
                {sent.result.demoResetUrl && (
                  <>
                    <br />
                    <Link to={sent.result.demoResetUrl} className="font-semibold underline">{t("Open the reset link (demo)")}</Link>
                  </>
                )}
              </span>
            </div>
          )}
          <div className="h-16" />
          <button className="btn btn-primary btn-block" disabled={reset.isPending || !!sent}>
            {reset.isPending && <Spinner className="text-white" />} {t("Continue")}
          </button>
        </form>
        <Link to="/login" className="mt-3 block w-full text-center text-xs font-semibold text-stone-600 hover:text-brand-700">
          {t("Back to log in")}
        </Link>
      </div>
    </div>
  );
}
