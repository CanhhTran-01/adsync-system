import react from "@vitejs/plugin-react";
import { defineConfig } from "vite";

const backend = "http://127.0.0.1:8083";

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5180,
    strictPort: true,
    proxy: {
      "/api": backend,
      "/simulator/": backend,
      "/simulator_1/": backend,
      "/simulator_2/": backend,
    },
  },
});
