import { loadEnv } from "vite";
import { defineConfig } from "vitest/config";
import react from "@vitejs/plugin-react";
import tailwindcss from "@tailwindcss/vite";
import path from "node:path";

// Modes:
//   npm run dev       → mock API (MSW in the browser, data from the prototype), no backend needed
//   npm run dev:live  → real API: /v1 is proxied to the Spring Cloud Gateway (VITE_GATEWAY_URL, default :8080)
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), "");
  return {
    plugins: [react(), tailwindcss()],
    resolve: { alias: { "@": path.resolve(import.meta.dirname, "src") } },
    server: {
      port: 5173,
      proxy: {
        "/v1": { target: env.VITE_GATEWAY_URL || "http://localhost:8080", changeOrigin: true },
      },
    },
    build: {
      sourcemap: true,
      rollupOptions: {
        output: {
          manualChunks(id) {
            if (id.includes("node_modules/recharts") || id.includes("node_modules/d3-")) return "charts";
            if (id.includes("node_modules/react") || id.includes("node_modules/scheduler")) return "react";
            if (id.includes("node_modules/@tanstack")) return "query";
            return undefined;
          },
        },
      },
    },
    test: {
      environment: "jsdom",
      globals: true,
      setupFiles: ["./src/test/setup.ts"],
      css: false,
    },
  };
});
