import { describe, expect, it } from "vitest";
import { findOverlaps, formatRanges, overlapMessage, parseRanges, rangesOverlap } from "./zones";

describe("parseRanges", () => {
  it("reads ranges, single postcodes and en dashes", () => {
    expect(parseRanges("50000-50999, 55000–55999; 47301")).toEqual({ ranges: [[50000, 50999], [55000, 55999], [47301, 47301]] });
  });
  it("rejects bad input", () => {
    expect(parseRanges("").error).toMatch(/at least one/);
    expect(parseRanges("5000-5099").error).toMatch(/isn't a postcode/);
    expect(parseRanges("50999-50000").error).toMatch(/not be lower/);
  });
  it("formats back", () => {
    expect(formatRanges([[50000, 50999], [47301, 47301], [1000, 1999]])).toBe("50000-50999, 47301, 01000-01999");
  });
});

describe("overlaps", () => {
  it("detects touching and nested ranges, not adjacent ones", () => {
    expect(rangesOverlap([50000, 50999], [50999, 51500])).toBe(true);
    expect(rangesOverlap([50000, 50999], [50100, 50200])).toBe(true);
    expect(rangesOverlap([50000, 50999], [51000, 51999])).toBe(false);
  });

  it("finds overlaps across zones and inside one zone", () => {
    const zones = [
      { id: "A", ranges: [[50000, 50999], [55000, 55999]] as [number, number][] },
      { id: "B", ranges: [[51000, 54999], [55500, 56000]] as [number, number][] },
      { id: "C", ranges: [[46000, 46999], [46500, 46600]] as [number, number][] },
    ];
    const o = findOverlaps(zones);
    expect(o).toEqual([
      { a: "A", b: "B", from: 55500, to: 55999 },
      { a: "C", b: "C", from: 46500, to: 46600 },
    ]);
    expect(overlapMessage(o[0])).toBe("Zones A and B both cover 55500–55999.");
    expect(overlapMessage(o[1])).toBe("Zone C lists postcodes 46500–46600 twice.");
  });

  it("is empty for the seed's zones layout", () => {
    expect(findOverlaps([
      { id: "A", ranges: [[50000, 50999], [55000, 55999], [59000, 59999]] },
      { id: "B", ranges: [[51000, 54999], [56000, 58999], [60000, 60999]] },
      { id: "C", ranges: [[46000, 47999]] },
      { id: "D", ranges: [[40000, 45999], [48000, 48999], [62000, 63999], [68000, 68999]] },
    ])).toEqual([]);
  });
});
