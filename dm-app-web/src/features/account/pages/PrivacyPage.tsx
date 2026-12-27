import { Navigate } from "react-router";

/**
 * /account/privacy: in the prototype, privacy (marketing consent, download my data, delete my account) is part of
 * My Details, and saved cards are under Payment Method. Old links land there.
 */
export default function PrivacyPage() {
  return <Navigate to="/account/profile" replace />;
}
