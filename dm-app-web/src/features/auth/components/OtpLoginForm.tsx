import { useEffect, useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import { errorMessage, isApiError } from "@/api/errors";
import { Spinner } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { useOtpRequest, useOtpVerify, type LoginResult } from "../api";
import { normalizeMyMobile, otpFormSchema, toE164, type OtpFormValues } from "../schemas";
import { Terms } from "./Terms";

/**
 * Mobile OTP (prototype account.js phoneView): one form. "Request OTP" sends a code; the number stays above the
 * code field, with a 30-second resend countdown, and "Verify" logs in (a new number signs up).
 */
export function OtpLoginForm({ onSession }: { onSession: (s: LoginResult) => void }) {
  const { t } = useI18n();
  const request = useOtpRequest();
  const verify = useOtpVerify();
  const [sent, setSent] = useState(false);
  const [resendAt, setResendAt] = useState(0);
  const secondsLeft = useSecondsLeft(resendAt);
  const { register, handleSubmit, setError, watch, getValues, formState: { errors } } = useForm<OtpFormValues>({
    resolver: zodResolver(otpFormSchema),
    defaultValues: { phone: "", otp: "" },
  });
  const ready = sent ? !!watch("otp") : !!watch("phone");

  const send = (national: string, again = false) =>
    request.mutate(toE164(national), {
      onSuccess: (r) => {
        setSent(true);
        setResendAt(Date.now() + r.resendAfterSeconds * 1000);
        if (again) toast.success(t("A new code was sent to +60 {phone}", { phone: national.replace(/^0/, "") }));
      },
      onError: (e) => {
        if (again) {
          toast.error(errorMessage(e));
          if (isApiError(e) && e.status === 429) setResendAt(Date.now() + 30_000);
        } else setError("phone", { message: isApiError(e) && e.fields.phone ? e.fields.phone : errorMessage(e) }, { shouldFocus: true });
      },
    });

  const submit = handleSubmit(({ phone, otp }) => {
    const national = normalizeMyMobile(phone)!;
    if (!sent) return send(national);
    const code = otp.trim();
    if (!code) return setError("otp", { message: "Verification code is required" }, { shouldFocus: true });
    verify.mutate(
      { phone: toE164(national), code },
      {
        onSuccess: onSession,
        onError: (e) => setError("otp", { message: isApiError(e) && e.fields.code ? e.fields.code : errorMessage(e) }, { shouldFocus: true }),
      },
    );
  });

  const resend = () => {
    const national = normalizeMyMobile(getValues("phone"));
    if (national) send(national, true);
    else setError("phone", { message: "Enter a valid Malaysian mobile number" }, { shouldFocus: true });
  };

  const pending = request.isPending || verify.isPending;
  return (
    <form onSubmit={submit} noValidate className="mt-4 space-y-3" aria-label={t("Log in with mobile number")}>
      <div className="field">
        <label htmlFor="otp-phone" className="field-label">{t("Mobile number")}</label>
        <span className="relative block">
          <span className="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-sm font-semibold text-stone-700" aria-hidden="true">+60</span>
          <input
            id="otp-phone" type="text" inputMode="tel" autoComplete="tel-national" autoFocus={!sent} placeholder={t("Mobile number")}
            className={cn("input pl-12", errors.phone && "input-invalid")}
            aria-invalid={!!errors.phone} aria-describedby={errors.phone ? "otp-phone-error" : undefined}
            {...register("phone")}
          />
        </span>
        {errors.phone && <span id="otp-phone-error" className="field-error" role="alert">{t(errors.phone.message ?? "")}</span>}
      </div>
      {sent && (
        <>
          <div className="field">
            <label htmlFor="otp-code" className="field-label">{t("Enter the OTP code")}</label>
            <input
              id="otp-code" type="text" inputMode="numeric" autoComplete="one-time-code" autoFocus placeholder={t("Enter the OTP code")}
              className={cn("input", errors.otp && "input-invalid")}
              aria-invalid={!!errors.otp} aria-describedby={errors.otp ? "otp-code-error" : undefined}
              {...register("otp")}
            />
            {errors.otp && <span id="otp-code-error" className="field-error" role="alert">{t(errors.otp.message ?? "")}</span>}
          </div>
          <p className="text-xs" aria-live="polite">
            {secondsLeft > 0 ? (
              <span className="text-stone-500">{t("Resend code in {s}", { s: `0:${String(secondsLeft).padStart(2, "0")}` })}</span>
            ) : (
              <button type="button" className="font-semibold text-brand-700 hover:underline disabled:opacity-50" onClick={resend} disabled={request.isPending}>
                {t("Resend code")}
              </button>
            )}
          </p>
          {import.meta.env.VITE_API_MODE === "mock" && (
            <p className="rounded-lg bg-amber-50 px-3 py-1.5 text-[11px] text-amber-800">
              {t("Prototype: the demo code is")} <strong>1234</strong>.
            </p>
          )}
        </>
      )}
      <div className="h-6" />
      <Terms />
      <button className={cn("btn btn-primary btn-block", !ready && "opacity-60")} disabled={pending}>
        {pending && <Spinner className="text-white" />} {sent ? t("Verify") : t("Request OTP")}
      </button>
    </form>
  );
}

function useSecondsLeft(until: number) {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    if (until <= Date.now()) return;
    const id = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(id);
  }, [until]);
  return Math.max(0, Math.ceil((until - now) / 1000));
}
