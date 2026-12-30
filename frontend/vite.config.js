import { defineConfig, loadEnv } from "vite";
import react from "@vitejs/plugin-react";

export default defineConfig(({ mode }) => {
  const { GATEWAY_URL } = loadEnv(mode, process.cwd(), "GATEWAY_");
  return {
    plugins: [react()],
    server: GATEWAY_URL ? { proxy: { "/api": GATEWAY_URL, "/ws": { target: GATEWAY_URL, ws: true } } } : {},
  };
});
