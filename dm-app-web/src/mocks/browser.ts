import { setupWorker } from "msw/browser";
import { handlers } from "./handlers";

/** Starts the mock API (MSW service worker). Only loaded when VITE_API_MODE=mock. */
export async function startMockApi() {
  const worker = setupWorker(...handlers);
  // anything without a handler (images, fonts, Vite) goes to the network untouched
  await worker.start({ onUnhandledFrame: "bypass", quiet: true });
  console.info("%c[DailyMarket] Mock API on: data comes from the prototype, nothing is sent to a server.", "color:#098080");
}
