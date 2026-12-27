import { Link } from "react-router";
import { useI18n } from "@/i18n";

/** "By continuing, you agree to our Terms of Service & Privacy Policy." (prototype account.js terms) */
export function Terms() {
  const { t } = useI18n();
  return (
    <p className="text-[11px] text-stone-500">
      {t("By continuing, you agree to our")}{" "}
      <Link to="/pages/terms" className="text-brand-700 underline">{t("Terms of Service")}</Link> &amp;{" "}
      <Link to="/pages/privacy" className="text-brand-700 underline">{t("Privacy Policy")}</Link>.
    </p>
  );
}
