import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter, Route, Routes } from "react-router";
import { ApiError } from "@/api/errors";
import { sessionStore } from "@/api/session";
import type { Session } from "@/api/types";
import { AuthProvider } from "@/auth/AuthProvider";
import { I18nProvider } from "@/i18n";
import LoginPage from "./pages/LoginPage";

const { api } = vi.hoisted(() => ({ api: vi.fn() }));
vi.mock("@/api/client", () => ({ api, apiPage: vi.fn(), apiBlob: vi.fn() }));

const session: Session & { isNewUser: boolean } = {
  user: { id: "usr_1001", name: "John Daily", email: "dailymart@gmail.com", phone: "0102486720", lang: "en" },
  token: "t", refreshToken: "r", expiresAt: new Date(Date.now() + 864e5).toISOString(), admin: false, isNewUser: false,
};

function renderLogin(url = "/login?next=%2Faccount%2Forders") {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={qc}>
      <I18nProvider>
        <AuthProvider>
          <MemoryRouter initialEntries={[url]}>
            <Routes>
              <Route path="/login" element={<LoginPage />} />
              <Route path="/account/orders" element={<p>My orders page</p>} />
            </Routes>
          </MemoryRouter>
        </AuthProvider>
      </I18nProvider>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  api.mockReset();
  sessionStore.set(null);
});
afterEach(() => sessionStore.set(null));

describe("LoginPage", () => {
  it("shows INVALID_CREDENTIALS on the password field and stays logged out", async () => {
    api.mockRejectedValueOnce(new ApiError({ status: 401, code: "UNAUTHENTICATED", reason: "INVALID_CREDENTIALS", message: "Enter a valid password" }));
    const user = userEvent.setup();
    renderLogin();
    await user.type(screen.getByLabelText("Email"), "dailymart@gmail.com");
    await user.type(screen.getByLabelText("Password"), "wrongpassword");
    await user.click(screen.getByRole("button", { name: "Continue" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("Enter a valid password");
    expect(screen.getByLabelText("Password")).toHaveAttribute("aria-invalid", "true");
    expect(api).toHaveBeenCalledWith("auth.login", { body: { email: "dailymart@gmail.com", password: "wrongpassword" } });
    expect(sessionStore.get()).toBeNull();
  });

  it("validates before calling the API", async () => {
    const user = userEvent.setup();
    renderLogin();
    await user.type(screen.getByLabelText("Email"), "not-an-email");
    await user.click(screen.getByRole("button", { name: "Continue" }));
    expect(await screen.findByText("Enter a valid email address")).toBeInTheDocument();
    expect(screen.getByText("Password is required at least 8 characters")).toBeInTheDocument();
    expect(api).not.toHaveBeenCalled();
  });

  it("logs in with a mobile OTP and returns to ?next=", async () => {
    api.mockImplementation(async (key: string) => {
      if (key === "auth.otpRequest") return { sent: true, resendAfterSeconds: 30, expiresInSeconds: 300, codeLength: 4 };
      if (key === "auth.otpVerify") return session;
      throw new Error(`unexpected ${key}`);
    });
    const user = userEvent.setup();
    renderLogin();
    await user.click(screen.getByRole("button", { name: "Log in with mobile number instead" }));
    await user.type(screen.getByLabelText("Mobile number"), "10-248 6720");
    await user.click(screen.getByRole("button", { name: "Request OTP" }));

    expect(api).toHaveBeenCalledWith("auth.otpRequest", { body: { phone: "+60102486720" } });
    // like the prototype, the number stays on the form and the code field appears under it
    const code = await screen.findByLabelText("Enter the OTP code");
    expect(screen.getByLabelText("Mobile number")).toHaveValue("10-248 6720");
    expect(screen.getByText(/Resend code in 0:/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Verify" }));
    expect(await screen.findByText("Verification code is required")).toBeInTheDocument();
    await user.type(code, "1234");
    await user.click(screen.getByRole("button", { name: "Verify" }));

    await waitFor(() => expect(api).toHaveBeenCalledWith("auth.otpVerify", { body: { phone: "+60102486720", code: "1234" } }));
    expect(await screen.findByText("My orders page")).toBeInTheDocument();
    expect(sessionStore.get()?.token).toBe("t");
  });

  it("shows a wrong OTP code under the code field", async () => {
    api.mockImplementation(async (key: string) => {
      if (key === "auth.otpRequest") return { sent: true, resendAfterSeconds: 30, expiresInSeconds: 300, codeLength: 4 };
      throw new ApiError({ status: 400, reason: "OTP_INVALID", message: "Your verification code is incorrect", fields: { code: "Your verification code is incorrect" } });
    });
    const user = userEvent.setup();
    renderLogin("/login?mode=phone");
    await user.type(screen.getByLabelText("Mobile number"), "0102486720");
    await user.click(screen.getByRole("button", { name: "Request OTP" }));
    await user.type(await screen.findByLabelText("Enter the OTP code"), "9999");
    await user.click(screen.getByRole("button", { name: "Verify" }));
    expect(await screen.findByText("Your verification code is incorrect")).toBeInTheDocument();
    expect(sessionStore.get()).toBeNull();
  });
});
