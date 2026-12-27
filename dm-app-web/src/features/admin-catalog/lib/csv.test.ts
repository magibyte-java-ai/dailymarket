import { describe, expect, it } from "vitest";
import type { Category, OptionGroup } from "@/api/types";
import { analyseCsv, CSV_COLUMNS, CSV_SAMPLE, CSV_TEMPLATE, parseCsv, stringifyCsv } from "./csv";

const categories: Category[] = [
  { id: "fish", label: "Fish", subcategories: [{ id: "whole-fish", label: "Whole fish" }] },
  { id: "chicken", label: "Chicken", subcategories: [{ id: "wings-parts", label: "Wings & parts" }] },
  { id: "shellfish", label: "Shellfish", subcategories: [{ id: "crabs", label: "Crabs" }] },
];
const optionLibrary: OptionGroup[] = [
  { id: "cutting", label: "Cutting Type", type: "single", choices: [{ label: "Whole Fish", price: 2 }, { label: "Fillet", price: 6 }, { label: "Cutlet", price: 6 }, { label: "Slice", price: 0 }] },
  { id: "packaging", label: "Packaging Type", type: "multi", choices: [{ label: "Vacuum Pack", price: 0 }] },
  { id: "sauces", label: "Sauces", type: "multi", choices: [{ label: "Chilli Sauce", price: 0 }] },
];
const ctx = (exists: string[] = [], updateExisting = true) => ({ categories, optionLibrary, exists: (id: string) => exists.includes(id), updateExisting });

describe("parseCsv", () => {
  it("handles quotes, escaped quotes, commas and new lines inside quotes, CRLF and a BOM", () => {
    const rows = parseCsv('﻿a,b,c\r\n"x, y","say ""hi""","line1\nline2"\r\n\r\n1,2,3');
    expect(rows).toEqual([["a", "b", "c"], ["x, y", 'say "hi"', "line1\nline2"], ["1", "2", "3"]]);
  });

  it("round-trips through stringifyCsv", () => {
    const rows = [["name", "note"], ["Crab, flower", 'He said "fresh"']];
    expect(parseCsv(stringifyCsv(rows))).toEqual(rows);
  });
});

describe("analyseCsv", () => {
  it("accepts the sample's good rows: weighed (price point + options) and fixed sizes, translations, options", () => {
    const res = analyseCsv(CSV_SAMPLE, ctx());
    expect(res.fatal).toBeUndefined();
    const [pomfret, crab, eggs] = res.rows.map((r) => r.product!);
    expect(pomfret.id).toBe("pomfret");
    expect(pomfret.weighed).toBe(true);
    expect(pomfret.maxOptions).toBe(12);
    expect(pomfret.variants).toEqual([expect.objectContaining({ id: "400g", label: "400 g", grams: 400, price: 22.8, stock: 15 })]);
    expect(pomfret.i18n.zh?.name).toBe("新鲜鲳鱼");
    expect(pomfret.optionGroups.map((g) => g.id)).toEqual(["cutting", "packaging", "sauces"]);
    expect(pomfret.compareAt).toBe(26.5);
    expect(pomfret.isNew).toBe(true);
    expect(crab.isNew).toBe(false);
    expect(eggs.weighed).toBe(false);
    expect(eggs.variants).toEqual([expect.objectContaining({ label: "10 pcs", price: 8.5, stock: 40, grams: null })]);
  });

  it("the template is the header and the first two sample rows", () => {
    expect(CSV_TEMPLATE.split("\n")).toHaveLength(3);
    expect(analyseCsv(CSV_TEMPLATE, ctx()).rows.map((r) => r.errors)).toEqual([[], []]);
  });

  it("reports per-line errors with the CSV line number", () => {
    const res = analyseCsv(CSV_SAMPLE, ctx());
    const broken = res.rows.find((r) => r.id === "broken-row")!;
    expect(broken.line).toBe(5);
    expect(broken.product).toBeNull();
    // like the prototype, an unknown category stops the row's other checks
    expect(broken.errors).toEqual([expect.stringMatching(/Unknown category “meat”/)]);
    expect(res.rows.filter((r) => r.product)).toHaveLength(3);
  });

  it("reports the weight checks once the category is known", () => {
    const res = analyseCsv("name,category,subcategory,price,stock,unit,base_weight_g,options\nOdd fish,fish,whole-fish,0,-2,weight,30,25", ctx());
    expect(res.rows[0].errors).toEqual(["Starting weight must be 50–10,000 g in 50 g steps.", "Price must be more than 0.", "Stock must be a whole number (0 or more).", "Options must be 1–20."]);
  });

  it("flags duplicates and existing ids unless updating", () => {
    const csv = `${CSV_TEMPLATE}\n${CSV_TEMPLATE.split("\n")[1]}`;
    const res = analyseCsv(csv, ctx(["flower-crab"], false));
    expect(res.rows[2].errors).toContain("Duplicate ID “pomfret” in this file.");
    expect(res.rows[1].errors[0]).toMatch(/already exists/);
    expect(analyseCsv(CSV_TEMPLATE, ctx(["flower-crab"], true)).rows[1]).toMatchObject({ action: "update", errors: [] });
  });

  it("rejects files without the required columns or rows", () => {
    expect(analyseCsv("", ctx()).fatal).toBe("The file is empty.");
    expect(analyseCsv("name,category\nx,fish", ctx()).fatal).toMatch(/Missing required columns: price, stock/);
    expect(analyseCsv(CSV_COLUMNS.join(","), ctx()).rows).toEqual([]);
  });

  it("skips unknown options and flags a missing subcategory", () => {
    const res = analyseCsv("name,category,subcategory,price,stock,unit,size_label,cuts\nTest fish,fish,whole-fish,10,5,fixed,1 pack,Butterfly;Fillet Cut", ctx());
    expect(res.rows[0].errors).toEqual([]);
    expect(res.rows[0].product!.optionGroups).toEqual([{ id: "cutting", label: "Cutting Type", type: "single", choices: [{ label: "Fillet", price: 6 }] }]);
    const res2 = analyseCsv("name,category,price,stock,unit,size_label\nTest fish,fish,10,5,fixed,1 pack", ctx());
    expect(res2.rows[0].errors).toEqual(["Choose a subcategory."]);
  });
});
