import { defineConfig } from "@playwright/test";
export default defineConfig({
  testDir: "tests",
  use: {
    baseURL: "http://127.0.0.1:8093",
    launchOptions: { executablePath: process.env.CHROMIUM_PATH },
  },
  webServer: {
    command:
      "java -jar ../target/riverlab-1.0.0.jar --server.port=8093 --spring.datasource.url=jdbc:h2:mem:browser",
    url: "http://127.0.0.1:8093/api/session",
    timeout: 60000,
  },
});
