import { createContext, useCallback, useContext, useEffect, useMemo, useSyncExternalStore, type ReactNode } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { api } from "@/api/client";
import { cartIdStore, sessionStore } from "@/api/session";
import type { Session, User } from "@/api/types";

interface AuthValue {
  session: Session | null;
  user: User | null;
  isLoggedIn: boolean;
  isAdmin: boolean;
  /** Staff permission check ("*" = everything). */
  can: (permission: string) => boolean;
  /** Store a session returned by any login endpoint (password, OTP, social, staff). */
  signIn: (session: Session) => void;
  signOut: () => Promise<void>;
  updateUser: (patch: Partial<User>) => void;
}

const AuthContext = createContext<AuthValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const session = useSyncExternalStore(sessionStore.subscribe, sessionStore.get, sessionStore.get);

  // expired and no refresh token → drop the session
  useEffect(() => {
    if (session && !session.refreshToken && new Date(session.expiresAt).getTime() < Date.now()) sessionStore.set(null);
  }, [session]);

  const signIn = useCallback(
    (s: Session) => {
      sessionStore.set(s);
      // the customer's account cart replaces the guest cart (the backend merges the guest lines into it)
      void queryClient.invalidateQueries();
    },
    [queryClient],
  );

  const signOut = useCallback(async () => {
    try {
      if (sessionStore.get()) await api("auth.logout", { body: { refreshToken: sessionStore.get()?.refreshToken } });
    } catch {
      /* logging out locally is enough */
    }
    sessionStore.set(null);
    cartIdStore.set(null);
    queryClient.clear();
  }, [queryClient]);

  const updateUser = useCallback((patch: Partial<User>) => {
    const s = sessionStore.get();
    if (s) sessionStore.set({ ...s, user: { ...s.user, ...patch } });
  }, []);

  const value = useMemo<AuthValue>(() => {
    const perms = session?.user.permissions ?? [];
    return {
      session,
      user: session?.user ?? null,
      isLoggedIn: !!session,
      isAdmin: !!session?.admin,
      can: (p) => !!session?.admin && (perms.includes("*") || perms.includes(p)),
      signIn,
      signOut,
      updateUser,
    };
  }, [session, signIn, signOut, updateUser]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthValue {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error("useAuth must be used inside <AuthProvider>");
  return ctx;
}
