import { useEffect, useRef, useState } from "react";
import { Link, Navigate, useNavigate, useSearchParams } from "react-router";
import { ChevronRight } from "lucide-react";
import { toast } from "sonner";
import { errorMessage } from "@/api/errors";
import { useAuth } from "@/auth/AuthProvider";
import { LoadingBlock } from "@/components/common/states";
import { useDocumentTitle } from "@/features/account/hooks";
import { useI18n } from "@/i18n";
import { useSocialLogin, type LoginResult } from "../api";
import { EmailLoginForm } from "../components/EmailLoginForm";
import { OtpLoginForm } from "../components/OtpLoginForm";
import { SocialButtons } from "../components/SocialButtons";
import { consumeOAuthReturn, redirectUri } from "../oauth";
import { destinationFor, safeNext } from "../redirect";
import "../i18n";

type Mode = "email" | "phone";

/**
 * /login?next=… (prototype account.js login sheet): Google / GitHub, e-mail + password, or mobile OTP, and
 * "Continue as Guest" ("Checkout as Guest" when coming from checkout).
 */
export default function LoginPage() {
  const { t } = useI18n();
  useDocumentTitle(t("Log in or sign up"));
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const { session, signIn } = useAuth();
  const [mode, setMode] = useState<Mode>(params.get("mode") === "phone" ? "phone" : "email");
  const next = params.get("next");
  // only redirect someone who arrives already logged in; a login on this page navigates itself
  const loggedInOnArrival = useRef(!!session);

  const finish = (s: LoginResult) => {
    signIn(s);
    const first = (s.user.name ?? "").split(" ")[0];
    toast.success(first ? t("Welcome back, {name}!", { name: first }) : t("Welcome to DailyMarket!"));
    navigate(destinationFor(s, next), { replace: true });
  };

  const oauthCode = params.get("code");
  if (oauthCode)
    return (
      <OAuthReturn
        code={oauthCode}
        state={params.get("state")}
        onSession={(s, n) => {
          signIn(s);
          navigate(destinationFor(s, n), { replace: true });
        }}
      />
    );

  if (loggedInOnArrival.current && session) return <Navigate to={destinationFor(session, next)} replace />;

  const guestTo = safeNext(next, "/");
  const checkoutGuest = guestTo.startsWith("/checkout");
  const guestTarget = guestTo.startsWith("/account") ? "/" : guestTo;
  const switchLink = (to: Mode, label: string) => (
    <button type="button" onClick={() => setMode(to)} className="mt-3 w-full text-center text-xs font-semibold text-stone-600 hover:text-brand-700">
      {t(label)}
    </button>
  );

  return (
    <div className="mx-auto max-w-sm px-4 py-8 md:py-12">
      <div className="rounded-2xl bg-white p-6 shadow-2xl ring-1 ring-stone-200">
        <h1 className="text-xl font-bold">{t("Log in or sign up")}</h1>
        {mode === "email" ? (
          <>
            <div className="mt-4">
              <SocialButtons next={safeNext(next)} onSession={finish} />
            </div>
            <p className="my-4 flex items-center gap-3 text-xs text-stone-500">
              <span className="h-px flex-1 bg-stone-200" />
              {t("or continue with")}
              <span className="h-px flex-1 bg-stone-200" />
            </p>
            <EmailLoginForm onSession={finish} />
            {switchLink("phone", "Log in with mobile number instead")}
          </>
        ) : (
          <>
            <p className="mt-1 text-sm text-stone-600">{t("Enter your mobile number, and we'll send a code to confirm it.")}</p>
            <OtpLoginForm onSession={finish} />
            {switchLink("email", "Log in with email instead")}
          </>
        )}
        <Link to={guestTarget} className="mx-auto mt-4 flex w-fit items-center gap-1 text-sm font-semibold text-brand-700 hover:underline">
          {checkoutGuest ? t("Checkout as Guest") : t("Continue as Guest")} <ChevronRight className="size-4" />
        </Link>
      </div>
    </div>
  );
}

/** Back from Google / GitHub with ?code=&state= (live mode): exchange the code once. */
function OAuthReturn({ code, state, onSession }: { code: string; state: string | null; onSession: (s: LoginResult, next: string) => void }) {
  const { t } = useI18n();
  const navigate = useNavigate();
  const social = useSocialLogin();
  const started = useRef(false);

  useEffect(() => {
    if (started.current) return;
    started.current = true;
    const saved = consumeOAuthReturn(state);
    if (!saved) {
      toast.error(t("That sign-in link has expired. Please try again."));
      navigate("/login", { replace: true });
      return;
    }
    social.mutate(
      { provider: saved.provider, code, redirectUri: redirectUri() },
      {
        onSuccess: (s) => onSession(s, saved.next),
        onError: (e) => {
          toast.error(errorMessage(e));
          navigate(`/login?next=${encodeURIComponent(saved.next)}`, { replace: true });
        },
      },
    );
  }, [code, state, navigate, onSession, social, t]);

  return <LoadingBlock label={t("Signing you in…")} />;
}
