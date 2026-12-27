/*
 * Google / GitHub sign-in. Live mode: authorization-code flow (redirect to the provider, back to /login?code=&state=,
 * then auth.social exchanges the code on the server). Mock mode: a consent dialog stands in for the provider and
 * produces a mock code that the mock API understands.
 */
import type { SocialProvider } from "./api";

export const isMockApi = () => import.meta.env.VITE_API_MODE === "mock";

const STATE_KEY = "dm.oauthState";

export const PROVIDER_LABEL: Record<SocialProvider, string> = { google: "Google", github: "GitHub" };

const CLIENT_IDS: Record<SocialProvider, string | undefined> = {
  google: import.meta.env.VITE_GOOGLE_CLIENT_ID as string | undefined,
  github: import.meta.env.VITE_GITHUB_CLIENT_ID as string | undefined,
};

export const redirectUri = () => `${window.location.origin}/login`;

/** Builds the provider's authorization URL and remembers state + next for the return trip; null if not configured. */
export function providerAuthUrl(provider: SocialProvider, next: string): string | null {
  const clientId = CLIENT_IDS[provider];
  if (!clientId) return null;
  const state = crypto.randomUUID();
  try {
    sessionStorage.setItem(STATE_KEY, JSON.stringify({ state, provider, next }));
  } catch {
    return null;
  }
  const q = new URLSearchParams({ client_id: clientId, redirect_uri: redirectUri(), state });
  if (provider === "google") {
    q.set("response_type", "code");
    q.set("scope", "openid email profile");
    q.set("prompt", "select_account");
    return `https://accounts.google.com/o/oauth2/v2/auth?${q}`;
  }
  q.set("scope", "read:user user:email");
  return `https://github.com/login/oauth/authorize?${q}`;
}

/** On /login?code=&state=: the matching provider and next path, or null if the state doesn't match (CSRF guard). */
export function consumeOAuthReturn(state: string | null): { provider: SocialProvider; next: string } | null {
  try {
    const raw = sessionStorage.getItem(STATE_KEY);
    sessionStorage.removeItem(STATE_KEY);
    if (!raw || !state) return null;
    const saved = JSON.parse(raw) as { state: string; provider: SocialProvider; next: string };
    return saved.state === state ? { provider: saved.provider, next: saved.next } : null;
  } catch {
    return null;
  }
}

/** Mock-mode code for the mock API's auth.social handler. */
export const mockProviderCode = (provider: SocialProvider, email: string, name: string) =>
  ["mock", provider, encodeURIComponent(email.trim()), encodeURIComponent(name.trim())].join(":");
