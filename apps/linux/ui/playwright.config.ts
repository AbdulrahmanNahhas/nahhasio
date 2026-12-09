import { defineConfig } from "@playwright/test";
if (process.env.NAHHASIO_UI_SCREENSHOTS === "1" || process.env.NAHHASIO_MEDIA_SCREENSHOTS === "1")
  throw new Error("Synthetic test screenshots are disabled; review Shadow's real local catalog.");
const executablePath = process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH;
const developmentTest = process.env.NAHHASIO_BROWSER_DEVELOPMENT_TEST === "1";
const port = developmentTest ? 23110 : Number(process.env.NAHHASIO_UI_TEST_PORT ?? 23111);
if (!Number.isInteger(port) || port < 1024 || port > 65535)
  throw new Error("NAHHASIO_UI_TEST_PORT must be a local port between 1024 and 65535.");
const output = `.playwright-build/${port}`;
const baseURL = `http://127.0.0.1:${port}`;
export default defineConfig({
  testDir: "./tests",
  fullyParallel: true,
  workers: 2,
  use: {
    baseURL,
    launchOptions: executablePath ? { executablePath } : undefined,
  },
  webServer: {
    command: developmentTest
      ? `pnpm exec vite --host 127.0.0.1 --port ${port} --strictPort`
      : `pnpm routes:generate && pnpm exec tsc --noEmit && pnpm exec vite build --outDir ${output} && pnpm exec vite preview --outDir ${output} --host 127.0.0.1 --port ${port} --strictPort`,
    url: baseURL,
    reuseExistingServer: developmentTest && !process.env.CI,
  },
});
