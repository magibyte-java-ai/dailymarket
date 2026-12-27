import { useState, type ReactNode } from "react";
import { Link, useNavigate, useSearchParams } from "react-router";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { toast } from "sonner";
import type { Category } from "@/api/types";
import { ConfirmButton, PageHeader } from "@/components/admin/parts";
import { ErrorState, LoadingBlock } from "@/components/common/states";
import { errorMessage, isApiError } from "@/api/errors";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { useAddSubcategory, useAdminCategories, useDeleteCategory, useDeleteSubcategory, useSaveCategory } from "../api";
import { applyApiErrors, RequirePerm, toastError, usePageTitle } from "../components/common";

const ICONS = ["🐟", "🦐", "🦀", "🦑", "🐚", "🍗", "🥩", "🥬", "🥕", "🍅", "🥚", "🍄", "🧀", "🍞", "🧊", "📦"];
const count = (c: Category) => c.subcategories.reduce((s, x) => s + (x.productCount ?? 0), 0);

export default function CategoriesAdminPage() {
  return (
    <RequirePerm perm="catalog">
      <Categories />
    </RequirePerm>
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

function Categories() {
  const { t } = useI18n();
  usePageTitle(t("Categories"));
  const [params] = useSearchParams();
  const categories = useAdminCategories();
  const editId = params.get("edit");
  const creating = params.get("view") === "new";

  if (categories.isPending) return <LoadingBlock />;
  if (categories.error) return <ErrorState error={categories.error} onRetry={() => void categories.refetch()} />;
  const list = categories.data ?? [];
  const editing = editId ? list.find((c) => c.id === editId) : undefined;

  return (
    <div>
      <PageHeader title={t("Categories")} />
      {creating ? (
        <CategoryForm key="new" />
      ) : editId ? (
        editing ? (
          <CategoryForm key={editing.id} category={editing} />
        ) : (
          <p className="text-muted-foreground">{t("Category not found.")} <Link to="/admin/categories" className="text-brand-700 underline">{t("Back to categories")}</Link></p>
        )
      ) : (
        <CategoryList list={list} />
      )}
    </div>
  );
}

function CategoryList({ list }: { list: Category[] }) {
  const { t } = useI18n();
  const del = useDeleteCategory();
  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm text-muted-foreground">{t(list.length === 1 ? "{n} category. Changes show in the shop menu, filters and product form straight away." : "{n} categories. Changes show in the shop menu, filters and product form straight away.", { n: list.length })}</p>
        <Link to="/admin/categories?view=new" className="btn btn-primary">+ {t("New category")}</Link>
      </div>
      <div className="overflow-x-auto rounded-xl border bg-white">
        <table className="w-full text-left text-sm">
          <thead className="bg-muted/60 text-xs text-muted-foreground uppercase">
            <tr>
              <th className="px-4 py-2 font-medium">{t("Icon")}</th>
              <th className="px-4 py-2 font-medium">{t("Name / ID")}</th>
              <th className="px-4 py-2 font-medium">{t("Subcategories")}</th>
              <th className="px-4 py-2 font-medium">{t("Products")}</th>
              <th className="px-4 py-2"><span className="sr-only">{t("Actions")}</span></th>
            </tr>
          </thead>
          <tbody>
            {list.map((c) => {
              const n = count(c);
              return (
                <tr key={c.id} className="border-t">
                  <td className="px-4 py-3 text-2xl" aria-hidden>{c.emoji}</td>
                  <td className="px-4 py-3"><span className="font-semibold">{c.label}</span><span className="block font-mono text-xs text-muted-foreground">{c.id}</span></td>
                  <td className="px-4 py-3">
                    <div className="flex flex-wrap gap-1">{c.subcategories.map((s) => <span key={s.id} className="rounded-full bg-muted px-2 py-0.5 text-xs">{s.label}</span>)}</div>
                  </td>
                  <td className="px-4 py-3 text-xs">{t(n === 1 ? "{n} product" : "{n} products", { n })}</td>
                  <td className="px-4 py-3 text-right text-xs whitespace-nowrap">
                    <Link to={`/admin/categories?edit=${encodeURIComponent(c.id)}`} className="font-semibold text-brand-700 hover:underline">{t("Edit")}</Link>
                    {n ? (
                      <span className="ml-3 text-muted-foreground" title={t("Move its products to another category first")}>{t("Delete")}</span>
                    ) : (
                      <ConfirmButton
                        className="ml-3 text-destructive hover:underline"
                        title={t("Delete {name}?", { name: c.label })}
                        description={t("This category has no products, so nothing is lost. Its subcategories are removed too.")}
                        confirmLabel={t("Delete")}
                        onConfirm={() => del.mutate(c.id, { onSuccess: () => toast.success(t("{name} deleted.", { name: c.label })) })}
                      >
                        {t("Delete")}
                      </ConfirmButton>
                    )}
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
    </div>
  );
}

const schema = z.object({
  label: z.string().trim().min(1, "Category name is required.").max(40, "Category name must be 40 characters or fewer."),
  emoji: z.string().max(4),
  subcategories: z.string(),
});
type Values = z.infer<typeof schema>;

function CategoryForm({ category }: { category?: Category }) {
  const { t } = useI18n();
  const navigate = useNavigate();
  const save = useSaveCategory();
  const { register, handleSubmit, setValue, setError, formState: { errors } } = useForm<Values>({
    resolver: zodResolver(category ? schema : schema.refine((v) => v.subcategories.split("\n").some((s) => s.trim()), { path: ["subcategories"], message: "Add at least one subcategory. Products need one." })),
    defaultValues: { label: category?.label ?? "", emoji: category?.emoji ?? "📦", subcategories: "" },
  });
  const onSubmit = handleSubmit((v) =>
    save.mutate(
      { id: category?.id ?? "new", input: { label: v.label, emoji: v.emoji, ...(category ? {} : { subcategories: v.subcategories.split("\n").map((s) => s.trim()).filter(Boolean) }) } },
      {
        onSuccess: (c) => {
          toast.success(t(category ? "{name} saved." : "{name} added.", { name: c.label }));
          navigate("/admin/categories");
        },
        onError: (err) => {
          if (isApiError(err) && err.reason === "NAME_TAKEN") setError("label", { message: err.message });
          else if (!applyApiErrors(err, setError, ["label", "emoji", "subcategories"])) toastError(err);
        },
      },
    ),
  );
  return (
    <div className="space-y-5">
      <form onSubmit={onSubmit} noValidate className="space-y-5">
        <Link to="/admin/categories" className="text-sm text-muted-foreground hover:text-brand-700">← {t("All categories")}</Link>
        <div className="grid gap-5 lg:grid-cols-[1fr_18rem]">
          <Card title={category ? t("Edit {name}", { name: category.label }) : t("New category")}>
            <div className="grid gap-4 sm:grid-cols-2">
              <label className="field sm:col-span-2">
                <span className="field-label">{t("Category name *")}</span>
                <input maxLength={40} placeholder="e.g. Seafood Snacks" className={cn("input", errors.label && "input-invalid")} {...register("label")} />
                {errors.label && <span className="field-error" role="alert">{errors.label.message}</span>}
              </label>
              <label className="field">
                <span className="field-label">{t("Icon (emoji)")}</span>
                <input maxLength={4} className="input" {...register("emoji")} />
              </label>
              <div>
                <span className="mb-1 block text-xs font-semibold">{t("Quick pick")}</span>
                <div className="flex flex-wrap gap-1">
                  {ICONS.map((i) => (
                    <button key={i} type="button" className="size-9 rounded-lg border text-lg hover:bg-muted" aria-label={t("Use {icon} as the icon", { icon: i })} onClick={() => setValue("emoji", i, { shouldDirty: true })}>{i}</button>
                  ))}
                </div>
              </div>
              {!category && (
                <label className="field sm:col-span-2">
                  <span className="field-label">{t("Subcategories * (one per line)")}</span>
                  <textarea rows={4} placeholder={"Fish balls\nFish cakes"} className={cn("input h-auto py-2", errors.subcategories && "input-invalid")} {...register("subcategories")} />
                  {errors.subcategories && <span className="field-error" role="alert">{errors.subcategories.message}</span>}
                </label>
              )}
            </div>
          </Card>
          <aside className="space-y-3 lg:sticky lg:top-20 lg:self-start">
            <button className="btn btn-primary btn-block" disabled={save.isPending}>{category ? t("Save category") : t("Create category")}</button>
            <Link to="/admin/categories" className="block text-center text-sm text-muted-foreground hover:underline">{t("Cancel")}</Link>
          </aside>
        </div>
      </form>
      {category && <SubcategoryList category={category} />}
    </div>
  );
}

/** Subcategories are managed on their own form so each one can be added or removed directly. */
function SubcategoryList({ category }: { category: Category }) {
  const { t } = useI18n();
  const add = useAddSubcategory();
  const del = useDeleteSubcategory();
  const [label, setLabel] = useState("");
  const submit = () =>
    add.mutate(
      { categoryId: category.id, label },
      {
        onSuccess: (s) => {
          toast.success(t("{name} added to {cat}.", { name: s.label, cat: category.label }));
          setLabel("");
        },
        onError: (e) => toast.error(isApiError(e) ? (e.fields.label ?? e.message) : errorMessage(e)),
      },
    );
  return (
    <Card title={t("Subcategories")}>
      <ul className="divide-y">
        {category.subcategories.map((s) => {
          const n = s.productCount ?? 0;
          return (
            <li key={s.id} className="flex items-center justify-between gap-3 py-2 text-sm">
              <span className="font-semibold">{s.label} <span className="text-xs font-normal text-muted-foreground">· {t(n === 1 ? "{n} product" : "{n} products", { n })}</span></span>
              {n ? (
                <span className="text-xs text-muted-foreground">{t("In use")}</span>
              ) : category.subcategories.length <= 1 ? (
                <span className="text-xs text-muted-foreground">{t("Last one")}</span>
              ) : (
                <ConfirmButton className="text-xs font-semibold text-destructive hover:underline" disabled={del.isPending} title={t("Remove {name}?", { name: s.label })} confirmLabel={t("Remove")} onConfirm={() => del.mutate({ categoryId: category.id, subId: s.id }, { onSuccess: () => toast.success(t("{name} removed.", { name: s.label })) })}>
                  {t("Remove")}
                </ConfirmButton>
              )}
            </li>
          );
        })}
      </ul>
      <form className="mt-4 flex flex-wrap items-end gap-2" onSubmit={(e) => { e.preventDefault(); submit(); }}>
        <label className="field flex-1 text-sm">
          <span className="field-label">{t("Add subcategory")}</span>
          <input required maxLength={40} className="input" value={label} onChange={(e) => setLabel(e.target.value)} />
        </label>
        <button className="btn btn-secondary" disabled={add.isPending}>{t("Add")}</button>
      </form>
    </Card>
  );
}
