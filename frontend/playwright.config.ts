import { defineConfig } from "@playwright/test";
export default defineConfig({
  testDir: "tests",
  use: {
    baseURL: "http://127.0.0.1:8093",
    launchOptions: { executablePath: process.env.CHROMIUM_PATH },
  },
  webServer: {
    command:
      "java -jar ../target/nolimit-7.0.0.jar --server.port=8093 --nolimit.key-path=target/test-replay.key",
    url: "http://127.0.0.1:8093/healthz",
    timeout: 60000,
  },
});
