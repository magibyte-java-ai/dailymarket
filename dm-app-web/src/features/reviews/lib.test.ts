import { describe, expect, it } from "vitest";
import { filterAndSortReviews, reviewerName, starShare, summarizeReviews } from "./lib";

const r = (id: string, rating: number, helpful: number, date: string, photos: string[] = []) => ({ id, rating, helpful, date, photos });
const list = [
  r("a", 5, 1, "2026-11-01T10:00:00+08:00"),
  r("b", 4, 9, "2026-11-10T10:00:00+08:00", ["x.jpg"]),
  r("c", 5, 3, "2026-10-01T10:00:00+08:00"),
  r("d", 2, 0, "2026-11-20T10:00:00+08:00", ["y.jpg"]),
];

describe("summarizeReviews", () => {
  it("computes average (1 decimal), count, distribution and photo count", () => {
    const s = summarizeReviews(list);
    expect(s).toEqual({ average: 4, count: 4, distribution: { "1": 0, "2": 1, "3": 0, "4": 1, "5": 2 }, withPhotos: 2 });
  });
  it("rounds the average to one decimal", () => {
    expect(summarizeReviews([{ rating: 5, photos: [] }, { rating: 4, photos: [] }, { rating: 4, photos: [] }]).average).toBe(4.3);
  });
  it("handles no reviews", () => {
    const s = summarizeReviews([]);
    expect(s.average).toBe(0);
    expect(s.count).toBe(0);
    expect(starShare(s, 5)).toBe(0);
  });
  it("gives bar percentages", () => {
    const s = summarizeReviews(list);
    expect(starShare(s, 5)).toBe(50);
    expect(starShare(s, 4)).toBe(25);
  });
});

describe("filterAndSortReviews", () => {
  const ids = (xs: { id: string }[]) => xs.map((x) => x.id);
  it("sorts most recent first by default", () => {
    expect(ids(filterAndSortReviews(list))).toEqual(["d", "b", "a", "c"]);
  });
  it("sorts by helpful, high and low (ties: newest first)", () => {
    expect(ids(filterAndSortReviews(list, { sort: "helpful" }))).toEqual(["b", "c", "a", "d"]);
    expect(ids(filterAndSortReviews(list, { sort: "high" }))).toEqual(["a", "c", "b", "d"]);
    expect(ids(filterAndSortReviews(list, { sort: "low" }))).toEqual(["d", "b", "a", "c"]);
  });
  it("filters by stars and photos", () => {
    expect(ids(filterAndSortReviews(list, { stars: 5 }))).toEqual(["a", "c"]);
    expect(ids(filterAndSortReviews(list, { photos: true }))).toEqual(["d", "b"]);
    expect(filterAndSortReviews(list, { stars: 3 })).toEqual([]);
  });
});

describe("reviewerName", () => {
  it("shortens the surname", () => {
    expect(reviewerName("John Daily")).toBe("John D.");
    expect(reviewerName("Aina")).toBe("Aina");
    expect(reviewerName("  Mei Ling Tan ")).toBe("Mei L.");
  });
});
