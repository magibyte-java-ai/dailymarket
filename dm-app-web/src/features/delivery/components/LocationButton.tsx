import { useState } from "react";
import { MapPin } from "lucide-react";
import { useI18n } from "@/i18n";
import { useShopperLocation } from "../api";
import { LocationDialog } from "./LocationDialog";

/** Header location (prototype app.js locationBlock()): pin + area name, or "Set Location"; opens the picker. */
export function LocationButton() {
  const { t } = useI18n();
  const loc = useShopperLocation();
  const [open, setOpen] = useState(false);
  return (
    <>
      <button
        type="button"
        onClick={() => setOpen(true)}
        aria-label={loc ? t("Delivering to {name} ({pc}). Change location", { name: loc.name, pc: loc.postcode }) : t("Set Location")}
        className="mt-0.5 flex min-w-0 items-center gap-1 text-xs font-medium text-stone-700 hover:text-brand-700"
      >
        <MapPin className="size-3.5 shrink-0" />
        <span className="max-w-[10rem] truncate">{loc ? loc.name : t("Set Location")}</span>
      </button>
      <LocationDialog open={open} onOpenChange={setOpen} />
    </>
  );
}
