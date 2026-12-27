import { KEYS, storage } from "@/lib/storage";
import type { Session } from "./types";

/**
 * The login session (access token + refresh token + user). Kept outside React so the HTTP client can read and
 * refresh it; React subscribes through useSession() (auth/AuthProvider).
 *
 * Security note: the refresh token is kept in localStorage so a refresh survives reloads. For production behind
 * a same-site BFF, prefer an HttpOnly cookie; the access token is short-lived (15 min).
 */
type Listener = (s: Session | null) => void;
let current: Session | null = storage.get<Session | null>(KEYS.session, null);
const listeners = new Set<Listener>();

export const sessionStore = {
  get: () => current,
  set(next: Session | null) {
    current = next;
    if (next) storage.set(KEYS.session, next);
    else storage.remove(KEYS.session);
    listeners.forEach((l) => l(next));
  },
  subscribe(l: Listener) {
    listeners.add(l);
    return () => listeners.delete(l);
  },
};

/** Guest cart id from dm-cart-app-service (X-Cart-Id). Logged-in customers use their account cart. */
export const cartIdStore = {
  get: () => storage.get<string | null>(KEYS.cartId, null),
  set: (id: string | null) => (id ? storage.set(KEYS.cartId, id) : storage.remove(KEYS.cartId)),
};

let language = storage.get<string>(KEYS.lang, "en");
export const languageStore = {
  get: () => language,
  set: (l: string) => {
    language = l;
    storage.set(KEYS.lang, l);
  },
};
