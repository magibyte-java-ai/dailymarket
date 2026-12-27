import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { setupServer } from "msw/node";
import { handlers as reviewHandlers } from "@/mocks/handlers/reviews";
import { handlers as catalogHandlers } from "@/mocks/handlers/catalog";
import { issueSession, users } from "@/mocks/shared";

/* The mock API's review rules: one review per customer per product, no voting on your own review, guests may vote. */
const server = setupServer(...reviewHandlers, ...catalogHandlers);
beforeAll(() => server.listen());
afterAll(() => server.close());

const base = `${location.origin}/v1`;
const json = (res: Response) => res.json() as Promise<Record<string, unknown>>;

describe("reviews mock API", () => {
  const customer = users().find((u) => u.kind === "customer")!;
  const other = users().filter((u) => u.kind === "customer")[1];
  const auth = (token: string) => ({ Authorization: `Bearer ${token}`, "Content-Type": "application/json" });

  it("creates a review once, then answers 409 ALREADY_REVIEWED", async () => {
    const { token } = issueSession(customer);
    const body = JSON.stringify({ rating: 5, title: "Lovely", text: "Very fresh and well packed.", photos: [] });
    const first = await fetch(`${base}/products/sea-bass/reviews`, { method: "POST", headers: auth(token), body });
    expect(first.status).toBe(201);
    const created = (await json(first)).data as { review: { id: string; mine: boolean; author: string }; summary: { count: number } };
    expect(created.review.mine).toBe(true);
    expect(created.review.author).toBe("John D.");

    const again = await fetch(`${base}/products/sea-bass/reviews`, { method: "POST", headers: auth(token), body });
    expect(again.status).toBe(409);
    expect((await json(again)).reason).toBe("ALREADY_REVIEWED");

    // own review: no helpful vote
    const vote = await fetch(`${base}/reviews/${created.review.id}/helpful`, { method: "POST", headers: auth(token) });
    expect(vote.status).toBe(422);
    expect((await json(vote)).reason).toBe("OWN_REVIEW");

    // another customer and a guest can vote once each
    const { token: t2 } = issueSession(other);
    expect((await fetch(`${base}/reviews/${created.review.id}/helpful`, { method: "POST", headers: auth(t2) })).status).toBe(200);
    expect((await fetch(`${base}/reviews/${created.review.id}/helpful`, { method: "POST", headers: auth(t2) })).status).toBe(409);
    const guest = await fetch(`${base}/reviews/${created.review.id}/helpful`, { method: "POST", headers: { "X-Device-Id": "dev-1" } });
    expect(((await json(guest)).data as { helpful: number }).helpful).toBe(2);

    // the list reflects it, summary computed from the reviews slice
    const list = await fetch(`${base}/products/sea-bass/reviews?sort=helpful`, { headers: auth(token) });
    const payload = (await json(list)).data as { myReview: { id: string } | null; canReview: boolean; summary: { count: number } };
    expect(payload.myReview?.id).toBe(created.review.id);
    expect(payload.canReview).toBe(false);
    expect(payload.summary.count).toBeGreaterThanOrEqual(1);
  });

  it("rejects short reviews and guests", async () => {
    const { token } = issueSession(other);
    const short = await fetch(`${base}/products/tiger-prawns/reviews`, { method: "POST", headers: auth(token), body: JSON.stringify({ rating: 4, text: "ok" }) });
    expect(short.status).toBe(400);
    expect(((await json(short)).fields as Record<string, string>).text).toBeTruthy();
    const guest = await fetch(`${base}/products/tiger-prawns/reviews`, { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ rating: 4, text: "Nice and fresh prawns." }) });
    expect(guest.status).toBe(401);
  });

  it("serves product detail with the computed review summary and 404 for unknown products", async () => {
    const res = await fetch(`${base}/products/sea-bass`);
    const p = (await json(res)).data as { id: string; reviewCount: number; variants: unknown[] };
    expect(p.id).toBe("sea-bass");
    expect(p.variants.length).toBeGreaterThan(0);
    expect((await fetch(`${base}/products/no-such-fish`)).status).toBe(404);
  });
});
