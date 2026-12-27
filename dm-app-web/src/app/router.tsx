import { createBrowserRouter, type RouteObject } from "react-router";
import { RequireAdmin, RequireCustomer } from "@/auth/guards";
import { StorefrontLayout } from "./layouts/StorefrontLayout";
import { AccountLayout } from "./layouts/AccountLayout";
import { AdminLayout } from "./layouts/AdminLayout";
import { RouteError } from "./RouteError";
import { NotFoundPage } from "./NotFoundPage";

/** Code-split page: loads features/<area>/pages/<Page>.tsx on first visit. */
const page = (loader: () => Promise<{ default: React.ComponentType }>): Pick<RouteObject, "lazy"> => ({
  lazy: async () => ({ Component: (await loader()).default }),
});

export const routes: RouteObject[] = [
  {
    // ---------------- storefront (public + shopper) ----------------
    element: <StorefrontLayout />,
    errorElement: <RouteError />,
    children: [
      { index: true, ...page(() => import("@/features/catalog/pages/HomePage")) },
      { path: "shop", ...page(() => import("@/features/catalog/pages/ShopPage")) },
      { path: "search", ...page(() => import("@/features/catalog/pages/SearchPage")) },
      { path: "product/:slug", ...page(() => import("@/features/catalog/pages/ProductPage")) },
      { path: "deals", ...page(() => import("@/features/catalog/pages/DealsPage")) },
      { path: "help", ...page(() => import("@/features/content/pages/HelpPage")) },
      { path: "pages/:slug", ...page(() => import("@/features/content/pages/CmsPage")) },
      { path: "contact", ...page(() => import("@/features/content/pages/ContactPage")) },
      { path: "wishlist", ...page(() => import("@/features/wishlist/pages/WishlistPage")) },

      { path: "cart", ...page(() => import("@/features/cart/pages/CartPage")) },
      { path: "checkout", ...page(() => import("@/features/checkout/pages/CheckoutPage")) },
      { path: "checkout/placed/:orderId", ...page(() => import("@/features/checkout/pages/OrderPlacedPage")) },
      { path: "payment/:orderId", ...page(() => import("@/features/payment/pages/PaymentRedirectPage")) },
      { path: "payment/return", ...page(() => import("@/features/payment/pages/PaymentReturnPage")) },
      { path: "track", ...page(() => import("@/features/tracking/pages/TrackOrderPage")) },
      { path: "track/:orderId", ...page(() => import("@/features/tracking/pages/TrackOrderPage")) },

      { path: "login", ...page(() => import("@/features/auth/pages/LoginPage")) },
      { path: "forgot-password", ...page(() => import("@/features/auth/pages/ForgotPasswordPage")) },
      { path: "reset-password", ...page(() => import("@/features/auth/pages/ResetPasswordPage")) },

      {
        path: "account",
        element: (
          <RequireCustomer>
            <AccountLayout />
          </RequireCustomer>
        ),
        children: [
          { index: true, ...page(() => import("@/features/account/pages/AccountHomePage")) },
          { path: "profile", ...page(() => import("@/features/account/pages/ProfilePage")) },
          { path: "addresses", ...page(() => import("@/features/account/pages/AddressesPage")) },
          { path: "orders", ...page(() => import("@/features/account/pages/OrdersPage")) },
          { path: "orders/:orderId", ...page(() => import("@/features/account/pages/OrderDetailPage")) },
          { path: "rewards", ...page(() => import("@/features/account/pages/RewardsPage")) },
          { path: "wishlist", ...page(() => import("@/features/account/pages/WishlistPage")) },
          { path: "notifications", ...page(() => import("@/features/account/pages/NotificationsPage")) },
          { path: "claims", ...page(() => import("@/features/account/pages/ClaimsPage")) },
          { path: "privacy", ...page(() => import("@/features/account/pages/PrivacyPage")) },
        ],
      },
      { path: "*", element: <NotFoundPage /> },
    ],
  },
  // the mock iPay88 payment page has no store chrome (it stands in for the bank / wallet page)
  { path: "mock-ipay88", ...page(() => import("@/features/payment/pages/MockGatewayPage")) },

  // ---------------- admin back office ----------------
  { path: "admin/login", errorElement: <RouteError />, ...page(() => import("@/features/admin-ops/pages/AdminLoginPage")) },
  {
    path: "admin",
    errorElement: <RouteError />,
    element: (
      <RequireAdmin>
        <AdminLayout />
      </RequireAdmin>
    ),
    children: [
      { index: true, ...page(() => import("@/features/admin-ops/pages/DashboardPage")) },
      { path: "orders", ...page(() => import("@/features/admin-ops/pages/OrdersAdminPage")) },
      { path: "orders/:orderId", ...page(() => import("@/features/admin-ops/pages/OrderAdminDetailPage")) },
      { path: "claims", ...page(() => import("@/features/admin-ops/pages/ClaimsAdminPage")) },
      { path: "customers", ...page(() => import("@/features/admin-ops/pages/CustomersAdminPage")) },
      { path: "customers/:customerId", ...page(() => import("@/features/admin-ops/pages/CustomerAdminDetailPage")) },
      { path: "reports", ...page(() => import("@/features/admin-ops/pages/ReportsPage")) },
      { path: "audit", ...page(() => import("@/features/admin-ops/pages/AuditLogPage")) },
      { path: "staff", ...page(() => import("@/features/admin-ops/pages/StaffPage")) },
      { path: "roles", ...page(() => import("@/features/admin-ops/pages/RolesPage")) },
      { path: "notifications", ...page(() => import("@/features/admin-ops/pages/SendNotificationPage")) },

      { path: "products", ...page(() => import("@/features/admin-catalog/pages/ProductsAdminPage")) },
      { path: "products/import", ...page(() => import("@/features/admin-catalog/pages/ProductImportPage")) },
      { path: "products/:slug", ...page(() => import("@/features/admin-catalog/pages/ProductEditPage")) },
      { path: "categories", ...page(() => import("@/features/admin-catalog/pages/CategoriesAdminPage")) },
      { path: "options", ...page(() => import("@/features/admin-catalog/pages/OptionsAdminPage")) },
      { path: "inventory", ...page(() => import("@/features/admin-catalog/pages/InventoryAdminPage")) },
      { path: "promotions", ...page(() => import("@/features/admin-catalog/pages/PromotionsAdminPage")) },
      { path: "coupons", ...page(() => import("@/features/admin-catalog/pages/CouponsAdminPage")) },
      { path: "banners", ...page(() => import("@/features/admin-catalog/pages/BannersAdminPage")) },
      { path: "content", ...page(() => import("@/features/admin-catalog/pages/ContentAdminPage")) },
      { path: "delivery", ...page(() => import("@/features/admin-catalog/pages/DeliverySettingsPage")) },
      { path: "reviews", ...page(() => import("@/features/admin-catalog/pages/ReviewsAdminPage")) },
      { path: "settings", ...page(() => import("@/features/admin-catalog/pages/SettingsPage")) },
      { path: "*", element: <NotFoundPage /> },
    ],
  },
];

export const router = createBrowserRouter(routes);
