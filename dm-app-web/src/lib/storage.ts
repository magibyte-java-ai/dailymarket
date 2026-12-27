/** localStorage that never throws (private mode, blocked storage) and is JSON-typed. */
export const storage = {
  get<T>(key: string, fallback: T): T {
    try {
      const raw = localStorage.getItem(key);
      return raw == null ? fallback : (JSON.parse(raw) as T);
    } catch {
      return fallback;
    }
  },
  set(key: string, value: unknown) {
    try {
      localStorage.setItem(key, JSON.stringify(value));
    } catch {
      /* ignore */
    }
  },
  remove(key: string) {
    try {
      localStorage.removeItem(key);
    } catch {
      /* ignore */
    }
  },
};

export const KEYS = {
  session: "dm.session",
  cartId: "dm.cartId",
  lang: "dm.lang",
  location: "dm.location",
  recentSearches: "dm.recentSearches",
  cookieConsent: "dm.cookieConsent",
  deviceId: "dm.deviceId",
} as const;
