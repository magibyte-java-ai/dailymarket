import { Navigate } from "react-router";

/** The audit log is a card on the prototype's "Staff & audit log" page. */
export default function AuditLogPage() {
  return <Navigate to="/admin/staff" replace />;
}
