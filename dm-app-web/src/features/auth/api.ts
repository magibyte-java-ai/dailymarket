/* Auth hooks: e-mail login, mobile OTP, Google / GitHub, password reset. Every login ends in useAuth().signIn(session). */
import { useMutation } from "@tanstack/react-query";
import { api } from "@/api/client";
import type { Session } from "@/api/types";

export type SocialProvider = "google" | "github";

/** Login endpoints answer with a Session; isNewUser is true when the account was just created. */
export type LoginResult = Session & { isNewUser?: boolean };

export interface OtpRequestResult {
  sent: boolean;
  resendAfterSeconds: number;
  expiresInSeconds: number;
  codeLength?: number;
}

export interface PasswordResetResult {
  sent: boolean;
  /** mock mode only: the link the e-mail would contain */
  demoResetUrl?: string;
}

// Forms show their own errors (fields / INVALID_CREDENTIALS), so these mutations are silent.
export const useLogin = () =>
  useMutation({ mutationFn: (body: { email: string; password: string }) => api<LoginResult>("auth.login", { body }), meta: { silent: true } });

export const useOtpRequest = () =>
  useMutation({ mutationFn: (phone: string) => api<OtpRequestResult>("auth.otpRequest", { body: { phone } }), meta: { silent: true } });

export const useOtpVerify = () =>
  useMutation({ mutationFn: (body: { phone: string; code: string }) => api<LoginResult>("auth.otpVerify", { body }), meta: { silent: true } });

export const useSocialLogin = () =>
  useMutation({
    mutationFn: ({ provider, code, redirectUri }: { provider: SocialProvider; code: string; redirectUri?: string }) =>
      api<LoginResult>("auth.social", { params: { provider }, body: { code, redirectUri } }),
    meta: { silent: true },
  });

export const usePasswordReset = () =>
  useMutation({ mutationFn: (email: string) => api<PasswordResetResult>("auth.passwordReset", { body: { email } }), meta: { silent: true } });

export const usePasswordSet = () =>
  useMutation({
    mutationFn: (body: { resetToken: string; password: string }) => api<{ updated: boolean }>("auth.passwordSet", { body }),
    meta: { silent: true },
  });
