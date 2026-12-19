import { defineConfig } from "vitest/config";
import { fileURLToPath } from "node:url";
import react from "@vitejs/plugin-react";
import tailwind from "@tailwindcss/vite";
export default defineConfig({
  plugins: [react(), tailwind()],
  resolve: { alias: { "@": fileURLToPath(new URL("./src", import.meta.url)) } },
  server: {
    strictPort: true,
    proxy: {
      "/oauth2": "http://127.0.0.1:8080",
      "/login": "http://127.0.0.1:8080",
      "/api": {
        target: "http://127.0.0.1:8080",
        rewrite: (path) =>
          path.replace(/^\/api\/health(?=\?|$)/, "/actuator/health"),
      },
    },
  },
  test: { environment: "jsdom" },
});
