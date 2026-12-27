import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { Link, Navigate, useNavigate, useSearchParams } from "react-router";
import { Boxes, Loader2 } from "lucide-react";
import { errorMessage, isApiError } from "@/api/errors";
import { useAuth } from "@/auth/AuthProvider";
import { LanguageSwitcher } from "@/components/common/LanguageSwitcher";
import { useI18n } from "@/i18n";
import { useAdminLogin } from "../api";
import { FieldError, useDocumentTitle } from "../components/common";

const schema = z.object({
  email: z.string().trim().min(1, "Enter your staff e-mail").email("Enter a valid e-mail"),
  password: z.string().min(1, "Enter your password"),
});
type Values = z.infer<typeof schema>;

/** Only allow in-app admin paths for ?next= (no open redirects). */
function safeNext(next: string | null): string {
  return next && next.startsWith("/admin") && !next.startsWith("/admin/login") ? next : "/admin";
}

export default function AdminLoginPage() {
  const { t } = useI18n();
  useDocumentTitle(t("Staff sign in"));
  const { isAdmin, signIn } = useAuth();
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const next = safeNext(params.get("next"));
  const login = useAdminLogin();
  const form = useForm<Values>({ resolver: zodResolver(schema), defaultValues: { email: "", password: "" } });
  const { errors } = form.formState;

  if (isAdmin) return <Navigate to={next} replace />;

  const onSubmit = form.handleSubmit(async (v) => {
    try {
      const session = await login.mutateAsync(v);
      if (!session.admin) {
        form.setError("root", { message: t("This is a customer account. Use a staff account to open the back office.") });
        return;
      }
      signIn(session);
      navigate(next, { replace: true });
    } catch (e) {
      if (isApiError(e)) {
        for (const [k, m] of Object.entries(e.fields)) if (k === "email" || k === "password") form.setError(k, { message: m });
        form.setError("root", { message: e.status === 401 ? t("Wrong e-mail or password.") : errorMessage(e) });
      } else form.setError("root", { message: errorMessage(e) });
    }
  });

  return (
    <div className="flex min-h-dvh flex-col items-center justify-center bg-muted/40 px-4 py-10">
      <div className="absolute top-4 right-4"><LanguageSwitcher compact /></div>
      <div className="w-full max-w-sm">
        <div className="mb-6 flex items-center justify-center gap-2 text-xl font-bold text-brand-800">
          <Boxes className="size-6 text-brand-600" /> DailyMarket Admin
        </div>
        <form onSubmit={onSubmit} className="card space-y-4" noValidate aria-describedby={errors.root ? "login-error" : undefined}>
          <div>
            <h1 className="card-title">{t("Staff sign in")}</h1>
            <p className="card-sub">{t("Back office for orders, catalogue and customers.")}</p>
          </div>
          {errors.root?.message && (
            <p id="login-error" role="alert" className="rounded-lg bg-red-50 px-3 py-2 text-sm text-red-700">{errors.root.message}</p>
          )}
          <label className="field">
            <span className="field-label">{t("E-mail")}</span>
            <input className="input" type="email" autoComplete="username" autoFocus aria-invalid={!!errors.email} aria-describedby="email-err" {...form.register("email")} />
            <FieldError id="email-err" message={errors.email?.message && t(errors.email.message)} />
          </label>
          <label className="field">
            <span className="field-label">{t("Password")}</span>
            <input className="input" type="password" autoComplete="current-password" aria-invalid={!!errors.password} aria-describedby="pw-err" {...form.register("password")} />
            <FieldError id="pw-err" message={errors.password?.message && t(errors.password.message)} />
          </label>
          <button className="btn btn-primary btn-block" disabled={login.isPending}>
            {login.isPending && <Loader2 className="size-4 animate-spin" />} {t("Sign in")}
          </button>
          {import.meta.env.VITE_API_MODE !== "live" && (
            <p className="text-xs text-muted-foreground">
              {t("Demo:")} admin@dailymarket.com.my / admin123 · packer@dailymarket.com.my / packer123
            </p>
          )}
        </form>
        <p className="mt-4 text-center text-sm">
          <Link to="/" className="text-brand-700 hover:underline">{t("← Back to the store")}</Link>
        </p>
      </div>
    </div>
  );
}
