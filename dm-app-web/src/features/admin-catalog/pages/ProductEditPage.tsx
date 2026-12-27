import { useEffect, useMemo, useState, type ReactNode } from "react";
import { Link, useNavigate, useParams } from "react-router";
import { useFieldArray, useForm, useWatch, type Control, type FieldErrors, type UseFormRegister, type UseFormSetValue } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import type { Category, OptionGroup } from "@/api/types";
import { PageHeader } from "@/components/admin/parts";
import { ErrorState, LoadingBlock, Price, ProductImage } from "@/components/common/states";
import { isApiError } from "@/api/errors";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";
import { useAdminCategories, useAdminProduct, useOptionLibrary, useSaveOptionLibrary, useSaveProduct } from "../api";
import { applyApiErrors, ImageDrop, RequirePerm, toastError, usePageTitle } from "../components/common";
import { UnsavedChangesGuard } from "../components/UnsavedChangesGuard";
import { buildSizes, expandWeights, MAX_PHOTOS, MAX_ROWS } from "../lib/product";
import { productFormSchema, toFormValues, toProductInput, type ProductFormValues } from "../lib/productForm";
import type { AdminProduct } from "../types";

export default function ProductEditPage() {
  return (
    <RequirePerm perm="catalog">
      <ProductEditLoader />
    </RequirePerm>
  );
}

function ProductEditLoader() {
  const { slug = "new" } = useParams();
  const { t } = useI18n();
  const isNew = slug === "new";
  const product = useAdminProduct(isNew ? undefined : slug);
  const categories = useAdminCategories();
  const library = useOptionLibrary();
  usePageTitle(isNew ? t("Add product") : (product.data?.name ?? t("Products")));

  if ((!isNew && product.isPending) || categories.isPending || library.isPending) return <LoadingBlock />;
  const error = (!isNew && product.error) || categories.error || library.error;
  if (error) {
    const notFound = isApiError(error) ? error.status === 404 : (error as { status?: number }).status === 404;
    return notFound ? (
      <div>
        <PageHeader title={t("Products")} />
        <p className="text-muted-foreground">{t("Product not found.")} <Link to="/admin/products" className="text-brand-700 underline">{t("Back to products")}</Link></p>
      </div>
    ) : (
      <ErrorState error={error} onRetry={() => void Promise.all([product.refetch(), categories.refetch(), library.refetch()])} />
    );
  }
  return <ProductForm key={slug} product={isNew ? undefined : product.data} categories={categories.data ?? []} library={library.data ?? []} />;
}

/** A labelled input with the prototype's hint and error placement. */
function Input({ label, required, hint, error, className, children }: { label: ReactNode; required?: boolean; hint?: ReactNode; error?: string; className?: string; children: ReactNode }) {
  return (
    <label className={cn("field", className)}>
      <span className="field-label">{label}{required && <span className="text-destructive"> *</span>}</span>
      {children}
      {hint && <span className="field-hint">{hint}</span>}
      {error && <span className="field-error" role="alert">{error}</span>}
    </label>
  );
}

function Card({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className="card">
      <h2 className="card-title mb-4">{title}</h2>
      {children}
    </section>
  );
}

function ProductForm({ product, categories, library }: { product?: AdminProduct; categories: Category[]; library: OptionGroup[] }) {
  const { t } = useI18n();
  const navigate = useNavigate();
  const save = useSaveProduct();
  const [leaving, setLeaving] = useState(false);
  const defaults = useMemo(() => toFormValues(product, library), [product, library]);
  const form = useForm<ProductFormValues>({ resolver: zodResolver(productFormSchema), defaultValues: defaults, mode: "onSubmit" });
  const { register, control, handleSubmit, setValue, setError, formState: { errors, isDirty, isSubmitting } } = form;
  const values = useWatch({ control }) as ProductFormValues;
  const category = categories.find((c) => c.id === values.category);
  const errorCount = countErrors(errors);
  const cls = (bad: unknown) => cn("input", !!bad && "input-invalid");

  // navigate after a successful save, once the form is clean (so the unsaved-changes guard lets us go)
  useEffect(() => {
    if (leaving && !isDirty) navigate("/admin/products");
  }, [leaving, isDirty, navigate]);

  const onSubmit = handleSubmit(
    async (v) => {
      try {
        const saved = await save.mutateAsync({ id: product?.id ?? "new", input: toProductInput(v, library, product) });
        toast.success(t(product ? "{name} saved. It's live in the storefront." : "{name} created. It's live in the storefront.", { name: saved.name }));
        form.reset(toFormValues(saved, library));
        setLeaving(true);
      } catch (err) {
        if (isApiError(err) && err.reason === "ID_TAKEN") setError("name", { message: err.message });
        else if (!applyApiErrors(err, setError, ["name", "category", "subcategory", "images", "compareAt"])) toastError(err);
        window.scrollTo(0, 0);
      }
    },
    () => window.scrollTo(0, 0),
  );

  return (
    <div>
      <PageHeader title={t("Products")} />
      <form onSubmit={onSubmit} noValidate className="space-y-5">
        <UnsavedChangesGuard when={isDirty && !leaving} />
        <div className="flex flex-wrap items-center justify-between gap-2">
          <Link to="/admin/products" className="text-sm text-muted-foreground hover:text-brand-700">← {t("All products")}</Link>
          <p className="text-sm font-semibold">{product ? `${t("Editing")} ${product.id}${product.builtIn ? ` (${t("demo catalogue")})` : ""}` : t("New product")}</p>
        </div>
        {errorCount > 0 && <div role="alert" className="rounded-xl border border-red-200 bg-red-50 p-3 text-sm text-red-700">{t("Please fix {n} field(s) below.", { n: errorCount })}</div>}
        <div className="grid gap-5 xl:grid-cols-[1fr_16rem]">
          <div className="min-w-0 space-y-5">
            <Card title={t("Basic information")}>
              <div className="grid gap-4 sm:grid-cols-2">
                <Input label={t("Product name (English)")} required className="sm:col-span-2" error={errors.name?.message}>
                  <input className={cls(errors.name)} placeholder="e.g. Fresh Pomfret | Ikan Bawal" aria-invalid={!!errors.name} {...register("name")} />
                </Input>
                <Input label={t("Name in 中文")}><input className="input" placeholder="e.g. 新鲜鲳鱼" {...register("nameZh")} /></Input>
                <Input label={t("Name in Bahasa Melayu")}><input className="input" placeholder="e.g. Ikan Bawal Segar" {...register("nameMs")} /></Input>
                <Input label={t("Category")} required error={errors.category?.message}>
                  <select className={cls(errors.category)} {...register("category", { onChange: () => setValue("subcategory", "", { shouldDirty: true }) })}>
                    {categories.map((c) => <option key={c.id} value={c.id}>{c.label}</option>)}
                  </select>
                </Input>
                <Input label={t("Subcategory")} required error={errors.subcategory?.message}>
                  <select className={cls(errors.subcategory)} {...register("subcategory")}>
                    <option value="">{t("Choose…")}</option>
                    {category?.subcategories.map((s) => <option key={s.id} value={s.id}>{s.label}</option>)}
                  </select>
                </Input>
              </div>
            </Card>

            <Card title={t("Product photos")}>
              <PhotosField images={values.images ?? []} setValue={setValue} error={errors.images?.message} />
            </Card>

            <Card title={t("Description")}>
              <div className="space-y-3">
                <Input label={t("English")}><textarea rows={2} className="input h-auto py-2" {...register("description")} /></Input>
                <div className="grid gap-3 sm:grid-cols-2">
                  <Input label="中文"><textarea rows={2} className="input h-auto py-2" {...register("descZh")} /></Input>
                  <Input label="Bahasa Melayu"><textarea rows={2} className="input h-auto py-2" {...register("descMs")} /></Input>
                </div>
              </div>
            </Card>

            <Card title={t("Pricing, sizes & stock")}>
              <SizesField control={control} register={register} errors={errors} mode={values.mode} />
              <div className="mt-4 grid gap-4 sm:grid-cols-2">
                <Input label={t("Compare-at price (RM)")} error={errors.compareAt?.message} hint={t("Was-price for the first size. Puts it in Weekly Deals.")}>
                  <input type="number" step="0.01" inputMode="decimal" placeholder={t("Optional")} className={cls(errors.compareAt)} {...register("compareAt")} />
                </Input>
                <label className="flex h-10 items-center gap-2 text-sm sm:mt-6">
                  <input type="checkbox" className="size-4 accent-brand-600" {...register("isNew")} /> {t("Show in New Arrival")}
                </label>
              </div>
            </Card>

            <Card title={t("Details")}>
              <div className="grid gap-4 sm:grid-cols-2">
                <Input label={t("Origin")}><input className="input" placeholder="e.g. Local coast" {...register("origin")} /></Input>
                <Input label={t("Storage")}><input className="input" placeholder="e.g. Keep chilled 0–4 °C" {...register("storage")} /></Input>
                <Input label={t("Shelf life")}><input className="input" placeholder="e.g. 2 days" {...register("shelfLife")} /></Input>
                <Input label={t("Packing")}><input className="input" placeholder="e.g. Chilled tray" {...register("packing")} /></Input>
                <Input label={t("Tags (comma separated)")} className="sm:col-span-2">
                  <input className="input" placeholder={t("e.g. Wild Caught, Non-GMO (blank = category defaults)")} {...register("tags")} />
                </Input>
              </div>
            </Card>

            <Card title={t("Product options (after size)")}>
              <p className="text-xs text-muted-foreground">
                {t("Category › Subcategory › Product › Sizes ›")} <strong>{t("options")}</strong>. {t("Tick what this product offers and set the extra price per item (0 = free). Cutting Type: the shopper picks one. Packaging and Sauces: optional add-ons.")}
              </p>
              <OptionsField library={library} values={values} register={register} setValue={setValue} errors={errors} />
              <p className="mt-3 text-xs text-muted-foreground">
                {t("Need a new group (e.g. Marinade) or to remove options?")} <Link to="/admin/options" className="font-semibold text-brand-700 underline">{t("Manage product options")}</Link>
              </p>
            </Card>
          </div>

          <aside className="space-y-3 xl:sticky xl:top-20 xl:self-start">
            <Card title={t("Storefront preview")}><PreviewCard values={values} /></Card>
            <button type="submit" className="btn btn-primary btn-block" disabled={isSubmitting || save.isPending}>{product ? t("Save changes") : t("Create product")}</button>
            <Link to="/admin/products" className="block text-center text-sm text-muted-foreground hover:underline">{t("Cancel")}</Link>
          </aside>
        </div>
      </form>
    </div>
  );
}

function countErrors(errors: FieldErrors<ProductFormValues>): number {
  let n = 0;
  const walk = (e: unknown) => {
    if (!e || typeof e !== "object") return;
    if ("message" in e && typeof (e as { message?: unknown }).message === "string" && "type" in e) n++;
    else for (const v of Object.values(e as Record<string, unknown>)) if (v && typeof v === "object" && !(v instanceof HTMLElement)) walk(v);
  };
  walk(errors);
  return n;
}

// ---------------------------------------------------------------- photos
function PhotosField({ images, setValue, error }: { images: string[]; setValue: UseFormSetValue<ProductFormValues>; error?: string }) {
  const { t } = useI18n();
  const set = (next: string[]) => setValue("images", next, { shouldDirty: true, shouldValidate: !!error });
  return (
    <>
      <p className="card-sub -mt-2 mb-3">{t("JPG, PNG or WebP. The first photo is the main one shown on product cards. Up to {n} photos.", { n: MAX_PHOTOS })}</p>
      <ul className="grid grid-cols-2 gap-3 sm:grid-cols-4">
        {images.map((src, i) => (
          <li key={`${i}-${src.slice(-24)}`} className={cn("relative flex flex-col overflow-hidden rounded-xl border bg-white", i === 0 && "border-brand-600 ring-1 ring-brand-600")}>
            <div className="aspect-square p-2"><img src={src} alt={t("Photo {n}", { n: i + 1 })} className="size-full object-contain" /></div>
            {i === 0 && <span className="absolute top-2 left-2 rounded bg-brand-600 px-1.5 py-0.5 text-[10px] font-bold text-white">{t("Main")}</span>}
            <div className="flex border-t text-[11px] font-semibold">
              {i > 0 ? (
                <button type="button" className="flex-1 py-1.5 text-brand-700 hover:bg-brand-50" onClick={() => set([src, ...images.filter((_, k) => k !== i)])}>{t("Make main")}</button>
              ) : (
                <span className="flex-1 py-1.5 text-center text-muted-foreground">{t("Main photo")}</span>
              )}
              <button type="button" aria-label={t("Remove photo {n}", { n: i + 1 })} className="border-l px-3 py-1.5 text-destructive hover:bg-red-50" onClick={() => set(images.filter((_, k) => k !== i))}>
                {t("Remove")}
              </button>
            </div>
          </li>
        ))}
        {images.length < MAX_PHOTOS && (
          <li><ImageDrop max={MAX_PHOTOS - images.length} invalid={!!error} onUploaded={(urls) => set([...images, ...urls].slice(0, MAX_PHOTOS))} /></li>
        )}
      </ul>
      {error && <p className="field-error mt-2" role="alert">{error}</p>}
    </>
  );
}

// ---------------------------------------------------------------- sizes (sold by weight / fixed sizes)
function SizesField({ control, register, errors, mode }: { control: Control<ProductFormValues>; register: UseFormRegister<ProductFormValues>; errors: FieldErrors<ProductFormValues>; mode: ProductFormValues["mode"] }) {
  const { t } = useI18n();
  const tiers = useFieldArray({ control, name: "tiers" });
  const fixed = useFieldArray({ control, name: "fixed" });
  const cls = (bad: unknown) => cn("input", !!bad && "input-invalid");
  const MODES: [ProductFormValues["mode"], string, string][] = [
    ["weight", t("Sold by weight"), t("Price for a starting weight; sizes in 50 g steps (up to 20 options). Add more price points for bulk prices.")],
    ["fixed", t("Fixed sizes / packs"), t("Up to {n} sizes, e.g. 1 pack, Small (600 g), Large (16/20)", { n: MAX_ROWS })],
  ];
  return (
    <>
      <div className="flex flex-wrap gap-2" role="radiogroup" aria-label={t("How is it sold?")}>
        {MODES.map(([m, title, desc]) => (
          <label key={m} className="flex flex-1 cursor-pointer items-start gap-2 rounded-xl border p-3 has-[:checked]:border-brand-600 has-[:checked]:bg-brand-50">
            <input type="radio" value={m} className="mt-1 accent-brand-600" {...register("mode")} />
            <span><span className="block text-sm font-semibold">{title}</span><span className="block text-xs text-muted-foreground">{desc}</span></span>
          </label>
        ))}
      </div>
      {mode === "weight" ? (
        <div className="mt-4">
          <div className="grid gap-4 sm:grid-cols-4">
            <Input label={t("Starting weight (g)")} required hint={t("Smallest size sold")} error={errors.baseWeight?.message}>
              <input type="number" step="50" min="50" className={cls(errors.baseWeight)} {...register("baseWeight")} />
            </Input>
            <Input label={t("Price (RM)")} required hint={t("For the starting weight")} error={errors.basePrice?.message}>
              <input type="number" step="0.01" min="0" inputMode="decimal" className={cls(errors.basePrice)} {...register("basePrice")} />
            </Input>
            <Input label={t("Size options")} required hint={t("In 50 g steps, up to 20")} error={errors.options?.message}>
              <input type="number" min="1" className={cls(errors.options)} {...register("options")} />
            </Input>
            <Input label={t("Stock per option")} required hint={t("Units available")} error={errors.stock?.message}>
              <input type="number" min="0" className={cls(errors.stock)} {...register("stock")} />
            </Input>
          </div>
          <div className="mt-4 rounded-xl bg-muted/60 p-3">
            <p className="text-xs font-semibold">{t("More price points")} <span className="font-normal text-muted-foreground">{t("(optional, e.g. 1 kg for RM35.50 as a bulk price. Weights in between are priced smoothly.)")}</span></p>
            <div className="mt-2 space-y-2">
              {tiers.fields.map((f, i) => {
                const e = errors.tiers?.[i];
                return (
                  <div key={f.id} className="grid items-start gap-2 sm:grid-cols-[1fr_1fr_1fr_auto]">
                    <Input label={t("Weight {n} (g)", { n: i + 2 })} required error={e?.g?.message}><input type="number" step="50" min="50" className={cls(e?.g)} {...register(`tiers.${i}.g`)} /></Input>
                    <Input label={t("Price (RM)")} required error={e?.price?.message}><input type="number" step="0.01" min="0" className={cls(e?.price)} {...register(`tiers.${i}.price`)} /></Input>
                    <Input label={t("Stock")} required error={e?.stock?.message}><input type="number" min="0" className={cls(e?.stock)} {...register(`tiers.${i}.stock`)} /></Input>
                    <button type="button" className="btn btn-ghost mt-6 text-destructive hover:bg-red-50" aria-label={t("Remove weight {n}", { n: i + 2 })} onClick={() => tiers.remove(i)}>✕ {t("Remove")}</button>
                  </div>
                );
              })}
            </div>
            {tiers.fields.length < MAX_ROWS - 1 && (
              <button type="button" className="btn btn-secondary btn-sm mt-2" onClick={() => tiers.append({ g: "", price: "", stock: "" }, { shouldFocus: true })}>+ {t("Add price point")}</button>
            )}
          </div>
        </div>
      ) : (
        <div className="mt-4 space-y-2">
          {fixed.fields.map((f, i) => {
            const e = errors.fixed?.[i];
            return (
              <div key={f.id} className="grid items-start gap-2 sm:grid-cols-[2fr_1fr_1fr_auto]">
                <Input label={t("Size {n} label", { n: i + 1 })} required={i === 0} error={e?.label?.message}>
                  <input className={cls(e?.label)} placeholder={i === 0 ? "e.g. 1 pack" : "e.g. Large (800 g)"} {...register(`fixed.${i}.label`)} />
                </Input>
                <Input label={t("Price (RM)")} required={i === 0} error={e?.price?.message}><input type="number" step="0.01" className={cls(e?.price)} {...register(`fixed.${i}.price`)} /></Input>
                <Input label={t("Stock")} required={i === 0} error={e?.stock?.message}><input type="number" min="0" className={cls(e?.stock)} {...register(`fixed.${i}.stock`)} /></Input>
                {fixed.fields.length > 1 ? (
                  <button type="button" className="btn btn-ghost mt-6 text-destructive hover:bg-red-50" aria-label={t("Remove size {n}", { n: i + 1 })} onClick={() => fixed.remove(i)}>✕ {t("Remove")}</button>
                ) : <span className="hidden sm:block sm:w-[6.5rem]" />}
              </div>
            );
          })}
          {fixed.fields.length < MAX_ROWS && (
            <button type="button" className="btn btn-secondary btn-sm" onClick={() => fixed.append({ label: "", price: "", stock: "" }, { shouldFocus: true })}>+ {t("Add size")}</button>
          )}
        </div>
      )}
    </>
  );
}

// ---------------------------------------------------------------- options
function OptionsField({ library, values, register, setValue, errors }: {
  library: OptionGroup[]; values: ProductFormValues; register: UseFormRegister<ProductFormValues>; setValue: UseFormSetValue<ProductFormValues>; errors: FieldErrors<ProductFormValues>;
}) {
  const { t } = useI18n();
  const saveLibrary = useSaveOptionLibrary();
  const [quick, setQuick] = useState<Record<string, { label: string; price: string }>>({});
  const rows = values.optionRows ?? [];
  let priceError: string | undefined;
  rows.forEach((g, gi) => g.choices.forEach((_, ci) => (priceError ??= errors.optionRows?.[gi]?.choices?.[ci]?.price?.message)));

  // "+ Add option": adds it to the shared list and ticks it on this product, keeping everything typed in the form.
  const quickAdd = (gi: number) => {
    const g = library[gi];
    const q = quick[g.id] ?? { label: "", price: "" };
    const label = q.label.trim();
    if (!label) return toast.error(t("Option name is required."));
    if (label.length > 40) return toast.error(t("Option name must be 40 characters or fewer."));
    const clash = library.find((x) => x.choices.some((c) => c.label.toLowerCase() === label.toLowerCase()));
    if (clash) return toast.error(t("“{label}” already exists in {group}.", { label, group: clash.label }));
    const price = q.price.trim() === "" ? 0 : Number(q.price);
    if (!(price >= 0 && price <= 999)) return toast.error(t("Price must be between RM0 and RM999."));
    const next = library.map((x) => (x.id === g.id ? { ...x, choices: [...x.choices, { label, price: Math.round(price * 100) / 100 }] } : x));
    saveLibrary.mutate(next.map(({ id, label: l, type, choices }) => ({ id, label: l, type, choices: choices.map((c) => ({ label: c.label, price: c.price })) })), {
      onSuccess: () => {
        setValue(`optionRows.${gi}.choices`, [...(rows[gi]?.choices ?? []), { label, on: true, price: String(price) }], { shouldDirty: true });
        setQuick((s) => ({ ...s, [g.id]: { label: "", price: "" } }));
        toast.success(t("{label} added to {group}.", { label, group: g.label }));
      },
    });
  };

  return (
    <>
      {priceError && <p className="field-error mt-1" role="alert">{priceError}</p>}
      <div className="mt-3 space-y-4">
        {library.map((g, gi) => (
          <fieldset key={g.id} className="min-w-0 rounded-xl border p-3">
            <legend className="px-1 text-sm font-semibold">
              {g.label} <span className="text-xs font-normal text-muted-foreground">· {g.type === "single" ? t("shopper chooses 1") : t("optional add-ons")}</span>
            </legend>
            <div className="grid gap-2 sm:grid-cols-2 2xl:grid-cols-3">
              {(rows[gi]?.choices ?? []).map((c, ci) => (
                <div key={c.label} className="flex min-w-0 items-center gap-2 rounded-lg border px-2.5 py-1.5 has-[:checked]:border-brand-600 has-[:checked]:bg-brand-50">
                  <label className="flex min-w-0 flex-1 cursor-pointer items-center gap-2 text-sm">
                    <input type="checkbox" className="size-4 shrink-0 accent-brand-600" {...register(`optionRows.${gi}.choices.${ci}.on`)} />
                    <span className="truncate" title={c.label}>{c.label}</span>
                  </label>
                  <span className="shrink-0 text-xs text-muted-foreground">+RM</span>
                  <input type="number" step="0.01" min="0" aria-label={t("{label} price (RM)", { label: c.label })} className="input h-8 w-16 shrink-0 px-2" {...register(`optionRows.${gi}.choices.${ci}.price`)} />
                </div>
              ))}
              {!(rows[gi]?.choices ?? []).length && <p className="text-xs text-muted-foreground">{t("No options yet.")}</p>}
            </div>
            <div className="mt-3 flex flex-wrap items-center gap-2 border-t pt-3">
              <input
                className="input min-w-0 flex-1 sm:max-w-xs"
                maxLength={40}
                placeholder={t("New {group} option", { group: g.label.toLowerCase() })}
                aria-label={t("New {group} option", { group: g.label })}
                value={quick[g.id]?.label ?? ""}
                onChange={(e) => setQuick((s) => ({ ...s, [g.id]: { label: e.target.value, price: s[g.id]?.price ?? "" } }))}
                onKeyDown={(e) => e.key === "Enter" && (e.preventDefault(), quickAdd(gi))}
              />
              <span className="text-xs text-muted-foreground">+RM</span>
              <input
                className="input w-20"
                type="number"
                step="0.01"
                min="0"
                placeholder="0.00"
                aria-label={t("New {group} option price (RM)", { group: g.label })}
                value={quick[g.id]?.price ?? ""}
                onChange={(e) => setQuick((s) => ({ ...s, [g.id]: { label: s[g.id]?.label ?? "", price: e.target.value } }))}
              />
              <button type="button" className="btn btn-secondary btn-sm" disabled={saveLibrary.isPending} onClick={() => quickAdd(gi)}>+ {t("Add option")}</button>
            </div>
          </fieldset>
        ))}
      </div>
    </>
  );
}

// ---------------------------------------------------------------- preview
function PreviewCard({ values }: { values: ProductFormValues }) {
  const { t } = useI18n();
  const built = buildSizes(values);
  if (Object.keys(built.errors).length || !built.variants.length) return <p className="text-xs text-muted-foreground">{t("Fill in the required fields to see the storefront card.")}</p>;
  const sizes = built.weighed ? expandWeights(built.variants.map((v) => ({ g: v.grams as number, price: v.price, stock: v.stock })), built.maxOptions) : built.variants;
  const first = sizes[0];
  const compare = Number(values.compareAt) > first.price ? Number(values.compareAt) : null;
  const out = sizes.every((v) => !(v.stock > 0));
  return (
    <div>
      <div className="pointer-events-none max-w-[13rem] select-none" aria-label={t("Product card preview")}>
        <div className="overflow-hidden rounded-xl border bg-white">
          <div className="relative">
            <ProductImage src={values.images?.[0]} alt="" className="aspect-square w-full p-2" />
            {compare ? <span className="absolute top-2 left-2 rounded bg-deal px-1.5 text-[10px] font-bold text-white">-{Math.round(((compare - first.price) / compare) * 100)}%</span> : null}
            {values.isNew && <span className="absolute top-2 right-2 rounded bg-brand-600 px-1.5 text-[10px] font-bold text-white">{t("New")}</span>}
          </div>
          <div className="space-y-1 p-2.5">
            <p className="line-clamp-2 text-sm font-semibold">{values.name || t("New product")}</p>
            <p className="text-xs text-muted-foreground">{first.label}</p>
            <Price value={first.price} compareAt={compare} className="text-sm" />
            {out && <p className="text-xs font-semibold text-destructive">{t("Out of stock")}</p>}
          </div>
        </div>
      </div>
      <p className="mt-3 text-xs text-muted-foreground">
        {t("{n} size option(s)", { n: sizes.length })}: {sizes.slice(0, 4).map((v) => `${v.label} ${formatRM(v.price)}`).join(" · ")}{sizes.length > 4 ? " …" : ""}
      </p>
    </div>
  );
}
