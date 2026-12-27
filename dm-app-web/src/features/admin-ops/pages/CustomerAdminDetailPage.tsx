import { Navigate, useParams } from "react-router";

/** The prototype shows a customer beside the list (Admin › Customers ?c=id); old /admin/customers/:id links land there. */
export default function CustomerAdminDetailPage() {
  const { customerId = "" } = useParams();
  return <Navigate to={`/admin/customers?c=${encodeURIComponent(customerId)}`} replace />;
}
