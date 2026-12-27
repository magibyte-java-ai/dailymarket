import { useState } from "react";
import { toast } from "sonner";
import { errorMessage } from "@/api/errors";
import { Spinner } from "@/components/common/states";
import { Dialog, DialogContent, DialogDescription, DialogTitle } from "@/components/ui/dialog";
import { useI18n } from "@/i18n";
import { useSocialLogin, type LoginResult, type SocialProvider } from "../api";
import { isMockApi, mockProviderCode, PROVIDER_LABEL, providerAuthUrl } from "../oauth";
import { GitHubLogo, GoogleLogo } from "./BrandIcons";

const DEMO_ACCOUNT = { name: "John Daily", email: "dailymart@gmail.com" };

/** "Continue with Google" / "Continue with GitHub". */
export function SocialButtons({ next, onSession }: { next: string; onSession: (s: LoginResult) => void }) {
  const { t } = useI18n();
  const social = useSocialLogin();
  const [consent, setConsent] = useState<SocialProvider | null>(null);

  const start = (provider: SocialProvider) => {
    if (isMockApi()) return setConsent(provider);
    const url = providerAuthUrl(provider, next);
    if (!url) return void toast.error(t("{p} sign-in isn't set up yet.", { p: PROVIDER_LABEL[provider] }));
    window.location.assign(url);
  };

  const finish = (provider: SocialProvider, email: string, name: string) =>
    social.mutate(
      { provider, code: mockProviderCode(provider, email, name) },
      {
        onSuccess: (s) => {
          setConsent(null);
          onSession(s);
        },
        onError: (e) => toast.error(errorMessage(e)),
      },
    );

  return (
    <div className="space-y-2">
      <button type="button" className="btn btn-outline btn-block" onClick={() => start("google")} disabled={social.isPending}>
        <GoogleLogo /> {t("Continue with Google")}
      </button>
      <button type="button" className="btn btn-outline btn-block" onClick={() => start("github")} disabled={social.isPending}>
        <GitHubLogo /> {t("Continue with GitHub")}
      </button>
      {consent && <MockConsentDialog provider={consent} pending={social.isPending} onCancel={() => setConsent(null)} onContinue={(email, name) => finish(consent, email, name)} />}
    </div>
  );
}

/** Mock mode only: stands in for the provider's account chooser / consent screen. */
function MockConsentDialog({ provider, pending, onCancel, onContinue }: { provider: SocialProvider; pending: boolean; onCancel: () => void; onContinue: (email: string, name: string) => void }) {
  const { t } = useI18n();
  const [other, setOther] = useState(false);
  const [email, setEmail] = useState("");
  const [name, setName] = useState("");
  const validEmail = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(email.trim());
  const label = PROVIDER_LABEL[provider];
  return (
    <Dialog open onOpenChange={(o) => !o && !pending && onCancel()}>
      <DialogContent className="max-w-sm">
        <div className="flex items-center gap-2">
          {provider === "google" ? <GoogleLogo className="size-6" /> : <GitHubLogo className="size-6" />}
          <DialogTitle className="text-base">{t("Sign in with {p}", { p: label })}</DialogTitle>
        </div>
        <DialogDescription>
          {t("Choose an account to continue to DailyMarket. {p} will share your name, e-mail and profile picture.", { p: label })}
        </DialogDescription>
        <p className="rounded-lg bg-amber-50 px-3 py-1.5 text-[11px] text-amber-800">{t("Mock mode: this stands in for the {p} consent screen.", { p: label })}</p>
        {!other ? (
          <div className="space-y-2">
            <button type="button" className="flex w-full items-center gap-3 rounded-lg border p-3 text-left hover:bg-muted" disabled={pending} onClick={() => onContinue(DEMO_ACCOUNT.email, DEMO_ACCOUNT.name)}>
              <span className="flex size-9 items-center justify-center rounded-full bg-brand-600 font-bold text-white" aria-hidden="true">J</span>
              <span className="min-w-0 flex-1 text-sm">
                <span className="block font-semibold">{DEMO_ACCOUNT.name}</span>
                <span className="block truncate text-muted-foreground">{DEMO_ACCOUNT.email}</span>
              </span>
              {pending && <Spinner />}
            </button>
            <button type="button" className="btn btn-ghost btn-block" onClick={() => setOther(true)} disabled={pending}>
              {t("Use another account")}
            </button>
          </div>
        ) : (
          <form
            className="space-y-3"
            onSubmit={(e) => {
              e.preventDefault();
              if (validEmail) onContinue(email, name);
            }}
          >
            <label className="field">
              <span className="field-label">{t("Email")}</span>
              <input className="input" type="email" autoComplete="email" value={email} onChange={(e) => setEmail(e.target.value)} autoFocus />
            </label>
            <label className="field">
              <span className="field-label">{t("Full name")}</span>
              <input className="input" autoComplete="name" value={name} onChange={(e) => setName(e.target.value)} />
            </label>
            <button className="btn btn-primary btn-block" disabled={!validEmail || pending}>
              {pending && <Spinner className="text-white" />} {t("Continue")}
            </button>
          </form>
        )}
        <button type="button" className="btn btn-link btn-sm justify-self-center" onClick={onCancel} disabled={pending}>
          {t("Cancel")}
        </button>
      </DialogContent>
    </Dialog>
  );
}
