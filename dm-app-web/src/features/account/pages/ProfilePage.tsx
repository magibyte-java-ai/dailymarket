import { useEffect, useRef, useState, type ReactNode } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { Link, useNavigate, useSearchParams } from "react-router";
import { ChevronLeft, Pencil } from "lucide-react";
import { toast } from "sonner";
import { errorMessage, isApiError } from "@/api/errors";
import { useAuth } from "@/auth/AuthProvider";
import { ErrorState, LoadingBlock, Spinner } from "@/components/common/states";
import { Dialog, DialogContent, DialogDescription, DialogTitle } from "@/components/ui/dialog";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";
import { useAddresses, useDataExport, useDeleteAccount, useMe, usePoints, useSaveConsents, useUpdateMe, useWallet } from "../api";
import { AccountHeader, addressText } from "../components/parts";
import { applyFieldErrors, useDocumentTitle } from "../hooks";
import { editEmailSchema, editNameSchema, editPhoneSchema, passwordChangeSchema, type PasswordChangeValues } from "../schemas";
import type { Me } from "../types";

type EditField = "name" | "email" | "phone" | "password";
const EDIT_FIELDS: EditField[] = ["name", "email", "phone", "password"];

/**
 * My Details (prototype account.js detailsSection + customer-ext.js privacyBlock): name, e-mail, password, mobile and
 * preferred address, each with an edit page (?edit=name|email|phone|password); then privacy (marketing consent,
 * download my data, delete my account).
 */
export default function ProfilePage() {
  const { t } = useI18n();
  const [params] = useSearchParams();
  const raw = params.get("edit");
  const editing = EDIT_FIELDS.find((f) => f === raw) ?? null;
  useDocumentTitle(t("My Details"));
  const me = useMe();

  if (me.isPending) return <LoadingBlock />;
  if (me.isError) return <ErrorState error={me.error} onRetry={() => void me.refetch()} />;
  if (editing) return <EditPage field={editing} me={me.data} />;
  return (
    <>
      <AccountHeader title="My Details" />
      <DetailsList me={me.data} />
      <PrivacyBlock me={me.data} />
    </>
  );
}

function DetailsList({ me }: { me: Me }) {
  const { t } = useI18n();
  const { data: addresses } = useAddresses();
  const pref = addresses?.find((a) => a.preferred);
  const row = (key: EditField, label: string, value: ReactNode) => (
    <li className="flex items-start justify-between gap-3 py-3">
      <div>
        <p className="text-[11px] text-stone-500">{label}</p>
        <p className="text-sm font-semibold">{value}</p>
      </div>
      <Link to={`?edit=${key}`} aria-label={t("Edit {label}", { label })} className="flex size-8 items-center justify-center rounded-full text-stone-500 hover:bg-white">
        <Pencil className="size-4" />
      </Link>
    </li>
  );
  return (
    <ul className="divide-y divide-stone-200">
      {row("name", t("Full Name"), me.name || "—")}
      {row("email", t("Email Address"), me.email || "—")}
      {row("password", t("Password"), me.hasPassword === false ? t("Not set") : "••••••••••")}
      {row("phone", t("Mobile Number"), me.phone || "—")}
      <li className="flex items-start justify-between gap-3 py-3">
        <div>
          <p className="text-[11px] text-stone-500">{t("Preferred Delivery Address")}</p>
          <p className="text-sm font-semibold">
            {pref ? (
              <>
                {pref.label}
                <br />
                <span className="font-normal text-stone-700">{addressText(pref)}</span>
              </>
            ) : (
              t("No address yet")
            )}
          </p>
        </div>
        <Link to="/account/addresses" className="btn btn-link btn-sm shrink-0">{t("Manage addresses")}</Link>
      </li>
    </ul>
  );
}

/* ---------------- edit pages (prototype account.js editHtml: #/account/edit?field=…) ---------------- */

function EditFrame({ children }: { children: ReactNode }) {
  const { t } = useI18n();
  return (
    <div className="mx-auto max-w-md py-2">
      <Link to="/account/profile" className="btn btn-ghost btn-sm -ml-3 mb-2"><ChevronLeft className="size-4" /> {t("Back")}</Link>
      <div className="card p-0">{children}</div>
    </div>
  );
}

function EditPage({ field, me }: { field: EditField; me: Me }) {
  if (field === "password") return <PasswordEdit hasPassword={me.hasPassword !== false} />;
  return <SingleFieldEdit key={field} field={field} me={me} />;
}

const SINGLE: Record<Exclude<EditField, "password">, { title: string; label: string; type: string; auto: string; schema: typeof editNameSchema }> = {
  name: { title: "Enter your full name", label: "Full name", type: "text", auto: "name", schema: editNameSchema },
  email: { title: "Enter your email address", label: "Email address", type: "email", auto: "email", schema: editEmailSchema },
  phone: { title: "Enter your mobile number", label: "Mobile number", type: "tel", auto: "tel", schema: editPhoneSchema },
};

function SingleFieldEdit({ field, me }: { field: Exclude<EditField, "password">; me: Me }) {
  const { t } = useI18n();
  const navigate = useNavigate();
  const update = useUpdateMe();
  const cfg = SINGLE[field];
  const { register, handleSubmit, setError, formState: { errors } } = useForm<{ value: string }>({
    resolver: zodResolver(cfg.schema),
    defaultValues: { value: me[field] ?? "" },
  });
  const submit = handleSubmit(({ value }) =>
    update.mutate({ name: { name: value }, email: { email: value }, phone: { phone: value } }[field], {
      onSuccess: () => {
        toast.success(t("Details updated."));
        navigate("/account/profile");
      },
      onError: (e) => setError("value", { message: isApiError(e) && e.fields[field] ? e.fields[field] : errorMessage(e) }),
    }),
  );
  const err = errors.value?.message;
  return (
    <EditFrame>
      <form onSubmit={submit} noValidate className="p-6">
        <h2 className="text-lg font-bold">{t(cfg.title)}</h2>
        <div className="mt-4">
          <label className="field">
            <span className="field-label">{t(cfg.label)}</span>
            <input type={cfg.type} autoComplete={cfg.auto} autoFocus className={cn("input", err && "input-invalid")} aria-invalid={!!err} {...register("value")} />
          </label>
          {err && <p className="mt-1 text-xs text-rose-600" role="alert">{t(err)}</p>}
        </div>
        <div className="h-24" />
        <button className="btn btn-primary btn-block mt-6" disabled={update.isPending}>
          {update.isPending && <Spinner className="text-white" />} {t("Save")}
        </button>
      </form>
    </EditFrame>
  );
}

function PasswordEdit({ hasPassword }: { hasPassword: boolean }) {
  const { t } = useI18n();
  const navigate = useNavigate();
  const update = useUpdateMe();
  const { register, handleSubmit, setError, formState: { errors } } = useForm<PasswordChangeValues>({
    resolver: zodResolver(passwordChangeSchema),
    defaultValues: { currentPassword: "", password: "", confirm: "" },
  });
  const submit = handleSubmit(({ currentPassword, password }) =>
    update.mutate(
      { currentPassword: hasPassword ? currentPassword : undefined, password },
      {
        onSuccess: () => {
          toast.success(t("Details updated."));
          navigate("/account/profile");
        },
        onError: (e) => {
          if (isApiError(e) && applyFieldErrors(e.fields, setError, ["currentPassword", "password"] as const)) return;
          setError("password", { message: errorMessage(e) });
        },
      },
    ),
  );
  const input = (name: keyof PasswordChangeValues, label: string, auto: string, first = false) => (
    <div>
      <label className="field">
        <span className="field-label">{label}</span>
        <input type="password" autoComplete={auto} autoFocus={first} className={cn("input", errors[name] && "input-invalid")} aria-invalid={!!errors[name]} {...register(name)} />
      </label>
      {errors[name] && <p className="mt-1 text-xs text-rose-600" role="alert">{t(errors[name]?.message ?? "")}</p>}
    </div>
  );
  return (
    <EditFrame>
      <form onSubmit={submit} noValidate className="space-y-3 p-6">
        <h2 className="text-lg font-bold">{t("Change password")}</h2>
        {hasPassword && input("currentPassword", t("Current password"), "current-password", true)}
        {input("password", t("New password"), "new-password", !hasPassword)}
        {input("confirm", t("Confirm new password"), "new-password")}
        <div className="h-8" />
        <button className="btn btn-primary btn-block mt-6" disabled={update.isPending}>
          {update.isPending && <Spinner className="text-white" />} {t("Save")}
        </button>
      </form>
    </EditFrame>
  );
}

/* ---------------- privacy (prototype customer-ext.js privacyBlock) ---------------- */

function PrivacyBlock({ me }: { me: Me }) {
  const { t } = useI18n();
  const save = useSaveConsents();
  const [deleting, setDeleting] = useState(false);
  return (
    <section className="card mt-4" aria-labelledby="privacy-title">
      <h2 id="privacy-title" className="card-title">{t("Privacy")}</h2>
      <p className="card-sub">
        {t("Under PDPA you can change these anytime.")} <Link to="/pages/privacy" className="text-brand-700 underline">{t("Privacy policy")}</Link>
      </p>
      <label className="mt-3 flex items-start gap-2 text-sm">
        <input
          type="checkbox"
          className="mt-1 size-4 accent-brand-600"
          checked={!!me.consents?.marketing}
          disabled={save.isPending}
          onChange={(e) => {
            const marketing = e.target.checked;
            save.mutate({ pdpa: true, marketing }, { onSuccess: () => toast.success(marketing ? t("You'll receive offers. You can stop anytime.") : t("You won't receive offers.")) });
          }}
        />
        <span>{t("Send me offers, recipes and new arrivals (e-mail / WhatsApp)")}</span>
      </label>
      <div className="mt-4 flex flex-wrap gap-2 border-t border-stone-100 pt-4">
        <DownloadDataButton />
        <button type="button" className="btn btn-ghost btn-sm text-rose-600 hover:bg-rose-50 hover:text-rose-700" onClick={() => setDeleting(true)}>
          {t("Delete my account")}
        </button>
      </div>
      {deleting && <DeleteAccountDialog hasPassword={me.hasPassword !== false} onClose={() => setDeleting(false)} />}
    </section>
  );
}

/** "Download my data": account.export is prepared on the server; the file downloads as soon as it is ready. */
function DownloadDataButton() {
  const { t } = useI18n();
  const [requested, setRequested] = useState(false);
  const exp = useDataExport(requested);
  const done = useRef(false);
  useEffect(() => {
    if (!requested || done.current) return;
    if (exp.isError) {
      toast.error(errorMessage(exp.error));
      setRequested(false);
      return;
    }
    if (exp.data?.status === "ready" && exp.data.url) {
      done.current = true;
      const a = document.createElement("a");
      a.href = exp.data.url;
      a.download = "dailymarket-my-data.json";
      a.click();
      toast.success(t("Your data was downloaded."));
      setRequested(false);
    }
  }, [requested, exp.data, exp.isError, exp.error, t]);
  const busy = requested && !exp.isError;
  return (
    <button
      type="button"
      className="btn btn-outline btn-sm"
      disabled={busy}
      onClick={() => {
        done.current = false;
        setRequested(true);
      }}
    >
      {busy && <Spinner />} {t("Download my data")}
    </button>
  );
}

const DELETE_REASONS = ["I don't use it any more", "Privacy concerns", "Too many messages", "Other"];

/** Prototype customer-ext.js confirmDeleteAccount. The API asks for the password again when the account has one. */
function DeleteAccountDialog({ hasPassword, onClose }: { hasPassword: boolean; onClose: () => void }) {
  const { t } = useI18n();
  const { signOut } = useAuth();
  const navigate = useNavigate();
  const del = useDeleteAccount();
  const points = usePoints();
  const wallet = useWallet();
  const [reason, setReason] = useState(DELETE_REASONS[0]);
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);

  const confirm = () => {
    if (hasPassword && !password) return setError(t("Enter your password to confirm."));
    setError(null);
    del.mutate(
      { reason, password: hasPassword ? password : undefined },
      {
        onSuccess: async () => {
          await signOut();
          toast.success(t("Your account was deleted. Order records are kept anonymously for tax purposes."));
          navigate("/", { replace: true });
        },
        onError: (err) => setError(isApiError(err) && err.fields.password ? t(err.fields.password) : errorMessage(err)),
      },
    );
  };

  return (
    <Dialog open onOpenChange={(o) => !o && !del.isPending && onClose()}>
      <DialogContent className="max-w-md">
        <DialogTitle>{t("Delete your account?")}</DialogTitle>
        <DialogDescription>
          {t("This removes your profile, addresses, wishlist, points ({points}) and wallet credit ({wallet}). Order records are kept anonymously for tax law. This can't be undone.", {
            points: points.data?.balance ?? 0,
            wallet: formatRM(wallet.data?.balance ?? 0),
          })}
        </DialogDescription>
        <label className="field">
          <span className="field-label">{t("Why are you leaving? (optional)")}</span>
          <select className="input" value={reason} onChange={(e) => setReason(e.target.value)}>
            {DELETE_REASONS.map((r) => <option key={r} value={r}>{t(r)}</option>)}
          </select>
        </label>
        {hasPassword && (
          <label className="field">
            <span className="field-label">{t("Your password")}</span>
            <input type="password" autoComplete="current-password" className={cn("input", error && "input-invalid")} value={password} onChange={(e) => setPassword(e.target.value)} />
          </label>
        )}
        {error && <p className="field-error" role="alert">{error}</p>}
        <div className="flex justify-end gap-2">
          <button type="button" className="btn btn-outline" onClick={onClose} disabled={del.isPending}>{t("Keep my account")}</button>
          <button type="button" className="btn btn-danger" onClick={confirm} disabled={del.isPending}>
            {del.isPending && <Spinner className="text-white" />} {t("Delete account")}
          </button>
        </div>
      </DialogContent>
    </Dialog>
  );
}
