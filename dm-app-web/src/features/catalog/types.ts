/* Catalogue request/response types not in api/types.ts. */
import type { Product, ProductSummary } from "@/api/types";
import type { SortId } from "./lib";

/** GET /products query (catalog.products). */
export interface ProductListParams {
  category?: string;
  subcategory?: string;
  sort?: SortId;
  /** only products with a compare-at price */
  deals?: boolean;
  inStock?: boolean;
  /** comma-separated slugs (e.g. "often bought with") */
  ids?: string[];
  /** leave this product out */
  exclude?: string;
  page?: number;
  pageSize?: number;
}

/** GET /products/:id adds whether the logged-in customer asked for a back-in-stock alert. */
export interface ProductDetail extends Product {
  stockAlert?: boolean;
}

/** GET /search/suggestions */
export interface Suggestions {
  terms: string[];
  recent: string[];
  popular: string[];
}

/** GET /promotions/automatic: promotions applied in the cart without a code. */
export interface AutoPromotion {
  id: string;
  name: string;
  type: "percent" | "fixed" | "bogo" | "bxgy" | "threshold";
  value: number;
  category?: string;
  categories: string[];
  productIds: string[];
  startsAt?: string;
  endsAt?: string;
  badge?: string;
  buy?: number;
  get?: number;
}

export type { ProductSummary };
