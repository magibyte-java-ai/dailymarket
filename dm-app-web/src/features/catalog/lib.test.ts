import { describe, expect, it } from "vitest";
import type { OptionGroup, Product } from "@/api/types";
import {
  compactSize, discountPct, initialSelection, isPicked, matchesQuery, maxQty, optionsExtra, pickOption, pricePer100g, promoBadgeText, promotionFor, selectionPrice, sortProducts, wasPrice,
} from "./lib";
import type { AutoPromotion } from "./types";

const cutting: OptionGroup = { id: "cutting", label: "Cutting Type", type: "single", choices: [{ label: "Whole Fish", price: 2 }, { label: "Fillet", price: 6 }, { label: "Slice", price: 0 }] };
const sauce: OptionGroup = { id: "sauce-base", label: "Sauce", type: "single", choices: [{ label: "Soy", price: 0 }, { label: "Curry", price: 1 }] };
const extras: OptionGroup = { id: "packaging", label: "Packaging Type", type: "multi", choices: [{ label: "Vacuum Pack", price: 0.5 }, { label: "Ice Box", price: 3 }] };

const product: Pick<Product, "variants" | "optionGroups" | "compareAt"> = {
  compareAt: 44,
  variants: [
    { id: "500g", label: "500 g", grams: 500, price: 39, stock: 0 },
    { id: "1kg", label: "1 kg", grams: 1000, price: 74, stock: 6 },
  ],
  optionGroups: [cutting, sauce, extras],
};

describe("sortProducts", () => {
  const list = [
    { id: "a", price: 10, compareAt: null, isNew: false, reviewCount: 5 },
    { id: "b", price: 30, compareAt: 40, isNew: true, reviewCount: 50 },
    { id: "c", price: 20, compareAt: 40, isNew: false, reviewCount: 5 },
  ];
  const ids = (xs: { id: string }[]) => xs.map((x) => x.id);

  it("sorts by best match (review count), keeping catalogue order on ties", () => {
    expect(ids(sortProducts(list, "best"))).toEqual(["b", "a", "c"]);
  });
  it("sorts by discount, newest, and price both ways", () => {
    expect(ids(sortProducts(list, "discount"))).toEqual(["c", "b", "a"]);
    expect(ids(sortProducts(list, "latest"))).toEqual(["b", "a", "c"]);
    expect(ids(sortProducts(list, "price-asc"))).toEqual(["a", "c", "b"]);
    expect(ids(sortProducts(list, "price-desc"))).toEqual(["b", "c", "a"]);
  });
  it("does not mutate the input", () => {
    sortProducts(list, "price-desc");
    expect(ids(list)).toEqual(["a", "b", "c"]);
  });
});

describe("prices", () => {
  it("computes discount percentages", () => {
    expect(discountPct(39, 44)).toBe(11);
    expect(discountPct(39, null)).toBe(0);
    expect(discountPct(50, 40)).toBe(0);
  });
  it("computes the price per 100 g for weighed sizes only", () => {
    expect(pricePer100g(39, 500)).toBe(7.8);
    expect(pricePer100g(5.99, 300)).toBe(2);
    expect(pricePer100g(12, undefined)).toBeNull();
  });
  it("scales the was-price from the first size", () => {
    expect(wasPrice(product, product.variants[1])).toBe(83.49);
    expect(wasPrice({ ...product, compareAt: null }, product.variants[1])).toBeNull();
  });
  it("formats compact sizes and caps quantity by stock", () => {
    expect(compactSize("500 g")).toBe("500g");
    expect(compactSize("1 kg")).toBe("1kg");
    expect(maxQty({ id: "x", label: "x", price: 1, stock: 3 })).toBe(3);
    expect(maxQty({ id: "x", label: "x", price: 1, stock: 99 })).toBe(10);
  });
});

describe("options", () => {
  it("starts on the first size in stock, the first cut and the first choice of other single groups", () => {
    expect(initialSelection(product)).toEqual({ variantId: "1kg", cut: "Whole Fish", addons: ["Soy"], qty: 1 });
  });

  it("adds cut and add-on prices", () => {
    expect(optionsExtra(product.optionGroups, "Fillet", ["Curry", "Ice Box"])).toBe(10);
    expect(optionsExtra(product.optionGroups, "", [])).toBe(0);
    expect(optionsExtra(product.optionGroups, "Unknown", ["Nope"])).toBe(0);
  });

  it("replaces single choices and toggles multi choices", () => {
    let s = initialSelection(product);
    s = pickOption(s, cutting, "Fillet");
    s = pickOption(s, sauce, "Curry");
    s = pickOption(s, extras, "Vacuum Pack");
    expect(s).toMatchObject({ cut: "Fillet", addons: ["Curry", "Vacuum Pack"] });
    expect(isPicked(s, sauce, "Soy")).toBe(false);
    s = pickOption(s, extras, "Vacuum Pack");
    expect(s.addons).toEqual(["Curry"]);
  });

  it("prices a selection per item and for the quantity", () => {
    const s = { variantId: "1kg", cut: "Fillet", addons: ["Curry", "Vacuum Pack"], qty: 3 };
    const r = selectionPrice(product, s);
    expect(r.extra).toBe(7.5);
    expect(r.unit).toBe(81.5);
    expect(r.total).toBe(244.5);
  });
});

describe("matchesQuery", () => {
  const hay = "Tiger Prawns | Udang Harimau 虎虾 Shellfish Prawns & shrimp Wild Caught";
  it("needs every word, with an optional plural s", () => {
    expect(matchesQuery(hay, "tiger prawn")).toBe(true);
    expect(matchesQuery(hay, "prawns tigers")).toBe(true);
    expect(matchesQuery(hay, "tiger salmon")).toBe(false);
  });
  it("matches other languages and ignores empty queries", () => {
    expect(matchesQuery(hay, "虎虾")).toBe(true);
    expect(matchesQuery(hay, "udang")).toBe(true);
    expect(matchesQuery(hay, "  ")).toBe(false);
  });
});

describe("automatic promotions", () => {
  const promos: AutoPromotion[] = [
    { id: "flash", name: "Flash", type: "percent", value: 15, categories: ["shellfish"], productIds: [], badge: "-15%" },
    { id: "kembung", name: "Buy 2 get 1", type: "bxgy", value: 0, categories: [], productIds: ["kembung"], buy: 2, get: 1 },
  ];
  it("finds the promotion by category or product", () => {
    expect(promotionFor(promos, { id: "tiger-prawns", category: "shellfish" })?.id).toBe("flash");
    expect(promotionFor(promos, { id: "kembung", category: "fish" })?.id).toBe("kembung");
    expect(promotionFor(promos, { id: "sea-bass", category: "fish" })).toBeUndefined();
  });
  it("builds badge text", () => {
    expect(promoBadgeText(promos[0])).toBe("-15% Flash");
    expect(promoBadgeText(promos[1])).toBe("Buy 2 get 1");
  });
});
