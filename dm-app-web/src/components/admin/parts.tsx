import { useState, type ReactNode } from "react";
import { Search } from "lucide-react";
import {
  AlertDialog, AlertDialogAction, AlertDialogCancel, AlertDialogContent, AlertDialogDescription, AlertDialogFooter,
  AlertDialogHeader, AlertDialogTitle, AlertDialogTrigger,
} from "@/components/ui/alert-dialog";
import { ActingBar } from "@/features/admin-ops/components/ActingBar";
import { cn } from "@/lib/utils";

/** Admin page title in the prototype shell's order: "Admin & vendor console", h1, then the "Signed in as" strip. */
export function PageHeader({ title, description, actions }: { title: string; description?: ReactNode; actions?: ReactNode }) {
  return (
    <div className="mb-5 space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <p className="text-sm text-stone-500 print:hidden">Admin &amp; vendor console</p>
          <h1 className="text-3xl font-bold">{title}</h1>
          {description && <p className="mt-0.5 text-sm text-muted-foreground">{description}</p>}
        </div>
        {actions && <div className="flex flex-wrap gap-2">{actions}</div>}
      </div>
      <ActingBar />
    </div>
  );
}

const TONES = {
  gray: "bg-muted text-muted-foreground",
  teal: "bg-brand-50 text-brand-800",
  green: "bg-green-50 text-green-700",
  amber: "bg-amber-50 text-amber-700",
  red: "bg-red-50 text-red-700",
  blue: "bg-blue-50 text-blue-700",
  orange: "bg-deal-50 text-deal",
} as const;
export type Tone = keyof typeof TONES;

/** Status pill. Map domain statuses to tones with a small lookup in each feature. */
export function StatusBadge({ tone = "gray", children }: { tone?: Tone; children: ReactNode }) {
  return <span className={cn("inline-flex items-center rounded-full px-2 py-0.5 text-xs font-medium whitespace-nowrap", TONES[tone])}>{children}</span>;
}

/** Order status → tone, shared by admin and account pages. */
export const ORDER_STATUS_TONE: Record<string, Tone> = {
  ordered: "amber", confirmed: "blue", packed: "teal", in_transit: "orange", delivered: "green", canceled: "red",
};

/** Search box + filter slot for list pages. Debounce-free: submits on Enter / blur. */
export function FilterBar({ q, onSearch, placeholder = "Search…", children }: { q: string; onSearch: (q: string) => void; placeholder?: string; children?: ReactNode }) {
  const [value, setValue] = useState(q);
  return (
    <div className="mb-3 flex flex-wrap items-center gap-2">
      <form className="relative min-w-56 flex-1 sm:max-w-sm" onSubmit={(e) => { e.preventDefault(); onSearch(value.trim()); }}>
        <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground" />
        <input className="input pl-9" value={value} onChange={(e) => setValue(e.target.value)} onBlur={() => value.trim() !== q && onSearch(value.trim())} placeholder={placeholder} aria-label="Search" />
      </form>
      {children}
    </div>
  );
}

/** Native select styled like the inputs; "" = all. */
export function FilterSelect({ value, onChange, options, label }: { value: string; onChange: (v: string) => void; options: [string, string][]; label: string }) {
  return (
    <select className="input w-auto" value={value} onChange={(e) => onChange(e.target.value)} aria-label={label}>
      <option value="">{label}: all</option>
      {options.map(([v, l]) => <option key={v} value={v}>{l}</option>)}
    </select>
  );
}

/** "Are you sure?" around a destructive action. */
export function ConfirmButton({ children, title, description, confirmLabel = "Confirm", destructive = true, onConfirm, className, disabled }: {
  children: ReactNode; title: string; description?: ReactNode; confirmLabel?: string; destructive?: boolean; onConfirm: () => void; className?: string; disabled?: boolean;
}) {
  return (
    <AlertDialog>
      <AlertDialogTrigger className={className ?? "btn btn-outline btn-sm"} disabled={disabled}>{children}</AlertDialogTrigger>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>{title}</AlertDialogTitle>
          {description && <AlertDialogDescription>{description}</AlertDialogDescription>}
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel>Cancel</AlertDialogCancel>
          <AlertDialogAction className={destructive ? "bg-destructive text-white hover:bg-red-700" : undefined} onClick={onConfirm}>{confirmLabel}</AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}

/** Small stat card for dashboards. */
export function StatCard({ label, value, hint, icon }: { label: string; value: ReactNode; hint?: ReactNode; icon?: ReactNode }) {
  return (
    <div className="card flex items-start justify-between gap-3">
      <div>
        <p className="text-xs text-muted-foreground">{label}</p>
        <p className="mt-1 text-2xl font-bold tabular-nums">{value}</p>
        {hint && <p className="mt-0.5 text-xs text-muted-foreground">{hint}</p>}
      </div>
      {icon && <div className="text-brand-600">{icon}</div>}
    </div>
  );
}
