import { Navigate, useSearchParams } from "react-router";

/**
 * /deals : the prototype has no separate deals page; "Deals" is the Weekly Deals tab of the shop listing
 * (#/shop?cat=deals). Old links keep working by landing there (with their ?sort=).
 */
export default function DealsPage() {
  const [params] = useSearchParams();
  const next = new URLSearchParams({ cat: "deals" });
  const sort = params.get("sort");
  if (sort) next.set("sort", sort);
  return <Navigate to={`/shop?${next}`} replace />;
}
