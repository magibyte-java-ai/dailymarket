/**
 * Every non-2xx response becomes an ApiError. The backend (and the mock API) answer with RFC 7807 problem
 * details: { type, title, status, detail, code, reason, fields, traceId }.
 *   code   – VALIDATION_FAILED, UNAUTHENTICATED, FORBIDDEN, NOT_FOUND, CONFLICT, BUSINESS_RULE, RATE_LIMITED…
 *   reason – the specific rule: OUT_OF_STOCK, PROMO_USED_UP, SLOT_FULL, OVER_REFUND…
 *   fields – per-field validation messages, ready for react-hook-form's setError.
 */
export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly reason: string;
  readonly fields: Record<string, string>;
  readonly traceId?: string;

  constructor(init: { status: number; code?: string; reason?: string; message: string; fields?: Record<string, string>; traceId?: string }) {
    super(init.message);
    this.name = "ApiError";
    this.status = init.status;
    this.code = init.code ?? statusCode(init.status);
    this.reason = init.reason ?? this.code;
    this.fields = init.fields ?? {};
    this.traceId = init.traceId;
  }

  is(reason: string) {
    return this.reason === reason || this.code === reason;
  }

  static async fromResponse(res: Response): Promise<ApiError> {
    let body: Record<string, unknown> = {};
    try {
      body = await res.json();
    } catch {
      /* not JSON */
    }
    // also accept the prototype's legacy shape { error: { code, message, fields } }
    const legacy = (body.error ?? null) as Record<string, unknown> | null;
    return new ApiError({
      status: res.status,
      code: (body.code ?? legacy?.code) as string | undefined,
      reason: (body.reason ?? legacy?.code) as string | undefined,
      message: String(body.detail ?? legacy?.message ?? body.title ?? res.statusText ?? "Request failed"),
      fields: (body.fields ?? legacy?.fields) as Record<string, string> | undefined,
      traceId: body.traceId as string | undefined,
    });
  }

  static network(err: unknown): ApiError {
    return new ApiError({
      status: 0, code: "NETWORK", reason: "NETWORK",
      message: err instanceof DOMException && err.name === "AbortError" ? "The request timed out." : "Can't reach DailyMarket. Check your connection.",
    });
  }
}

function statusCode(status: number) {
  return ({ 400: "VALIDATION_FAILED", 401: "UNAUTHENTICATED", 403: "FORBIDDEN", 404: "NOT_FOUND", 409: "CONFLICT",
    410: "GONE", 422: "BUSINESS_RULE", 429: "RATE_LIMITED", 503: "SERVICE_UNAVAILABLE" } as Record<number, string>)[status] ?? "SERVER_ERROR";
}

export const isApiError = (e: unknown): e is ApiError => e instanceof ApiError;

/** A message that is safe to show in a toast. */
export function errorMessage(e: unknown): string {
  if (isApiError(e)) return e.message;
  if (e instanceof Error) return e.message;
  return "Something went wrong.";
}
