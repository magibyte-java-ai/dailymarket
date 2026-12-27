import { describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router";
import { I18nProvider } from "@/i18n";
import { ApiError } from "@/api/errors";
import { CouponForm } from "./CouponForm";

function setup(onSave = vi.fn().mockResolvedValue(undefined)) {
  const user = userEvent.setup();
  render(
    <QueryClientProvider client={new QueryClient()}>
      <I18nProvider>
        <MemoryRouter>
          <CouponForm onSave={onSave} />
        </MemoryRouter>
      </I18nProvider>
    </QueryClientProvider>,
  );
  return { user, onSave };
}

describe("CouponForm", () => {
  it("shows validation errors and doesn't save", async () => {
    const { user, onSave } = setup();
    await user.type(screen.getByLabelText(/Coupon code/), "AB");
    await user.clear(screen.getByLabelText(/Percentage/));
    await user.type(screen.getByLabelText(/Percentage/), "95");
    await user.click(screen.getByRole("button", { name: "Create coupon" }));
    expect(await screen.findByText("4–15 letters or numbers, no spaces.")).toBeInTheDocument();
    expect(screen.getByText("Title is required.")).toBeInTheDocument();
    expect(screen.getByText("Percentage must be a whole number from 1 to 90.")).toBeInTheDocument();
    expect(onSave).not.toHaveBeenCalled();
  });

  it("limits uses per customer to 1–99", async () => {
    const { user, onSave } = setup();
    await user.clear(screen.getByLabelText(/Uses per customer/));
    await user.type(screen.getByLabelText(/Uses per customer/), "100");
    await user.click(screen.getByRole("button", { name: "Create coupon" }));
    expect(await screen.findByText("Uses per customer must be 1–99.")).toBeInTheDocument();
    expect(onSave).not.toHaveBeenCalled();
  });

  it("checks a fixed amount against the minimum spend", async () => {
    const { user } = setup();
    await user.selectOptions(screen.getByLabelText(/Discount type/), "fixed");
    await user.clear(screen.getByLabelText(/Amount \(RM\)/));
    await user.type(screen.getByLabelText(/Amount \(RM\)/), "50");
    await user.clear(screen.getByLabelText(/Minimum spend/));
    await user.type(screen.getByLabelText(/Minimum spend/), "40");
    await user.click(screen.getByRole("button", { name: "Create coupon" }));
    expect(await screen.findByText("Amount off should be less than the minimum spend.")).toBeInTheDocument();
  });

  it("saves a valid coupon with an upper-case code and shows a CODE_TAKEN error on the code", async () => {
    const onSave = vi.fn().mockRejectedValueOnce(new ApiError({ status: 409, code: "CONFLICT", reason: "CODE_TAKEN", message: "RAYA20 already exists." })).mockResolvedValue(undefined);
    const { user } = setup(onSave);
    await user.type(screen.getByLabelText(/Coupon code/), "raya20");
    await user.type(screen.getByLabelText(/Title shown/), "20% Off. Raya Feast!");
    await user.type(screen.getByLabelText(/^Description/), "20% off orders over RM80");
    expect(screen.getByText("RAYA20")).toBeInTheDocument(); // live preview
    await user.click(screen.getByRole("button", { name: "Create coupon" }));
    await waitFor(() => expect(onSave).toHaveBeenCalledTimes(1));
    expect(onSave.mock.calls[0][0]).toBe("RAYA20");
    expect(onSave.mock.calls[0][1]).toMatchObject({ type: "percent", value: 10, min: 0, maxUses: 1, isNew: true });
    expect(await screen.findByText("RAYA20 already exists.")).toBeInTheDocument();
  });
});
