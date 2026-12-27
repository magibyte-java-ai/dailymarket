import type { ReactNode } from "react";
import { Navigate, useLocation } from "react-router";
import { useAuth } from "./AuthProvider";

/** Customer-only pages: send guests to /login?next=… */
export function RequireCustomer({ children }: { children: ReactNode }) {
  const { isLoggedIn, isAdmin } = useAuth();
  const location = useLocation();
  if (!isLoggedIn || isAdmin) {
    return <Navigate to={`/login?next=${encodeURIComponent(location.pathname + location.search)}`} replace />;
  }
  return <>{children}</>;
}

/** Back office: staff session required; optional permission (e.g. "orders", "settings"). */
export function RequireAdmin({ children, permission }: { children: ReactNode; permission?: string }) {
  const { isAdmin, can } = useAuth();
  const location = useLocation();
  if (!isAdmin) return <Navigate to={`/admin/login?next=${encodeURIComponent(location.pathname)}`} replace />;
  if (permission && !can(permission)) {
    return (
      <div className="card mx-auto mt-10 max-w-md text-center">
        <p className="card-title">No access</p>
        <p className="card-sub mt-1">Your staff role doesn't include “{permission}”. Ask an owner to grant it.</p>
      </div>
    );
  }
  return <>{children}</>;
}
