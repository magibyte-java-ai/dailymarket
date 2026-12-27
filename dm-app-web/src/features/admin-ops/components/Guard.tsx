import type { ReactNode } from "react";
import { useAuth } from "@/auth/AuthProvider";
import { useI18n } from "@/i18n";
import { PERMISSIONS } from "../logic";

/** Pages respect the signed-in staff member's role (prototype admin-ops.js guard / noAccess). */
export function Guard({ perm, children }: { perm: string; children: ReactNode }) {
  const { t } = useI18n();
  const { user, can } = useAuth();
  if (can(perm)) return <>{children}</>;
  const needed = PERMISSIONS.find((p) => p.id === perm)?.label ?? perm;
  return (
    <div className="card text-sm">
      <p className="font-semibold">{t("No access")}</p>
      <p className="text-stone-600">{t("{name} ({role}) can't open this page. Needed: {perm}.", { name: user?.name ?? "", role: user?.role ?? "", perm: t(needed) })}</p>
    </div>
  );
}
