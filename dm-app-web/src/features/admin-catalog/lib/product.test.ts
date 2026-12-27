import { describe, expect, it } from "vitest";
import { buildSizes, expandWeights, type SizeValues } from "./product";

const weight = (p: Partial<SizeValues> = {}): SizeValues => ({ mode: "weight", baseWeight: "500", basePrice: "20", options: "20", stock: "10", tiers: [], fixed: [{ label: "", price: "", stock: "" }], ...p });

describe("expandWeights (prototype data.js)", () => {
  it("expands one price point into 50 g steps priced by weight, rounded to 10 sen", () => {
    const v = expandWeights([{ g: 400, price: 22.8, stock: 15 }], 12);
    expect(v).toHaveLength(12);
    expect(v[0]).toMatchObject({ id: "400g", label: "400 g", grams: 400, price: 22.8, stock: 15 });
    expect(v[1]).toMatchObject({ label: "450 g", price: 25.7, stock: 15 });
    expect(v[11].label).toBe("950 g");
  });

  it("interpolates the per-gram rate between price points and keeps size ids", () => {
    const v = expandWeights([{ g: 500, price: 20, stock: 10 }, { g: 1000, price: 35, stock: 4 }], 20, { 750: "keep-me" });
    expect(v.find((x) => x.grams === 1000)).toMatchObject({ label: "1 kg", price: 35, stock: 4 });
    expect(v.find((x) => x.grams === 750)).toMatchObject({ id: "keep-me", price: 28.1, stock: 10 });
    expect(v.find((x) => x.grams === 1200)).toMatchObject({ price: 42, stock: 4 });
  });
});

describe("buildSizes (prototype buildProduct)", () => {
  it("returns price points for products sold by weight", () => {
    const r = buildSizes(weight({ tiers: [{ g: "1000", price: "35.5", stock: "4" }] }));
    expect(r.errors).toEqual({});
    expect(r).toMatchObject({ weighed: true, maxOptions: 20 });
    expect(r.variants.map((v) => [v.grams, v.price])).toEqual([[500, 20], [1000, 35.5]]);
  });

  it("checks weights with the prototype messages", () => {
    expect(buildSizes(weight({ baseWeight: "30", options: "25" })).errors).toMatchObject({ baseWeight: "Starting weight must be 50–10,000 g in 50 g steps.", options: "Options must be 1–20." });
    const tiers = buildSizes(weight({ options: "5", tiers: [{ g: "2000", price: "1", stock: "1" }, { g: "450", price: "1", stock: "1" }] })).errors;
    expect(tiers.tG0).toBe("Weight 2: the last option is 700 g. Increase the number of options or lower this weight.");
    expect(tiers.tG1).toBe("Weight 3: must be heavier than the starting weight (500 g).");
  });

  it("builds fixed sizes and needs different labels", () => {
    const ok = buildSizes(weight({ mode: "fixed", fixed: [{ label: "1 pack", price: "8.5", stock: "40" }, { label: "", price: "", stock: "" }] }));
    expect(ok).toMatchObject({ weighed: false, errors: {}, variants: [{ id: "1-pack", label: "1 pack", price: 8.5, stock: 40 }] });
    const dup = buildSizes(weight({ mode: "fixed", fixed: [{ label: "Small", price: "1", stock: "1" }, { label: "small", price: "2", stock: "1" }] }));
    expect(dup.errors.fLabel0).toBe("Each size needs a different label.");
    expect(buildSizes(weight({ mode: "fixed" })).errors).toMatchObject({ fLabel0: "Size 1: label is required.", fPrice0: "Size 1: price must be more than 0." });
  });
});
