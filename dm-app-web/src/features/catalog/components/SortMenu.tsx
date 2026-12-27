import { ArrowUpDown } from "lucide-react";
import { DropdownMenu, DropdownMenuContent, DropdownMenuRadioGroup, DropdownMenuRadioItem, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";
import { useI18n } from "@/i18n";
import { isSortId, SORTS, type SortId } from "../lib";

/** "Sort" menu: Best Match, Discount, Latest Arrival, Price High to Low, Price Low to High. */
export function SortMenu({ value, onChange }: { value: SortId; onChange: (s: SortId) => void }) {
  const { t } = useI18n();
  const current = SORTS.find((s) => s.id === value) ?? SORTS[0];
  return (
    <DropdownMenu>
      <DropdownMenuTrigger className="flex items-center gap-1.5 rounded-lg px-2 py-1 text-sm font-medium hover:bg-stone-100" aria-label={`${t("Sort")}: ${t(current.label)}`}>
        {t("Sort")}
        <ArrowUpDown className="size-4" aria-hidden="true" />
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" className="w-52">
        <DropdownMenuRadioGroup value={value} onValueChange={(v) => isSortId(v) && onChange(v)}>
          {SORTS.map((s) => (
            <DropdownMenuRadioItem key={s.id} value={s.id}>
              {t(s.label)}
            </DropdownMenuRadioItem>
          ))}
        </DropdownMenuRadioGroup>
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
