import { useEffect, useState } from "react";
import { Link } from "react-router";
import { toast } from "sonner";
import { useI18n } from "@/i18n";
import { KEYS, storage } from "@/lib/storage";
import { useSaveCookies } from "../api";
import type { CookieChoice } from "../types";
import "../i18n";

const OPEN_EVENT = "dm:cookie-settings";

/** Shows the cookie banner again (e.g. from a "Cookie settings" link). */
export function openCookieSettings() {
  window.dispatchEvent(new Event(OPEN_EVENT));
}

export const readCookieChoice = () => storage.get<CookieChoice | null>(KEYS.cookieConsent, null);

/** PDPA cookie banner (prototype customer-ext.js cookieBanner): Essential only / Accept all. Works for guests (account.cookies). */
export function CookieConsentBanner() {
  const { t } = useI18n();
  const save = useSaveCookies();
  const [open, setOpen] = useState(() => !readCookieChoice());

  useEffect(() => {
    const reopen = () => setOpen(true);
    window.addEventListener(OPEN_EVENT, reopen);
    return () => window.removeEventListener(OPEN_EVENT, reopen);
  }, []);

  if (!open) return null;

  const choose = (all: boolean) => {
    const choice: CookieChoice = { essential: true, analytics: all, marketing: all, at: new Date().toISOString() };
    storage.set(KEYS.cookieConsent, choice); // the browser copy is what the shop reads; the API keeps a record
    save.mutate({ essential: true, analytics: all, marketing: all });
    setOpen(false);
    toast.success(all ? t("Thanks! All cookies on.") : t("Only essential cookies are used."));
  };

  return (
    <div role="region" aria-label={t("Cookies")} className="fixed inset-x-2 bottom-20 z-[70] mx-auto max-w-3xl rounded-xl border border-stone-200 bg-white p-4 shadow-2xl md:bottom-4">
      <p className="text-sm">
        <strong>{t("We use cookies.")}</strong>{" "}
        {t("Essential cookies keep your cart and login working. With your OK we also use analytics cookies to improve the shop.")}{" "}
        <Link to="/pages/privacy" className="text-brand-700 underline">{t("Learn more")}</Link>
      </p>
      <div className="mt-3 flex flex-wrap justify-end gap-2">
        <button type="button" className="btn btn-outline btn-sm" onClick={() => choose(false)}>{t("Essential only")}</button>
        <button type="button" className="btn btn-primary btn-sm" onClick={() => choose(true)}>{t("Accept all")}</button>
      </div>
    </div>
  );
}
