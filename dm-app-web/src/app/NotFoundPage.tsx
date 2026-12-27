import { Link } from "react-router";
import { useI18n } from "@/i18n";

export function NotFoundPage() {
  const { t } = useI18n();
  return (
    <div className="mx-auto flex min-h-[50vh] max-w-md flex-col items-center justify-center gap-3 px-4 text-center">
      <p className="text-5xl">🦐</p>
      <h1 className="text-xl font-bold">{t("Page not found")}</h1>
      <p className="text-sm text-muted-foreground">{t("The page you're looking for doesn't exist or has moved.")}</p>
      <Link className="btn btn-primary" to="/">{t("Home")}</Link>
    </div>
  );
}
