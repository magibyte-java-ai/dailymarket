import { Star } from "lucide-react";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";

/** Read-only 5-star row ("4.6 out of 5 stars"). */
export function Stars({ value, className = "size-4" }: { value: number; className?: string }) {
  const { t } = useI18n();
  const filled = Math.round(value);
  return (
    <span className="inline-flex text-amber-500" role="img" aria-label={t("{n} out of 5 stars", { n: value })}>
      {[1, 2, 3, 4, 5].map((i) => (
        <Star key={i} className={cn(className, "shrink-0")} fill={i <= filled ? "currentColor" : "none"} strokeWidth={1.5} aria-hidden="true" />
      ))}
    </span>
  );
}
