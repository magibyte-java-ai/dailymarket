import { useNavigate } from "react-router";
import { useAuth } from "@/auth/AuthProvider";

/**
 * Cart → checkout (prototype DM.checkout.start): customers go straight to checkout; guests first see the
 * login page, which offers "Checkout as Guest".
 */
export function useStartCheckout() {
  const navigate = useNavigate();
  const { isLoggedIn } = useAuth();
  return () => navigate(isLoggedIn ? "/checkout" : `/login?next=${encodeURIComponent("/checkout")}`);
}
