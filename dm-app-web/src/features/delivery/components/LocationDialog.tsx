import { useEffect, useRef, useState } from "react";
import { toast } from "sonner";
import { Crosshair, MapPin, X } from "lucide-react";
import { errorMessage, isApiError } from "@/api/errors";
import { Dialog, DialogContent, DialogDescription, DialogTitle } from "@/components/ui/dialog";
import { Spinner } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { useLocations, useSetLocation } from "../api";
import { useLocationRecents } from "../location-store";

interface Pick {
  name: string;
  area?: string;
  postcode: string;
}

function useDebounced<T>(value: T, ms = 200): T {
  const [v, setV] = useState(value);
  useEffect(() => {
    const id = setTimeout(() => setV(value), ms);
    return () => clearTimeout(id);
  }, [value, ms]);
  return v;
}

/** "Add Your Location" (prototype views/account.js LOCATION): search by name or postcode, recents, popular, current location. */
export function LocationDialog({ open, onOpenChange }: { open: boolean; onOpenChange: (o: boolean) => void }) {
  const { t } = useI18n();
  const [q, setQ] = useState("");
  const [unavailable, setUnavailable] = useState(false);
  const [locating, setLocating] = useState(false);
  const timer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);
  const term = useDebounced(q.trim());
  const all = useLocations("");
  const search = useLocations(term);
  const recents = useLocationRecents();
  const setLocation = useSetLocation();

  useEffect(() => {
    if (open) {
      setQ("");
      setUnavailable(false);
    } else {
      clearTimeout(timer.current);
      setLocating(false);
    }
  }, [open]);
  useEffect(() => () => clearTimeout(timer.current), []);

  const choose = (loc: Pick) => {
    setUnavailable(false);
    setLocation.mutate(loc, {
      onSuccess: (res) => {
        toast.success(
          res.standardFee != null
            ? t("Delivering to {name} · Zone {zone}, normal delivery from {fee}", { name: res.name, zone: res.zone.id, fee: formatRM(res.standardFee) })
            : t("Delivering to {name} · Zone {zone}", { name: res.name, zone: res.zone.id }),
        );
        onOpenChange(false);
      },
      onError: (e) => {
        if (isApiError(e) && (e.reason === "OUT_OF_AREA" || e.status === 400)) {
          setQ(loc.name);
          setUnavailable(true);
        } else toast.error(errorMessage(e));
      },
    });
  };

  // Prototype: a short "Locating…" and then the shopper's area (no reverse-geocoding service yet).
  const locateMe = () => {
    setLocating(true);
    clearTimeout(timer.current);
    timer.current = setTimeout(() => {
      setLocating(false);
      const here = (all.data ?? []).find((l) => l.name === "Mont Kiara") ?? all.data?.[0];
      if (here) choose(here);
    }, 900);
  };

  const popular = (all.data ?? []).filter((l) => l.popular);
  const hits = term ? (search.data ?? []) : [];
  const row = (l: Pick) => (
    <li key={`${l.name}-${l.postcode}`}>
      <button
        type="button"
        onClick={() => choose(l)}
        disabled={setLocation.isPending}
        className="flex w-full items-start gap-3 rounded-lg px-2 py-2 text-left hover:bg-stone-50 focus-visible:bg-stone-50"
      >
        <span className="mt-0.5 text-stone-500"><MapPin className="size-4" /></span>
        <span>
          <span className="block text-sm font-semibold">{l.name}</span>
          <span className="block text-xs text-stone-500">{l.area}</span>
        </span>
      </button>
    </li>
  );
  const popularBlock = (
    <>
      <p className="mt-4 px-2 text-xs font-semibold text-stone-500">{t("Popular locations")}</p>
      <ul>{popular.map(row)}</ul>
    </>
  );

  let results;
  if (unavailable) results = <><p className="mt-4 px-2 font-semibold">{t("Sorry, we are not available at this location yet.")}</p>{popularBlock}</>;
  else if (!term)
    results = (
      <>
        {recents.length > 0 && (
          <>
            <p className="mt-4 px-2 text-xs font-semibold text-stone-500">{t("Recents")}</p>
            <ul>{recents.map(row)}</ul>
          </>
        )}
        {all.isLoading ? <div className="flex justify-center py-6"><Spinner /></div> : popularBlock}
      </>
    );
  else if (search.isFetching && !hits.length) results = <div className="flex justify-center py-6"><Spinner /></div>;
  else if (!hits.length) results = <><p className="mt-4 px-2 font-semibold">{t("Sorry, we couldn't find what you're looking for.")}</p>{popularBlock}</>;
  else results = <ul className="mt-3">{hits.slice(0, 8).map(row)}</ul>;

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="top-4 max-h-[92dvh] translate-y-0 overflow-y-auto p-6 sm:top-[10%] sm:max-w-lg">
        <DialogTitle className="text-xl font-bold">{t("Add Your Location")}</DialogTitle>
        <DialogDescription className="sr-only">{t("Search for location name or postcode")}</DialogDescription>
        <form className="mt-4" onSubmit={(e) => e.preventDefault()}>
          <label className="flex items-center gap-2 rounded-lg border border-brand-600 bg-white px-3 py-2 ring-2 ring-brand-100">
            <span className="text-stone-500"><MapPin className="size-4" /></span>
            <span className="sr-only">{t("Search for location name")}</span>
            <input
              value={q}
              onChange={(e) => {
                setQ(e.target.value);
                setUnavailable(false);
              }}
              autoFocus
              autoComplete="off"
              placeholder={t("Search for location name or postcode")}
              className="w-full bg-transparent text-sm outline-none"
            />
            {q && (
              <button type="button" aria-label={t("Clear")} onClick={() => { setQ(""); setUnavailable(false); }} className="text-stone-400">
                <X className="size-4" />
              </button>
            )}
          </label>
        </form>
        <button type="button" onClick={locateMe} disabled={locating} className="mt-3 flex items-center gap-2 text-sm font-semibold text-brand-700">
          {locating ? <><span className="size-4 animate-spin rounded-full border-2 border-brand-600 border-t-transparent" /> {t("Locating…")}</> : <><Crosshair className="size-4" /> {t("Use current location")}</>}
        </button>
        <div className="min-h-[14rem]" aria-live="polite">{results}</div>
      </DialogContent>
    </Dialog>
  );
}
