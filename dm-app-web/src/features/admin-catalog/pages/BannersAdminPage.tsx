import { useState } from "react";
import { useSearchParams } from "react-router";
import { useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { toast } from "sonner";
import { ArrowDown, ArrowLeft, ArrowUp } from "lucide-react";
import type { Banner } from "@/api/types";
import { ConfirmButton, PageHeader, StatusBadge, type Tone } from "@/components/admin/parts";
import { EmptyState, ErrorState, LoadingBlock } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { useAdminBanners, useAdminCategories, useDeleteBanner, useReorderBanners, useSaveBanner, useToggleBanner } from "../api";
import { applyApiErrors, BANNER_THEMES, BannerPreview, Field, ImageDrop, RequirePerm, Section, toastError, usePageTitle } from "../components/common";
import { UnsavedChangesGuard } from "../components/UnsavedChangesGuard";
import { moveBy } from "../lib/reorder";

const today = () => new Date().toISOString().slice(0, 10);

/** Prototype status: Off · Starts <date> · Ended <date> · Live. */
function bannerStatus(b: Banner): ["off" | "starts" | "ended" | "live", string, Tone] {
  const d = today();
  if (!b.active) return ["off", "", "gray"];
  if (b.startsAt && b.startsAt.slice(0, 10) > d) return ["starts", b.startsAt.slice(0, 10), "blue"];
  if (b.endsAt && b.endsAt.slice(0, 10) < d) return ["ended", b.endsAt.slice(0, 10), "red"];
  return ["live", "", "green"];
}

export default function BannersAdminPage() {
  return (
    <RequirePerm perm="marketing">
      <Banners />
    </RequirePerm>
  );
}

function Banners() {
  const { t } = useI18n();
  usePageTitle(t("Banners"));
  const [params, setParams] = useSearchParams();
  const banners = useAdminBanners();
  const reorder = useReorderBanners();
  const toggle = useToggleBanner();
  const del = useDeleteBanner();
  const editId = params.get("edit");
  const creating = params.get("view") === "new";
  const back = () => setParams({}, { replace: true });

  if (banners.isPending) return <LoadingBlock />;
  if (banners.error) return <ErrorState error={banners.error} onRetry={() => void banners.refetch()} />;
  const list = banners.data ?? [];
  const editing = list.find((b) => b.id === editId);
  if (creating || editing) return <BannerForm key={editing?.id ?? "new"} banner={editing} onDone={back} />;

  const live = list.filter((b) => bannerStatus(b)[0] === "live").length;
  const save = (next: Banner[]) => reorder.mutate(next.map((b) => b.id));
  const statusText = (b: Banner) => {
    const [k, d] = bannerStatus(b);
    return k === "off" ? t("Off") : k === "starts" ? t("Starts {date}", { date: d }) : k === "ended" ? t("Ended {date}", { date: d }) : t("Live");
  };

  return (
    <div>
      <PageHeader title={t("Banners")} />
      <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm text-muted-foreground">{t(list.length === 1 ? "{n} banner · {live} live on the home page now. Use the arrows to change the slide order." : "{n} banners · {live} live on the home page now. Use the arrows to change the slide order.", { n: list.length, live })}</p>
        <button className="btn btn-primary" onClick={() => setParams({ view: "new" })}>+ {t("New banner")}</button>
      </div>
      {!list.length ? (
        <EmptyState icon="🖼️" title={t("No banners yet")} text={t("The home page slider is hidden until you add one.")} action={<button className="btn btn-primary" onClick={() => setParams({ view: "new" })}>+ {t("New banner")}</button>} />
      ) : (
        <ul className="card divide-y p-0" aria-label={t("Slides in order")}>
          {list.map((b, i) => {
            const tone = bannerStatus(b)[2];
            const th = BANNER_THEMES[b.theme ?? "teal"] ?? BANNER_THEMES.teal;
            return (
              <li key={b.id} className="flex flex-wrap items-center gap-4 p-4">
                <div className="flex flex-col gap-1">
                  <button className="btn btn-ghost btn-sm w-8 px-0" disabled={i === 0 || reorder.isPending} onClick={() => save(moveBy(list, i, -1))} aria-label={t("Move up")}><ArrowUp className="size-4" /></button>
                  <button className="btn btn-ghost btn-sm w-8 px-0" disabled={i === list.length - 1 || reorder.isPending} onClick={() => save(moveBy(list, i, 1))} aria-label={t("Move down")}><ArrowDown className="size-4" /></button>
                </div>
                <div className={cn("flex h-16 w-28 shrink-0 items-center justify-end overflow-hidden rounded-lg p-1", th.cls)}>
                  {b.image && <img src={b.image} alt="" className="h-full w-1/2 object-contain" />}
                </div>
                <div className="min-w-0 flex-1">
                  <p className="truncate font-semibold">{b.title}</p>
                  <p className="truncate text-xs text-muted-foreground">{b.text}</p>
                  <p className="mt-1 text-xs text-muted-foreground">
                    {b.cta ? <>{t("Button")} “{b.cta}” → <span className="font-mono">{b.href}</span></> : t("No button")}
                  </p>
                </div>
                <StatusBadge tone={tone}>{statusText(b)}</StatusBadge>
                <div className="flex items-center gap-2">
                  <button className="btn btn-outline btn-sm" disabled={toggle.isPending} onClick={() => toggle.mutate(b, { onSuccess: () => toast.success(b.active ? t("Banner turned off.") : t("Banner turned on.")) })}>
                    {b.active ? t("Turn off") : t("Turn on")}
                  </button>
                  <button className="btn btn-secondary btn-sm" onClick={() => setParams({ edit: b.id })}>{t("Edit")}</button>
                  <ConfirmButton
                    className="btn btn-ghost btn-sm text-destructive"
                    title={t("Delete this banner?")}
                    description={t("“{name}” will be removed from the home page slider. This can't be undone.", { name: b.title })}
                    confirmLabel={t("Delete")}
                    onConfirm={() => del.mutate(b.id, { onSuccess: () => toast.success(t("“{name}” deleted.", { name: b.title })) })}
                  >
                    {t("Delete")}
                  </ConfirmButton>
                </div>
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}

const schema = z
  .object({
    title: z.string().trim().min(1, "Headline is required.").max(60, "Up to 60 characters."),
    text: z.string().max(120, "Up to 120 characters."),
    cta: z.string().max(24, "Up to 24 characters."),
    href: z.string().trim(),
    theme: z.string(),
    image: z.string(),
    active: z.boolean(),
    startsAt: z.string(),
    endsAt: z.string(),
  })
  .superRefine((v, ctx) => {
    if (v.cta.trim() && !v.href) ctx.addIssue({ code: "custom", path: ["href"], message: "Add a link for the button." });
    if (v.href && !/^(\/|https?:\/\/)/.test(v.href)) ctx.addIssue({ code: "custom", path: ["href"], message: "Use a page link starting with / (or a full https:// address)." });
    if (v.startsAt && v.endsAt && v.endsAt < v.startsAt) ctx.addIssue({ code: "custom", path: ["endsAt"], message: "End date must be after the start date." });
  });
type Values = z.infer<typeof schema>;

function BannerForm({ banner, onDone }: { banner?: Banner; onDone: () => void }) {
  const { t } = useI18n();
  const save = useSaveBanner();
  const categories = useAdminCategories();
  const [saved, setSaved] = useState(false);
  const { register, handleSubmit, control, setValue, setError, formState: { errors, isDirty } } = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: {
      title: banner?.title ?? "", text: banner?.text ?? "", cta: banner?.cta ?? "Shop now", href: banner?.href ?? "/shop", theme: banner?.theme ?? "teal",
      image: banner?.image ?? "", active: banner?.active ?? true, startsAt: banner?.startsAt?.slice(0, 10) ?? "", endsAt: banner?.endsAt?.slice(0, 10) ?? "",
    },
  });
  const v = useWatch({ control }) as Values;
  const links: [string, string][] = [
    ["/deals", t("Weekly Deals")], ["/shop?sort=latest", t("New arrivals")], ["/shop", t("All products")],
    ...(categories.data ?? []).map((c): [string, string] => [`/shop?category=${c.id}`, `${t("Category")}: ${c.label}`]), ["/account/rewards", t("My Rewards (promo codes)")],
  ];
  const onSubmit = handleSubmit((f) =>
    save.mutate(
      { id: banner?.id ?? "new", input: { ...f, text: f.text.trim(), cta: f.cta.trim(), image: f.image || null } },
      {
        onSuccess: (b) => {
          toast.success(t(banner ? "Banner saved." : "Banner created.") + (b.active ? "" : ` ${t("It is turned off.")}`));
          setSaved(true);
          onDone();
        },
        onError: (err) => !applyApiErrors(err, setError) && toastError(err),
      },
    ),
  );
  return (
    <form onSubmit={onSubmit} noValidate className="space-y-5">
      <UnsavedChangesGuard when={isDirty && !saved} />
      <PageHeader title={t("Banners")} />
      <button type="button" className="btn btn-link btn-sm" onClick={onDone}><ArrowLeft className="size-4" /> {t("All banners")}</button>
      <Section title={t("Preview")}><BannerPreview banner={v} /></Section>
      <div className="grid gap-5 xl:grid-cols-[1fr_18rem]">
        <div className="space-y-5">
          <Section title={t("Text & button")}>
            <div className="grid gap-4 sm:grid-cols-2">
              <Field label={t("Headline")} required className="sm:col-span-2" error={errors.title?.message} htmlFor="b-title">
                <input id="b-title" maxLength={60} className={cn("input", errors.title && "input-invalid")} placeholder="e.g. Fresh catch, delivered today" {...register("title")} />
              </Field>
              <Field label={t("Sub-text")} className="sm:col-span-2" error={errors.text?.message} htmlFor="b-text">
                <input id="b-text" maxLength={120} className="input" placeholder="e.g. Order before 4 pm for same-day express in KL." {...register("text")} />
              </Field>
              <Field label={t("Button text")} hint={t("Leave empty for no button")} error={errors.cta?.message} htmlFor="b-cta">
                <input id="b-cta" maxLength={24} className="input" placeholder="e.g. Shop fish" {...register("cta")} />
              </Field>
              <Field label={t("Button link")} hint={t("Pick a suggestion or type a page link")} error={errors.href?.message} htmlFor="b-href">
                <input id="b-href" list="banner-links" className={cn("input", errors.href && "input-invalid")} placeholder="/shop?category=fish" {...register("href")} />
                <datalist id="banner-links">{links.map(([href, l]) => <option key={href} value={href}>{l}</option>)}</datalist>
              </Field>
            </div>
          </Section>
          <Section title={t("Look")}>
            <fieldset>
              <legend className="field-label">{t("Background")}</legend>
              <div className="mt-1 flex flex-wrap gap-2">
                {Object.entries(BANNER_THEMES).map(([k, th]) => (
                  <label key={k} className="cursor-pointer">
                    <input type="radio" value={k} className="peer sr-only" {...register("theme")} />
                    <span className="flex items-center gap-2 rounded-lg border px-3 py-2 text-sm peer-checked:border-brand-600 peer-checked:ring-2 peer-checked:ring-brand-100 peer-focus-visible:ring-2 peer-focus-visible:ring-brand-600">
                      <span className={cn("h-5 w-8 rounded", th.cls)} />{t(th.label)}
                    </span>
                  </label>
                ))}
              </div>
            </fieldset>
            <div className="mt-4">
              <span className="field-label">{t("Image (right side, shown on tablet and desktop)")}</span>
              <div className="mt-1 flex flex-wrap items-center gap-3">
                <div className="flex h-24 w-36 items-center justify-center overflow-hidden rounded-lg border bg-white p-1">
                  {v.image ? <img src={v.image} alt="" className="size-full object-contain" /> : <span className="text-xs text-muted-foreground">{t("No image")}</span>}
                </div>
                <ImageDrop compact multiple={false} max={1} purpose="banner" label={v.image ? t("Replace image") : t("Upload image")} onUploaded={([url]) => setValue("image", url, { shouldDirty: true })} />
                {v.image && <button type="button" className="btn btn-ghost text-destructive" onClick={() => setValue("image", "", { shouldDirty: true })}>{t("Remove image")}</button>}
              </div>
              <span className="field-hint">{t("Transparent PNG or a product photo on white works best.")}</span>
            </div>
          </Section>
        </div>
        <aside className="space-y-5 xl:sticky xl:top-20 xl:self-start">
          <Section title={t("Schedule")}>
            <label className="flex items-center gap-2 text-sm"><input type="checkbox" className="size-4 accent-brand-600" {...register("active")} /> {t("Show on the home page")}</label>
            <div className="mt-4 grid gap-4">
              <Field label={t("Start date")} hint={t("Empty = from now")} htmlFor="b-start"><input id="b-start" type="date" className="input" {...register("startsAt")} /></Field>
              <Field label={t("End date")} hint={t("Empty = no end")} error={errors.endsAt?.message} htmlFor="b-end"><input id="b-end" type="date" className={cn("input", errors.endsAt && "input-invalid")} {...register("endsAt")} /></Field>
            </div>
          </Section>
          <button className="btn btn-primary btn-block" disabled={save.isPending}>{banner ? t("Save banner") : t("Create banner")}</button>
          <button type="button" className="btn btn-ghost btn-block" onClick={onDone}>{t("Cancel")}</button>
        </aside>
      </div>
    </form>
  );
}
