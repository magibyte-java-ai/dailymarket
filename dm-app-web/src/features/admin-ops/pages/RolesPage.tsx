import { Navigate } from "react-router";

/** Roles & permissions live on the prototype's "Staff & audit log" page. */
export default function RolesPage() {
  return <Navigate to="/admin/staff" replace />;
}
