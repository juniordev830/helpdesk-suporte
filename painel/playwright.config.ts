import { defineConfig } from '@playwright/test';

export default defineConfig({
  testDir: './e2e',
  workers: 1,
  use: {
    baseURL: 'http://127.0.0.1:4200',
    viewport: { width: 390, height: 844 },
    ...(process.env.CHROMIUM_EXECUTABLE_PATH
      ? { launchOptions: { executablePath: process.env.CHROMIUM_EXECUTABLE_PATH } }
      : {}),
  },
  webServer: [
    {
      command: 'java -jar ../target/*-demo.jar',
      url: 'http://127.0.0.1:8080/api/demo/indicadores',
      timeout: 90_000,
    },
    {
      command: 'npm start',
      url: 'http://127.0.0.1:4200/',
      timeout: 90_000,
    },
  ],
});
