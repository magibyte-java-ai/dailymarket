/* Help centre FAQ, CMS pages (/pages/:slug) and the contact form. */
import { useMutation, useQuery } from "@tanstack/react-query";
import { api } from "@/api/client";
import type { ContactInput, FaqItem, PageContent } from "./types";

export const contentKeys = {
  all: ["content"] as const,
  faq: () => [...contentKeys.all, "faq"] as const,
  page: (slug: string) => [...contentKeys.all, "page", slug] as const,
};

export function useFaq() {
  return useQuery({
    queryKey: contentKeys.faq(),
    queryFn: ({ signal }) => api<FaqItem[]>("content.faq", { signal }),
    staleTime: 10 * 60_000,
  });
}

export function usePage(slug: string | undefined) {
  return useQuery({
    queryKey: contentKeys.page(slug ?? ""),
    queryFn: ({ signal }) => api<PageContent>("content.page", { params: { slug: slug ?? "" }, signal }),
    enabled: !!slug,
    staleTime: 10 * 60_000,
  });
}

/** Field errors are mapped onto the form, so this is silent. */
export function useSendContact() {
  return useMutation({
    mutationFn: (input: ContactInput) => api<{ ticketId: string }>("contact.send", { body: input }),
    meta: { silent: true },
  });
}
