import { describe, expect, it, vi } from "vitest";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router";
import { I18nProvider } from "@/i18n";
import { OrdersTable } from "./OrdersTable";
import type { AdminOrderRow } from "../types";

const row = (id: string, patch: Partial<AdminOrderRow> = {}): AdminOrderRow => ({
  id, createdAt: "2026-11-28T02:00:00Z", status: "ordered", payment: { status: "paid" }, paymentMethod: "fpx", itemCount: 2, total: 88.5,
  customer: "Nur Aina", phone: "0123456789", method: "standard", zoneId: "A", deliveryDate: null, slot: null, hoursInStage: 3, lagging: true, ...patch,
});

function setup(props: Partial<Parameters<typeof OrdersTable>[0]> = {}) {
  const onPageChange = vi.fn();
  const onMove = vi.fn();
  render(
    <QueryClientProvider client={new QueryClient()}>
      <I18nProvider>
        <MemoryRouter>
          <OrdersTable rows={[row("DM-1"), row("DM-2", { status: "delivered", lagging: false, hoursInStage: 50 })]} meta={{ page: 1, pageSize: 2, total: 5 }}
            onPageChange={onPageChange} onMove={onMove} {...props} />
        </MemoryRouter>
      </I18nProvider>
    </QueryClientProvider>,
  );
  return { onPageChange, onMove };
}

describe("OrdersTable", () => {
  it("has the prototype's columns in order", () => {
    setup();
    expect(screen.getAllByRole("columnheader").map((th) => th.textContent)).toEqual(["Order", "Customer", "Total", "Stage", "In stage", "Action"]);
  });

  it("shows the stage, the zone line and the time in stage (also for closed orders)", () => {
    setup();
    expect(screen.getAllByText("Ordered").length).toBeGreaterThan(0);
    expect(screen.getAllByText("Zone A").length).toBe(2);
    expect(screen.getByText("2 d")).toBeInTheDocument();
  });

  it("pages forward and shows the range", async () => {
    const { onPageChange } = setup();
    expect(screen.getByText("1–2 of 5")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Next page" }));
    expect(onPageChange).toHaveBeenCalledWith(2);
  });

  it("offers only allowed moves per row, marks closed orders and flags lagging", async () => {
    const { onMove } = setup();
    const select = screen.getByRole("combobox", { name: "Move DM-1 to" });
    expect([...select.querySelectorAll("option")].map((o) => o.value)).toEqual(["", "confirmed", "canceled"]);
    expect(screen.queryByRole("combobox", { name: "Move DM-2 to" })).toBeNull();
    expect(screen.getByText("Closed")).toBeInTheDocument();
    expect(screen.getByLabelText("Lagging")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "DM-1" }).closest("tr")).toHaveClass("bg-rose-50");
    await userEvent.selectOptions(select, "confirmed");
    expect(onMove).toHaveBeenCalledWith("DM-1", "confirmed");
  });
});
