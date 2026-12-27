import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { Link, useNavigate, useSearchParams } from "react-router";
import { Eye, EyeOff } from "lucide-react";
import { toast } from "sonner";
import { errorMessage, isApiError } from "@/api/errors";
import { EmptyState, Spinner } from "@/components/common/states";
import { useAuth } from "@/auth/AuthProvider";
import { useDocumentTitle } from "@/features/account/hooks";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { usePasswordSet } from "../api";
import { setPasswordSchema, type SetPasswordValues } from "../schemas";
import "../i18n";

/** /reset-password?token=… (prototype account.js setPassword page, from the reset e-mail): choose a new password. */
export default function ResetPasswordPage() {
  const { t } = useI18n();
  useDocumentTitle(t("Reset your password"));
  const [params] = useSearchParams();
  const token = params.get("token") ?? "";
  const navigate = useNavigate();
  const { isLoggedIn, signOut } = useAuth();
  const setPassword = usePasswordSet();
  const [show, setShow] = useState(false);
  const [expired, setExpired] = useState(false);
  const { register, handleSubmit, setError, formState: { errors } } = useForm<SetPasswordValues>({
    resolver: zodResolver(setPasswordSchema),
    defaultValues: { password: "", confirm: "" },
  });

  if (!token || expired)
    return (
      <EmptyState
        icon="🔑"
        title={t("This reset link has expired")}
        text={t("Reset links work once and for one hour. Ask for a new one.")}
        action={<Link to="/forgot-password" className="btn btn-primary">{t("Send a new link")}</Link>}
      />
    );

  const submit = handleSubmit(({ password }) =>
    setPassword.mutate(
      { resetToken: token, password },
      {
        onSuccess: async () => {
          // the backend logs out every session after a reset
          if (isLoggedIn) await signOut();
          toast.success(t("Password saved. Please log in with your new password."));
          navigate("/login", { replace: true });
        },
        onError: (e) => {
          if (isApiError(e) && (e.is("TOKEN_EXPIRED") || e.status === 410)) return setExpired(true);
          setError("password", { message: isApiError(e) && e.fields.password ? e.fields.password : errorMessage(e) });
        },
      },
    ),
  );

  const field = (name: keyof SetPasswordValues, label: string, placeholder: string) => {
    const err = errors[name]?.message;
    return (
      <div>
        <label className={cn("flex items-center rounded-lg border bg-stone-50 px-3 focus-within:border-brand-600 focus-within:bg-white", err ? "border-rose-400" : "border-stone-200")}>
          <span className="sr-only">{label}</span>
          <input
            type={show ? "text" : "password"} autoComplete="new-password" placeholder={placeholder} aria-invalid={!!err}
            className="w-full bg-transparent py-2.5 text-sm outline-none"
            {...register(name)}
          />
          <button type="button" onClick={() => setShow((v) => !v)} aria-label={show ? t("Hide passwords") : t("Show passwords")} aria-pressed={show} className="text-stone-400">
            {show ? <EyeOff className="size-4" /> : <Eye className="size-4" />}
          </button>
        </label>
        {err && <p className="mt-1 text-xs text-rose-600" role="alert">{t(err)}</p>}
      </div>
    );
  };

  return (
    <div className="mx-auto max-w-md px-4 py-10">
      <h1 className="text-xl font-bold">{t("Reset your password")}</h1>
      <p className="mt-1 text-sm text-stone-600">{t("Your password must be at least 8 characters long.")}</p>
      <form onSubmit={submit} noValidate className="mt-5 space-y-3">
        {field("password", t("New password"), t("Enter new password"))}
        {field("confirm", t("Confirm new password"), t("Confirm new password"))}
        <button className="btn btn-primary btn-block mt-4" disabled={setPassword.isPending}>
          {setPassword.isPending && <Spinner className="text-white" />} {t("Save password")}
        </button>
      </form>
    </div>
  );
}
