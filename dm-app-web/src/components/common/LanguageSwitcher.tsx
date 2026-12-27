import { Globe } from "lucide-react";
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";
import { LANGUAGES, useI18n } from "@/i18n";
import { cn } from "@/lib/utils";

/** ENG / 中文 / BM. Changing it refetches every query so names come back translated. */
export function LanguageSwitcher({ compact = false }: { compact?: boolean }) {
  const { lang, setLang, t } = useI18n();
  const current = LANGUAGES.find((l) => l.id === lang)!;
  return (
    <DropdownMenu>
      <DropdownMenuTrigger className="btn btn-ghost btn-sm" aria-label={t("Language")}>
        <Globe className="size-4" />
        {!compact && <span>{current.label}</span>}
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end">
        {LANGUAGES.map((l) => (
          <DropdownMenuItem key={l.id} onClick={() => setLang(l.id)} className={cn(l.id === lang && "font-semibold text-brand-700")}>
            <span>{l.flag}</span> {l.label}
          </DropdownMenuItem>
        ))}
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
