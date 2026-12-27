import { isRouteErrorResponse, Link, useRouteError } from "react-router";

/** Shown when a page crashes or fails to load (e.g. a new deploy replaced a code-split chunk). */
export function RouteError() {
  const error = useRouteError();
  const message = isRouteErrorResponse(error) ? `${error.status} ${error.statusText}` : error instanceof Error ? error.message : "Unknown error";
  const chunkFailed = /dynamically imported module|Failed to fetch/i.test(message);
  return (
    <div className="mx-auto flex min-h-[60vh] max-w-md flex-col items-center justify-center gap-3 px-4 text-center">
      <p className="text-4xl">🐟</p>
      <h1 className="text-xl font-bold">{chunkFailed ? "A new version is available" : "Something went wrong"}</h1>
      <p className="text-sm text-muted-foreground">{chunkFailed ? "Reload the page to continue." : message}</p>
      <div className="flex gap-2">
        <button className="btn btn-primary" onClick={() => window.location.reload()}>Reload</button>
        <Link className="btn btn-outline" to="/">Go home</Link>
      </div>
    </div>
  );
}
