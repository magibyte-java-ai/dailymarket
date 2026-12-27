import { MutationCache, QueryCache, QueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { errorMessage, isApiError } from "./errors";

/**
 * TanStack Query defaults:
 * - catalogue-style data is fresh for 60 s (matches the backend's Cache-Control);
 * - never retry 4xx (validation, auth, business rules); retry network/5xx twice;
 * - mutations show an error toast unless they handle it (meta: { silent: true }).
 */
export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 60_000,
      gcTime: 10 * 60_000,
      refetchOnWindowFocus: false,
      retry: (failures, error) => (isApiError(error) && error.status >= 400 && error.status < 500 ? false : failures < 2),
    },
    mutations: { retry: false },
  },
  queryCache: new QueryCache({
    onError: (error, query) => {
      if (query.meta?.silent || (isApiError(error) && error.status === 404)) return;
      if (query.state.data !== undefined) toast.error(errorMessage(error)); // background refetch failed
    },
  }),
  mutationCache: new MutationCache({
    onError: (error, _vars, _ctx, mutation) => {
      if (mutation.meta?.silent) return;
      toast.error(errorMessage(error));
    },
  }),
});

declare module "@tanstack/react-query" {
  interface Register {
    queryMeta: { silent?: boolean };
    mutationMeta: { silent?: boolean };
  }
}
