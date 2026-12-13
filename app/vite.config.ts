import react from "@vitejs/plugin-react";
import { defineConfig } from "vitest/config";

export default defineConfig({
  // relative asset paths, so the build works in any folder (e.g. GitHub Pages)
  base: "./",
  plugins: [react()],
  build: {
    rolldownOptions: {
      input: { main: "index.html", launch: "launch.html", home: "home.html" },
    },
  },
});
