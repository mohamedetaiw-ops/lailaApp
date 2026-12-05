// Playwright runs against the single-file HTML prototype. It uses the installed Chrome.
const { defineConfig } = require('@playwright/test');

module.exports = defineConfig({
  testDir: './tests',
  timeout: 20000,
  fullyParallel: true,
  reporter: [['list'], ['html', { open: 'never' }]],
  use: {
    channel: process.env.PW_CHANNEL || 'chrome',
    viewport: { width: 390, height: 844 },
    screenshot: 'only-on-failure',
  },
});
