/** Temporary page body used while a feature is being built. */
export function PagePlaceholder({ title }: { title: string }) {
  return (
    <div className="mx-auto max-w-3xl px-4 py-16 text-center">
      <p className="text-lg font-bold">{title}</p>
      <p className="mt-1 text-sm text-muted-foreground">This page is being built.</p>
    </div>
  );
}
