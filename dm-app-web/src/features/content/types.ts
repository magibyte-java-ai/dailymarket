/* Content request/response types not in api/types.ts. */
export interface FaqItem {
  q: string;
  a: string;
}

export interface PageContent {
  slug: string;
  title: string;
  /** plain text; blank lines separate paragraphs */
  body: string;
  updatedAt?: string;
}

/** POST /contact body (api-spec contact.send). */
export interface ContactInput {
  name: string;
  email: string;
  message: string;
}
