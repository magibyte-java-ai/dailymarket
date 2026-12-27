import { describe, expect, it } from "vitest";
import { applyOrder, moveBy, moveItem, renumber } from "./reorder";

const banners = [{ id: "fresh-catch", sort: 1 }, { id: "weekly-deals", sort: 2 }, { id: "newbie10", sort: 3 }];

describe("banner reorder", () => {
  it("moves up and down by one, ignoring moves past the ends", () => {
    expect(moveBy(banners, 2, -1).map((b) => b.id)).toEqual(["fresh-catch", "newbie10", "weekly-deals"]);
    expect(moveBy(banners, 0, 1).map((b) => b.id)).toEqual(["weekly-deals", "fresh-catch", "newbie10"]);
    expect(moveBy(banners, 0, -1).map((b) => b.id)).toEqual(banners.map((b) => b.id));
    expect(moveBy(banners, 2, 1).map((b) => b.id)).toEqual(banners.map((b) => b.id));
  });

  it("drags from one place to another without changing the input", () => {
    const next = moveItem(banners, 0, 2);
    expect(next.map((b) => b.id)).toEqual(["weekly-deals", "newbie10", "fresh-catch"]);
    expect(banners[0].id).toBe("fresh-catch");
  });

  it("applies a server order and renumbers sort", () => {
    const ordered = renumber(applyOrder(banners, ["newbie10", "fresh-catch"]));
    expect(ordered).toEqual([{ id: "newbie10", sort: 1 }, { id: "fresh-catch", sort: 2 }, { id: "weekly-deals", sort: 3 }]);
  });
});
