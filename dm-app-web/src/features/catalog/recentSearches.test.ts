import { describe, expect, it } from "vitest";
import { withRecent } from "./recentSearches";

describe("withRecent", () => {
  it("puts the newest first, de-duplicates case-insensitively and keeps 5", () => {
    let list: string[] = [];
    for (const q of ["Salmon", "prawns", "Chicken", "SALMON", "grouper", "crab", "spinach"]) list = withRecent(list, q);
    expect(list).toEqual(["spinach", "crab", "grouper", "SALMON", "Chicken"]);
  });
  it("ignores blank searches", () => {
    expect(withRecent(["a"], "   ")).toEqual(["a"]);
  });
});
