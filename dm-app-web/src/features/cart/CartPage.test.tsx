import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter, Route, Routes, useLocation } from "react-router";
import type { Cart } from "@/api/types";
import { I18nProvider } from "@/i18n";

const select = vi.fn();
const update = vi.fn();
const remove = vi.fn();
const mutation = (fn = vi.fn()) => ({ mutate: fn, isPending: false, variables: undefined });

vi.mock("./api", () => ({
  useUpdateCartLine: () => mutation(update),
  useRemoveCartLine: () => mutation(remove),
  useSelectCartLines: () => mutation(select),
  useClearCart: () => mutation(),
  useSetLineSubstitution: () => mutation(),
  useSetSubstitutionDefault: () => mutation(),
  useApplyPromo: () => mutation(),
  useRemovePromo: () => mutation(),
  useAddToCart: () => mutation(),
  usePromos: () => ({ data: [], isLoading: false, isError: false }),
  useCart: () => ({ data: undefined }),
}));
vi.mock("@/features/catalog/api", () => ({ useProducts: () => ({ data: { items: [] } }) }));
vi.mock("@/auth/AuthProvider", () => ({ useAuth: () => ({ isLoggedIn: false, isAdmin: false }) }));

const { CartBody } = await import("./pages/CartPage");

const cart = (over: Partial<Cart> = {}): Cart => ({
  id: "g-1",
  coupon: "SAVE10",
  substitutionDefault: "similar",
  warnings: [],
  lines: [
    {
      key: "grouper|500g|Fillet|", productId: "grouper", variantId: "500g", cut: "Fillet", addons: [], qty: 2, selected: true,
      unitPrice: 45, optionsExtra: 6, lineTotal: 90, soldByWeight: true, estGrams: 1000, substitution: "similar", stock: 12,
      options: [{ label: "Fillet", group: "Cutting Type", price: 6 }],
      product: { id: "grouper", name: "Wild Grouper | Kerapu Liar", image: null, emoji: "🐟", variantLabel: "500 g", maxQty: 10, canEdit: true },
    },
    {
      key: "rendang|1||", productId: "rendang", variantId: "1", cut: null, addons: [], qty: 1, selected: false,
      unitPrice: 20, optionsExtra: 0, lineTotal: 20, substitution: "call", stock: 5,
      product: { id: "rendang", name: "Beef Rendang", image: null, variantLabel: "500 g", maxQty: 5 },
    },
  ],
  totals: {
    itemCount: 2, subtotal: 90, discount: 9, promotions: [{ id: "p", name: "Flash sale", amount: 4.5 }], promoTotal: 4.5,
    shipping: 8, shippingSaved: 0, sst: 1, taxRate: 0.05, pointsUsed: 0, pointsAmount: 0, walletAmount: 0, total: 85.5,
    weightHold: 9, pointsToEarn: 85, freeOver: 120, amountToFreeShipping: 39,
  },
  ...over,
});

function Where() {
  const l = useLocation();
  return <p data-testid="where">{l.pathname + l.search}</p>;
}

function renderCart(c: Cart) {
  const qc = new QueryClient();
  return render(
    <QueryClientProvider client={qc}>
      <I18nProvider>
        <MemoryRouter initialEntries={["/cart"]}>
          <Routes>
            <Route path="/cart" element={<CartBody cart={c} />} />
            <Route path="*" element={<Where />} />
          </Routes>
        </MemoryRouter>
      </I18nProvider>
    </QueryClientProvider>,
  );
}

describe("CartBody (prototype cart page)", () => {
  beforeEach(() => {
    select.mockClear();
    update.mockClear();
    remove.mockClear();
  });

  it("shows lines with options, the summary and free-delivery progress", () => {
    renderCart(cart());
    expect(screen.getByText("Wild Grouper")).toBeInTheDocument();
    expect(screen.getByText("Cutting Type:")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Edit Wild Grouper options" })).toHaveAttribute("href", "/product/grouper?edit=grouper%7C500g%7CFillet%7C&from=cart");
    expect(screen.getByText("RM39.00 more to Free Delivery!")).toBeInTheDocument();
    const summary = screen.getByRole("complementary", { name: "Order Summary" });
    expect(within(summary).getByText("RM90.00")).toBeInTheDocument();
    expect(within(summary).getByText(/Flash sale/)).toBeInTheDocument();
    expect(within(summary).getByText("Calculated at checkout")).toBeInTheDocument();
    expect(screen.getByText(/Some items are sold by weight/)).toBeInTheDocument();
    // Checkout shows the items amount: subtotal − coupon discount
    expect(screen.getByRole("button", { name: /Checkout/ })).toHaveTextContent("RM81.00");
  });

  it("ticks lines and changes quantities through the cart mutations; at 1 the bin removes", async () => {
    const user = userEvent.setup();
    const c = cart();
    c.lines[0].qty = 1;
    renderCart(c);
    await user.click(screen.getByRole("checkbox", { name: "Include Beef Rendang in checkout" }));
    expect(select).toHaveBeenCalledWith({ keys: ["rendang|1||"], selected: true });
    const grouper = screen.getByRole("group", { name: /Quantity for Wild Grouper/ });
    await user.click(within(grouper).getByRole("button", { name: "Increase" }));
    expect(update).toHaveBeenCalledWith({ key: "grouper|500g|Fillet|", qty: 2 });
    await user.click(within(grouper).getByRole("button", { name: "Remove" }));
    expect(remove).toHaveBeenCalled();
  });

  it("sends guests to log in (or check out as a guest) from Checkout", async () => {
    const user = userEvent.setup();
    renderCart(cart());
    await user.click(screen.getByRole("button", { name: /Checkout/ }));
    expect(screen.getByTestId("where")).toHaveTextContent("/login?next=%2Fcheckout");
  });

  it("disables checkout when nothing is ticked and shows dependency warnings", () => {
    const c = cart({ warnings: ["Promotions are temporarily unavailable."] });
    c.lines = c.lines.map((l) => ({ ...l, selected: false }));
    c.totals = { ...c.totals!, itemCount: 0, subtotal: 0, discount: 0 };
    renderCart(c);
    expect(screen.getByRole("button", { name: /Checkout/ })).toBeDisabled();
    expect(screen.getByRole("alert")).toHaveTextContent("Promotions are temporarily unavailable.");
  });

  it("explains when totals are unavailable", () => {
    renderCart(cart({ totals: null }));
    expect(screen.getByText(/Totals are unavailable right now/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Checkout/ })).toBeDisabled();
  });
});
