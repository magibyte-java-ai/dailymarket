import { useState } from "react";
import { useNavigate } from "react-router";
import { toast } from "sonner";
import { api } from "@/api/client";
import { errorMessage } from "@/api/errors";
import type { Session } from "@/api/types";
import { useAuth } from "@/auth/AuthProvider";
import { cn } from "@/lib/utils";

/**
 * The prototype's utility bar ("DM 2.0 prototype · view as Guest / Customer / Admin"), shown in mock mode only.
 * Guest logs out; Customer signs in as the demo customer and opens My Account; Admin signs in as the demo owner
 * and opens the back office (same as prototype/js/app.js setRole + ROLE_HOME).
 */
const ROLES = [
  { id: "guest", label: "Guest", home: "/" },
  { id: "customer", label: "Customer (logged in)", home: "/account", email: "dailymart@gmail.com", password: "password123", admin: false },
  { id: "admin", label: "Admin / Vendor", home: "/admin", email: "admin@dailymarket.com.my", password: "admin123", admin: true },
] as const;

export const isMockMode = import.meta.env.VITE_API_MODE === "mock";

export function DemoRoleBar() {
  const { isLoggedIn, isAdmin, signIn, signOut } = useAuth();
  const navigate = useNavigate();
  const [busy, setBusy] = useState(false);
  if (!isMockMode) return null;
  const current = !isLoggedIn ? "guest" : isAdmin ? "admin" : "customer";

  async function switchTo(role: (typeof ROLES)[number]) {
    if (role.id === current || busy) return;
    setBusy(true);
    try {
      if (isLoggedIn) await signOut();
      if ("email" in role) {
        const session = await api<Session>("auth.login", { body: { email: role.email, password: role.password, ...(role.admin ? { admin: true } : {}) } });
        signIn(session);
      }
      navigate(role.home);
    } catch (e) {
      toast.error(errorMessage(e));
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="no-print bg-stone-900 text-[11px] text-stone-300">
      <div className="mx-auto flex h-8 max-w-7xl items-center justify-between gap-4 px-4">
        <span className="hidden sm:inline">DM 2.0 prototype · view as</span>
        <div role="group" aria-label="Switch prototype view" className="flex gap-1">
          {ROLES.map((r) => (
            <button
              key={r.id}
              type="button"
              aria-pressed={current === r.id}
              disabled={busy}
              onClick={() => void switchTo(r)}
              className={cn("rounded-full px-3 py-0.5", current === r.id ? "bg-white text-stone-900" : "text-stone-300 hover:text-white")}
            >
              {r.label}
            </button>
          ))}
        </div>
      </div>
    </div>
  );
}
