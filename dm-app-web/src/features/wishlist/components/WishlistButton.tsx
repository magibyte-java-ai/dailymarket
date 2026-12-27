import { Heart } from "lucide-react";
import { toast } from "sonner";
import type { ProductSummary } from "@/api/types";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { useIsWished, useToggleWishlist } from "../api";

/** Heart toggle (prototype "toggle-wish"): saves for guests too, with a "Saved to your wishlist." toast. */
export function WishlistButton({ product, className, variant = "floating" }: { product: ProductSummary; className?: string; variant?: "floating" | "plain" }) {
  const { t } = useI18n();
  const wished = useIsWished(product.id);
  const toggle = useToggleWishlist();

  const onClick = () => {
    toggle.mutate(
      { product, saved: !wished },
      { onSuccess: (r) => toast.success(r.saved ? t("Saved to your wishlist.") : t("Removed from your wishlist.")) },
    );
  };

  return (
    <button
      type="button"
      onClick={onClick}
      aria-pressed={wished}
      aria-label={wished ? t("Remove from wishlist") : t("Add to wishlist")}
      className={cn(
        "flex size-8 items-center justify-center rounded-full transition",
        variant === "floating" ? "bg-white/90 shadow-sm hover:text-deal" : "hover:bg-stone-100",
        wished ? "text-deal" : variant === "floating" ? "text-stone-500" : "text-stone-600",
        className,
      )}
    >
      <Heart className="size-4" fill={wished ? "currentColor" : "none"} aria-hidden="true" />
    </button>
  );
}
