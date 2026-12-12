import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5273,
    strictPort: true,
    proxy: Object.fromEntries(
      ["/api", "/oauth2", "/login", "/actuator"].map((path) => [
        path,
        {
          target: process.env.API_PROXY_TARGET ?? "http://localhost:8280",
          changeOrigin: false,
        },
      ]),
    ),
  },
});
