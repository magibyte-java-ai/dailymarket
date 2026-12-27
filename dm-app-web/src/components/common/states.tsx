import type { ReactNode } from "react";
import { Loader2 } from "lucide-react";
import { errorMessage } from "@/api/errors";
import { formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";

export function Spinner({ className }: { className?: string }) {
  return <Loader2 className={cn("size-5 animate-spin text-brand-600", className)} aria-label="Loading" />;
}

export function LoadingBlock({ label = "Loading…", className }: { label?: string; className?: string }) {
  return (
    <div className={cn("flex items-center justify-center gap-2 py-16 text-sm text-muted-foreground", className)} role="status">
      <Spinner /> {label}
    </div>
  );
}

export function EmptyState({ icon = "🧺", title, text, action }: { icon?: ReactNode; title: string; text?: string; action?: ReactNode }) {
  return (
    <div className="flex flex-col items-center gap-2 px-4 py-14 text-center">
      <div className="text-4xl">{icon}</div>
      <p className="font-semibold">{title}</p>
      {text && <p className="max-w-sm text-sm text-muted-foreground">{text}</p>}
      {action && <div className="mt-2">{action}</div>}
    </div>
  );
}

export function ErrorState({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  return (
    <div className="flex flex-col items-center gap-2 px-4 py-14 text-center" role="alert">
      <div className="text-4xl">⚠️</div>
      <p className="font-semibold">Couldn't load this</p>
      <p className="max-w-sm text-sm text-muted-foreground">{errorMessage(error)}</p>
      {onRetry && <button className="btn btn-outline btn-sm mt-2" onClick={onRetry}>Try again</button>}
    </div>
  );
}

/** RM price with optional struck-through compare-at price. */
export function Price({ value, compareAt, className }: { value: number; compareAt?: number | null; className?: string }) {
  return (
    <span className={cn("inline-flex items-baseline gap-1.5", className)}>
      <span className={cn("font-bold", compareAt && compareAt > value && "text-deal")}>{formatRM(value)}</span>
      {compareAt && compareAt > value ? <span className="text-xs text-muted-foreground line-through">{formatRM(compareAt)}</span> : null}
    </span>
  );
}

/** Product image with the prototype's emoji fallback (10 products have no photo). */
export function ProductImage({ src, emoji, alt, className }: { src?: string | null; emoji?: string; alt: string; className?: string }) {
  return src ? (
    <img src={src} alt={alt} loading="lazy" className={cn("object-contain", className)} />
  ) : (
    <div className={cn("flex items-center justify-center bg-brand-50 text-5xl", className)} role="img" aria-label={alt}>
      {emoji ?? "🛒"}
    </div>
  );
}
