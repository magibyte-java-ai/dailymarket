import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { Link } from "react-router";
import { Eye, EyeOff } from "lucide-react";
import { errorMessage, isApiError } from "@/api/errors";
import { Spinner } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { useLogin, type LoginResult } from "../api";
import { emailLoginSchema, type EmailLoginValues } from "../schemas";
import { Terms } from "./Terms";

/** E-mail + password (prototype account.js emailView; a new e-mail signs up: "Log in or sign up"). */
export function EmailLoginForm({ onSession }: { onSession: (s: LoginResult) => void }) {
  const { t } = useI18n();
  const login = useLogin();
  const [showPw, setShowPw] = useState(false);
  const {
    register, handleSubmit, setError, watch, getValues,
    formState: { errors },
  } = useForm<EmailLoginValues>({ resolver: zodResolver(emailLoginSchema), defaultValues: { email: "", password: "" } });
  const ready = !!watch("email") && !!watch("password");

  const onSubmit = handleSubmit((values) =>
    login.mutate(values, {
      onSuccess: onSession,
      onError: (e) => {
        if (isApiError(e) && e.is("INVALID_CREDENTIALS")) return setError("password", { message: t("Enter a valid password") }, { shouldFocus: true });
        if (isApiError(e) && (e.fields.email || e.fields.password)) {
          if (e.fields.email) setError("email", { message: t(e.fields.email) });
          if (e.fields.password) setError("password", { message: t(e.fields.password) });
          return;
        }
        setError("root", { message: errorMessage(e) });
      },
    }),
  );

  return (
    <form onSubmit={onSubmit} noValidate className="space-y-3" aria-label={t("Log in with email")}>
      <div className="field">
        <label htmlFor="login-email" className="field-label">{t("Email")}</label>
        <input
          id="login-email" type="email" inputMode="email" autoComplete="email" autoFocus
          className={cn("input", errors.email && "input-invalid")}
          aria-invalid={!!errors.email} aria-describedby={errors.email ? "login-email-error" : undefined}
          {...register("email")}
        />
        {errors.email && <span id="login-email-error" className="field-error" role="alert">{t(errors.email.message ?? "")}</span>}
      </div>
      <div className="field">
        <label htmlFor="login-password" className="field-label">{t("Password")}</label>
        <span className="relative block">
          <input
            id="login-password" type={showPw ? "text" : "password"} autoComplete="current-password"
            className={cn("input pr-10", errors.password && "input-invalid")}
            aria-invalid={!!errors.password} aria-describedby={errors.password ? "login-password-error" : undefined}
            {...register("password")}
          />
          <button
            type="button" onClick={() => setShowPw((v) => !v)}
            aria-label={showPw ? t("Hide password") : t("Show password")} aria-pressed={showPw}
            className="absolute right-2 top-1/2 flex size-7 -translate-y-1/2 items-center justify-center rounded text-stone-500 hover:text-stone-900"
          >
            {showPw ? <EyeOff className="size-4" /> : <Eye className="size-4" />}
          </button>
        </span>
        {errors.password && <span id="login-password-error" className="field-error" role="alert">{t(errors.password.message ?? "")}</span>}
      </div>
      <p className="text-xs text-stone-600">
        {t("Forgot password?")}{" "}
        <Link to="/forgot-password" state={{ email: getValues("email") }} className="font-semibold text-brand-700 hover:underline">
          {t("Reset it")}
        </Link>
      </p>
      {errors.root && <p className="field-error" role="alert">{errors.root.message}</p>}
      <button className={cn("btn btn-primary btn-block", !ready && "opacity-60")} disabled={login.isPending}>
        {login.isPending && <Spinner className="text-white" />} {t("Continue")}
      </button>
      <Terms />
    </form>
  );
}
