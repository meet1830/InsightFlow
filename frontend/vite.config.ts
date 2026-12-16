import { createLogger } from "vite";
import { defineConfig } from "vitest/config";
import { fileURLToPath } from "node:url";
import react from "@vitejs/plugin-react";
import tailwind from "@tailwindcss/vite";
const logger = createLogger();
const logError = logger.error.bind(logger);
logger.error = (message, options) => {
  if (message.includes("/api/callback/"))
    logError("OIDC callback proxy failed");
  else logError(message, options);
};
export default defineConfig({
  customLogger: logger,
  plugins: [react(), tailwind()],
  resolve: { alias: { "@": fileURLToPath(new URL("./src", import.meta.url)) } },
  server: {
    strictPort: true,
    proxy: {
      "/api": {
        target: "http://127.0.0.1:8080",
        rewrite: (path) =>
          path.replace(/^\/api\/health(?=\?|$)/, "/actuator/health"),
      },
    },
  },
  test: { environment: "jsdom" },
});
