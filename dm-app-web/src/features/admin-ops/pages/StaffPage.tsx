import { useState, type FormEvent } from "react";
import { toast } from "sonner";
import { errorMessage } from "@/api/errors";
import { ConfirmButton } from "@/components/admin/parts";
import { ErrorState, LoadingBlock } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { formatDateTime } from "@/lib/format";
import { useAuditLog, useDeleteRole, useDeleteStaff, useRoles, useSaveRole, useSaveStaff, useStaff } from "../api";
import { AdminTitle, SectionCard, useDocumentTitle } from "../components/common";
import { Guard } from "../components/Guard";
import type { Role, RolesView, StaffMember } from "../types";

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

/** "Staff & audit log" (prototype admin-ops.js staff): Team, Roles & permissions, Audit log. */
export default function StaffPage() {
  const { t } = useI18n();
  useDocumentTitle(t("Staff & audit log"));
  return (
    <div className="space-y-6">
      <AdminTitle>{t("Staff & audit log")}</AdminTitle>
      <Guard perm="settings">
        <StaffAndRoles />
      </Guard>
    </div>
  );
}

function StaffAndRoles() {
  const { t } = useI18n();
  const staff = useStaff();
  const roles = useRoles();
  if (staff.isLoading || roles.isLoading) return <LoadingBlock />;
  if (staff.error || roles.error || !staff.data || !roles.data) {
    return <div className="card"><ErrorState error={staff.error ?? roles.error} onRetry={() => { void staff.refetch(); void roles.refetch(); }} /></div>;
  }
  return (
    <div className="space-y-4">
      <SectionCard title={t("Team")}>
        <ul className="divide-y divide-stone-100">
          {staff.data.map((s) => <StaffRow key={`${s.id}-${s.role}`} s={s} roles={roles.data.roles} />)}
        </ul>
        <InviteForm roles={roles.data.roles} />
      </SectionCard>
      <SectionCard title={t("Roles & permissions")}>
        <p className="card-sub -mt-2 mb-3">{t("Tick what each role can do, rename roles, or add your own. The Owner always has full access. Changes apply straight away to everyone with that role.")}</p>
        <Matrix key={JSON.stringify(roles.data.roles)} data={roles.data} />
        <AddRole roles={roles.data.roles} />
      </SectionCard>
      <AuditCard />
    </div>
  );
}

// ------------------------------------------------------------------ team

function StaffRow({ s, roles }: { s: StaffMember; roles: Role[] }) {
  const { t } = useI18n();
  const save = useSaveStaff();
  const del = useDeleteStaff();
  const [role, setRole] = useState(s.role);
  const owner = roles.find((r) => r.id === s.role)?.locked ?? false;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    save.mutate({ id: s.id, name: s.name, email: s.email, role }, { onSuccess: () => toast.success(t("Staff member saved.")), onError: (err) => toast.error(errorMessage(err)) });
  };

  return (
    <li className="flex flex-wrap items-center justify-between gap-2 py-2">
      <span className="text-sm"><strong>{s.name}</strong> · {s.email}</span>
      <form onSubmit={submit} className="flex items-center gap-2">
        <select className="input h-8 w-auto text-xs" value={role} disabled={owner} onChange={(e) => setRole(e.target.value)} aria-label={t("Role for {name}", { name: s.name })}>
          {roles.filter((r) => owner || !r.locked).map((r) => <option key={r.id} value={r.id}>{r.label}</option>)}
        </select>
        {!owner && (
          <>
            <button className="btn btn-outline btn-sm" disabled={save.isPending}>{t("Save")}</button>
            <ConfirmButton className="btn btn-ghost btn-sm text-rose-600" title={t("Remove {name}?", { name: s.name })} description={t("They lose access to the admin console straight away.")} confirmLabel={t("Remove")} disabled={del.isPending}
              onConfirm={() => del.mutate(s.id, { onSuccess: () => toast.success(t("Staff member removed.")) })}>
              {t("Remove")}
            </ConfirmButton>
          </>
        )}
      </form>
    </li>
  );
}

function InviteForm({ roles }: { roles: Role[] }) {
  const { t } = useI18n();
  const save = useSaveStaff();
  const choices = roles.filter((r) => !r.locked);
  const [name, setName] = useState("");
  const [email, setEmail] = useState("");
  const [role, setRole] = useState(choices[0]?.id ?? "");

  const submit = (e: FormEvent) => {
    e.preventDefault();
    if (!name.trim() || !EMAIL.test(email.trim())) return void toast.error(t("Enter a name and a valid e-mail."));
    save.mutate({ id: "new", name: name.trim(), email: email.trim(), role }, {
      onSuccess: (s) => {
        toast.success(t("Invite sent to {email}.", { email: s.email }));
        setName("");
        setEmail("");
      },
      onError: (err) => toast.error(errorMessage(err)),
    });
  };

  return (
    <form onSubmit={submit} noValidate className="form-row mt-4 border-t border-stone-100 pt-4 sm:grid-cols-[1fr_1fr_10rem_auto]">
      <label className="field">
        <span className="field-label">{t("Name")}</span>
        <input className="input" value={name} onChange={(e) => setName(e.target.value)} />
      </label>
      <label className="field">
        <span className="field-label">{t("E-mail")}</span>
        <input className="input" type="email" value={email} onChange={(e) => setEmail(e.target.value)} />
      </label>
      <label className="field">
        <span className="field-label">{t("Role")}</span>
        <select className="input" value={role} onChange={(e) => setRole(e.target.value)}>
          {choices.map((r) => <option key={r.id} value={r.id}>{r.label}</option>)}
        </select>
      </label>
      <div className="field">
        <span className="field-label">&nbsp;</span>
        <button className="btn btn-primary" disabled={save.isPending}>{t("Invite")}</button>
      </div>
    </form>
  );
}

// ------------------------------------------------------------------ roles & permissions

function Matrix({ data }: { data: RolesView }) {
  const { t } = useI18n();
  const save = useSaveRole();
  const del = useDeleteRole();
  const [draft, setDraft] = useState<Record<string, { label: string; permissions: string[] }>>(() =>
    Object.fromEntries(data.roles.map((r) => [r.id, { label: r.label, permissions: [...r.permissions] }])),
  );

  const toggle = (id: string, perm: string, on: boolean) =>
    setDraft((d) => ({ ...d, [id]: { ...d[id], permissions: on ? [...d[id].permissions, perm] : d[id].permissions.filter((p) => p !== perm) } }));

  // prototype: one Save for every role (renames + ticks); the owner is never changed
  const saveAll = async (e: FormEvent) => {
    e.preventDefault();
    try {
      for (const r of data.roles.filter((x) => !x.locked)) {
        const label = draft[r.id].label.trim();
        const renamed = !!label && label !== r.label;
        const ticked = [...draft[r.id].permissions].sort().join() !== [...r.permissions].sort().join();
        if (renamed || ticked) await save.mutateAsync({ id: r.id, label: renamed ? label : undefined, permissions: ticked ? draft[r.id].permissions : undefined });
      }
      toast.success(t("Permissions saved. They apply straight away."));
    } catch {
      /* the mutation cache already shows the error */
    }
  };

  return (
    <form onSubmit={(e) => void saveAll(e)} className="overflow-x-auto">
      <table className="min-w-full text-sm">
        <thead>
          <tr>
            <th className="py-2 pr-3 text-left align-bottom text-xs font-semibold text-stone-500">{t("Permission")}</th>
            {data.roles.map((r) => (
              <th key={r.id} className="px-2 py-2 align-bottom">
                <div className="flex flex-col items-center gap-1">
                  {r.locked ? (
                    <>
                      <span className="text-xs font-semibold">{r.label}</span>
                      <span className="text-[10px] font-normal text-stone-400">🔒 {t("full access")}</span>
                    </>
                  ) : (
                    <>
                      <input className="input h-8 w-32 text-center text-xs font-semibold" maxLength={30} value={draft[r.id].label}
                        onChange={(e) => setDraft((d) => ({ ...d, [r.id]: { ...d[r.id], label: e.target.value } }))} aria-label={t("Role name")} />
                      <span className="text-[10px] font-normal text-stone-500">
                        {t("{n} staff", { n: r.staffCount })}
                        {r.staffCount === 0 && (
                          <>
                            {" · "}
                            <ConfirmButton className="text-rose-600 hover:underline" title={t("Delete the {role} role?", { role: r.label })} confirmLabel={t("Delete")} disabled={del.isPending}
                              onConfirm={() => del.mutate(r.id, { onSuccess: () => toast.success(t("{role} deleted.", { role: r.label })) })}>
                              {t("delete")}
                            </ConfirmButton>
                          </>
                        )}
                      </span>
                    </>
                  )}
                </div>
              </th>
            ))}
          </tr>
        </thead>
        <tbody className="divide-y divide-stone-100">
          {data.permissions.map((p) => (
            <tr key={p.id}>
              <td className="py-2 pr-3 text-xs">{t(p.label)}</td>
              {data.roles.map((r) => (
                <td key={r.id} className="px-2 text-center">
                  <input type="checkbox" className="size-4 accent-brand-600" checked={r.locked || draft[r.id].permissions.includes(p.id)} disabled={r.locked}
                    onChange={(e) => toggle(r.id, p.id, e.target.checked)} aria-label={`${draft[r.id]?.label ?? r.label}: ${t(p.label)}`} />
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
      <div className="mt-3 flex justify-end">
        <button className="btn btn-primary" disabled={save.isPending}>{t("Save roles & permissions")}</button>
      </div>
    </form>
  );
}

function AddRole({ roles }: { roles: Role[] }) {
  const { t } = useI18n();
  const save = useSaveRole();
  const [label, setLabel] = useState("");
  const [copy, setCopy] = useState("");
  return (
    <form
      className="form-row mt-4 border-t border-stone-100 pt-4 sm:grid-cols-[1fr_1fr_auto]"
      noValidate
      onSubmit={(e) => {
        e.preventDefault();
        if (!label.trim()) return void toast.error(t("Give the role a name."));
        save.mutate({ id: "new", label: label.trim(), copyFrom: copy || undefined, permissions: [] }, {
          onSuccess: (r) => { toast.success(t("{role} added. Tick its permissions below.", { role: r.label })); setLabel(""); setCopy(""); },
        });
      }}
    >
      <label className="field">
        <span className="field-label">{t("New role")}</span>
        <input className="input" maxLength={30} value={label} onChange={(e) => setLabel(e.target.value)} placeholder={t("e.g. Driver dispatcher")} />
      </label>
      <label className="field">
        <span className="field-label">{t("Start with the permissions of")}</span>
        <select className="input" value={copy} onChange={(e) => setCopy(e.target.value)}>
          <option value="">{t("Nothing (tick them after)")}</option>
          {roles.filter((r) => !r.locked).map((r) => <option key={r.id} value={r.id}>{r.label}</option>)}
        </select>
      </label>
      <div className="field">
        <span className="field-label">&nbsp;</span>
        <button className="btn btn-secondary" disabled={save.isPending}>{t("+ Add role")}</button>
      </div>
    </form>
  );
}

// ------------------------------------------------------------------ audit log

function AuditCard() {
  const { t, lang } = useI18n();
  const audit = useAuditLog({ page: 1, pageSize: 100, sort: "at,desc" });
  return (
    <SectionCard title={t("Audit log")}>
      {audit.isLoading ? <LoadingBlock /> : audit.error || !audit.data ? (
        <ErrorState error={audit.error} onRetry={() => void audit.refetch()} />
      ) : (
        <ul className="max-h-96 divide-y divide-stone-100 overflow-y-auto text-xs">
          {audit.data.items.map((a) => (
            <li key={a.id} className="flex flex-wrap justify-between gap-2 py-1.5">
              <span><strong>{a.staff}</strong> · {a.action}{a.detail ? <> · <span className="text-stone-500">{a.detail}</span></> : null}</span>
              <span className="text-stone-400">{formatDateTime(a.at, lang)}</span>
            </li>
          ))}
        </ul>
      )}
    </SectionCard>
  );
}
