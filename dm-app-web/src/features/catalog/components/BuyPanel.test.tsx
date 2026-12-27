import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router";
import { AuthProvider } from "@/auth/AuthProvider";
import { I18nProvider } from "@/i18n";
import type { ProductDetail } from "../types";
import { BuyPanel } from "./BuyPanel";

const mutate = vi.fn();
const update = vi.fn();
let cartLines: unknown[] = [];
vi.mock("@/features/cart/api", () => ({
  useAddToCart: () => ({ mutate, isPending: false }),
  useUpdateCartLine: () => ({ mutate: update, isPending: false }),
  useCart: () => ({ data: { lines: cartLines } }),
}));
vi.mock("@/features/wishlist/components/WishlistButton", () => ({ WishlistButton: () => null }));
vi.mock("../api", () => ({
  useAutoPromotions: () => ({ data: [] }),
  useStockAlert: () => ({ mutate: vi.fn(), isPending: false }),
}));

const grouper: ProductDetail = {
  id: "wild-grouper",
  name: "Wild Grouper",
  category: "fish",
  price: 39,
  compareAt: 44,
  inStock: true,
  images: [],
  rating: 4.5,
  reviewCount: 2,
  variants: [
    { id: "500g", label: "500 g", grams: 500, price: 39, stock: 12 },
    { id: "1kg", label: "1 kg", grams: 1000, price: 74, stock: 6 },
    { id: "2kg", label: "2 kg", grams: 2000, price: 140, stock: 0 },
  ],
  optionGroups: [
    { id: "cutting", label: "Cutting Type", type: "single", choices: [{ label: "Whole Fish", price: 2 }, { label: "Fillet", price: 6 }, { label: "Slice", price: 0 }] },
    { id: "packaging", label: "Packaging Type", type: "multi", choices: [{ label: "Vacuum Pack", price: 0 }] },
    { id: "sauces", label: "Sauces", type: "multi", choices: [{ label: "Chilli Sauce", price: 1.5 }] },
  ],
};

function renderPanel(product = grouper, url = "/product/wild-grouper") {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={qc}>
      <I18nProvider>
        <AuthProvider>
          <MemoryRouter initialEntries={[url]}>
            <BuyPanel product={product} />
          </MemoryRouter>
        </AuthProvider>
      </I18nProvider>
    </QueryClientProvider>,
  );
}

describe("BuyPanel price calculation", () => {
  beforeEach(() => {
    mutate.mockReset();
    update.mockReset();
    cartLines = [];
  });

  it("starts on the first size and cut, with the price per 100 g", () => {
    renderPanel();
    expect(screen.getByTestId("variant-price")).toHaveTextContent("RM39.00");
    expect(screen.getByTestId("per100")).toHaveTextContent("RM7.80 / 100g");
    expect(screen.getByRole("radio", { name: /^Whole Fish/ })).toHaveAttribute("aria-checked", "true");
    // 39 + Whole Fish 2
    expect(screen.getByTestId("unit-price")).toHaveTextContent("RM41.00");
  });

  it("updates the unit and total price as size, options and quantity change, then adds that to the cart", async () => {
    const user = userEvent.setup();
    renderPanel();

    await user.click(screen.getByRole("radio", { name: /^Fillet/ }));
    expect(screen.getByTestId("unit-price")).toHaveTextContent("RM45.00");

    const sizes = screen.getByRole("radiogroup", { name: "Select Size" });
    await user.click(within(sizes).getByRole("radio", { name: /^1kg/ }));
    expect(screen.getByTestId("variant-price")).toHaveTextContent("RM74.00");
    // like the prototype, the per-100 g reference price is the first size's
    expect(screen.getByTestId("per100")).toHaveTextContent("RM7.80 / 100g");
    expect(screen.getByTestId("unit-price")).toHaveTextContent("RM80.00");

    await user.click(screen.getByRole("checkbox", { name: /^Chilli Sauce/ }));
    expect(screen.getByTestId("unit-price")).toHaveTextContent("RM81.50");

    await user.click(screen.getByRole("button", { name: "Increase quantity" }));
    expect(screen.getByTestId("qty")).toHaveTextContent("2");
    expect(screen.getByTestId("total-price")).toHaveTextContent("RM163.00");

    await user.click(screen.getByRole("button", { name: /Add to cart/ }));
    expect(mutate).toHaveBeenCalledWith(
      { productId: "wild-grouper", variantId: "1kg", qty: 2, cut: "Fillet", addons: ["Chilli Sauce"] },
      expect.anything(),
    );
  });

  it("won't pick a size that is out of stock", async () => {
    const user = userEvent.setup();
    renderPanel();
    const sizes = screen.getByRole("radiogroup", { name: "Select Size" });
    await user.click(within(sizes).getByRole("radio", { name: /^2kg/ }));
    expect(within(sizes).getByRole("radio", { name: /^500g/ })).toHaveAttribute("aria-checked", "true");
    expect(screen.getByTestId("variant-price")).toHaveTextContent("RM39.00");
  });

  it("caps the quantity at the stock of the size", async () => {
    const user = userEvent.setup();
    renderPanel();
    await user.click(within(screen.getByRole("radiogroup", { name: "Select Size" })).getByRole("radio", { name: /^1kg/ }));
    const plus = screen.getByRole("button", { name: "Increase quantity" });
    for (let i = 0; i < 8; i++) await user.click(plus);
    expect(screen.getByTestId("qty")).toHaveTextContent("6");
    expect(plus).toBeDisabled();
  });

  it("shows Notify me when nothing is in stock, and won't add it", async () => {
    const user = userEvent.setup();
    renderPanel({ ...grouper, inStock: false, variants: grouper.variants.map((v) => ({ ...v, stock: 0 })) });
    expect(screen.getByRole("button", { name: /Notify me when available/ })).toBeInTheDocument();
    const add = screen.getByRole("button", { name: "Add to cart" });
    expect(add).toHaveAttribute("aria-disabled", "true");
    await user.click(add);
    expect(mutate).not.toHaveBeenCalled();
  });

  it("edits a cart line with ?edit= and saves it with Update cart", async () => {
    const user = userEvent.setup();
    cartLines = [{ key: "L1", productId: "wild-grouper", variantId: "1kg", cut: "Fillet", addons: ["Chilli Sauce"], qty: 2 }];
    renderPanel(grouper, "/product/wild-grouper?edit=L1&from=checkout");
    expect(screen.getByText(/Editing an item in your cart/)).toBeInTheDocument();
    expect(screen.getByRole("radio", { name: /^Fillet/ })).toHaveAttribute("aria-checked", "true");
    expect(screen.getByTestId("qty")).toHaveTextContent("2");
    await user.click(screen.getByRole("radio", { name: /^Slice/ }));
    await user.click(screen.getByRole("button", { name: "Update cart" }));
    expect(update).toHaveBeenCalledWith({ key: "L1", variantId: "1kg", cut: "Slice", addons: ["Chilli Sauce"], qty: 2 }, expect.anything());
  });
});
