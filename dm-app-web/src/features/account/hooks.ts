import { useEffect } from "react";

/** Sets document.title to "<title> | DailyMarket". */
export function useDocumentTitle(title: string) {
  useEffect(() => {
    document.title = title ? `${title} | DailyMarket` : "DailyMarket";
  }, [title]);
}

/** Maps an ApiError's field messages onto react-hook-form fields (unknown fields are ignored). */
export function applyFieldErrors<N extends string>(
  fields: Record<string, string>,
  setError: (name: N, error: { type: string; message: string }, opts?: { shouldFocus: boolean }) => void,
  known: readonly N[],
): boolean {
  let any = false;
  for (const [name, message] of Object.entries(fields)) {
    if ((known as readonly string[]).includes(name)) {
      setError(name as N, { type: "server", message }, { shouldFocus: !any });
      any = true;
    }
  }
  return any;
}
