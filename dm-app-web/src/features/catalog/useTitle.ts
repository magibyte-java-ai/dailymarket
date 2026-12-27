import { useEffect } from "react";

/** Sets document.title to "<title> | DailyMarket" (or just "DailyMarket"). */
export function useTitle(title?: string | null) {
  useEffect(() => {
    document.title = title ? `${title} | DailyMarket` : "DailyMarket";
  }, [title]);
}
