// Path Pulse prototype scenarios. Each test name starts with the test case id used in the test plan.
const { test, expect } = require('@playwright/test');
const path = require('path');

const URL = 'file://' + path.resolve(__dirname, '..', 'index.html');
const SCREENS = ['Main', 'Navigate', 'School', 'Wristband', 'Settings', 'Connectivity'];

let consoleErrors;

test.beforeEach(async ({ page }) => {
  consoleErrors = [];
  page.on('pageerror', (e) => consoleErrors.push(String(e)));
  page.on('console', (m) => { if (m.type() === 'error') consoleErrors.push(m.text()); });
  await page.goto(URL);
});

test.afterEach(() => {
  expect(consoleErrors, 'no script errors').toEqual([]);
});

async function skipIntro(page) {
  await page.getByRole('link', { name: 'Continue without voice' }).click();
  await expect(page.locator('#s-Main')).toBeVisible();
}

async function open(page, name) {
  await page.evaluate((n) => { location.hash = n; }, name);
  await expect(page.locator('#s-' + name)).toBeVisible();
}

async function command(page, text) {
  await open(page, 'Main');
  await page.locator('#cmdInput').fill(text);
  await page.locator('#cmdInput').press('Enter');
}

const reply = (page) => page.locator('#replyText');

test.describe('First run', () => {
  test('PW-01 first run shows Activate Voice with the safety statement and no menu', async ({ page }) => {
    await expect(page.locator('#s-Activate')).toBeVisible();
    await expect(page.locator('#nav')).toBeHidden();
    await expect(page.locator('#s-Activate')).toContainText('does not replace a white cane or guide dog');
    await expect(page.locator('#s-Activate')).toContainText('Nothing is recorded or stored');
  });

  test('PW-02 Activate Voice opens Home and gives the welcome message', async ({ page }) => {
    await page.getByRole('link', { name: 'Activate Voice' }).click();
    await expect(page.locator('#s-Main')).toBeVisible();
    await expect(page.locator('#nav')).toBeVisible();
    await expect(reply(page)).toContainText('Welcome to Path Pulse. Your voice-controlled navigation assistant.');
  });

  test('PW-03 Continue without voice opens Home', async ({ page }) => {
    await skipIntro(page);
    await expect(page.locator('#nav')).toBeVisible();
    await expect(page.locator('#stLabel')).toHaveText('Ready');
  });
});

test.describe('Assistant commands', () => {
  test.beforeEach(async ({ page }) => { await skipIntro(page); });

  for (const phrase of ['Take me to reception.', 'I want to go to reception', 'Navigate to reception', 'Find reception']) {
    test(`PW-04 "${phrase}" is understood as navigation to reception`, async ({ page }) => {
      await command(page, phrase);
      await expect(page.locator('#s-Navigate')).toBeVisible();
      await expect(page.locator('#destName')).toHaveText('Reception');
      await expect(reply(page)).toContainText('calculate a walking route');
    });
  }

  test('PW-05 the recognised request is shown on screen', async ({ page }) => {
    await command(page, 'Take me to the library.');
    await open(page, 'Main');
    await expect(page.locator('#recText')).toHaveText('Take me to the library.');
  });

  test('PW-06 an unknown request gets the exact apology', async ({ page }) => {
    await command(page, 'purple elephant');
    await expect(reply(page)).toHaveText("Sorry, I didn't understand that. Could you please say it again?");
    await expect(page.locator('#s-Main')).toBeVisible();
  });

  test('PW-07 greeting, help and repeat', async ({ page }) => {
    await command(page, 'Hello Path Pulse.');
    await expect(reply(page)).toContainText('What would you like to do?');
    await command(page, 'What can you do?');
    await expect(reply(page)).toContainText('I can find destinations');
    const help = await reply(page).textContent();
    await command(page, 'Repeat that.');
    await expect(reply(page)).toHaveText(help);
  });

  test('PW-08 go home and open settings by command', async ({ page }) => {
    await command(page, 'Open settings.');
    await expect(page.locator('#s-Settings')).toBeVisible();
    await command(page, 'Go home.');
    await expect(page.locator('#s-Main')).toBeVisible();
  });

  test('PW-09 navigation controls: start, pause, resume, stop', async ({ page }) => {
    await command(page, 'Take me to the library');
    await command(page, 'Start navigation.');
    await expect(reply(page)).toContainText('Navigation started. Follow the spoken directions and vibration signals.');
    await open(page, 'Navigate');
    await page.getByRole('button', { name: 'Pause' }).click();
    await expect(page.getByRole('button', { name: 'Resume' })).toBeVisible();
    await page.getByRole('button', { name: 'Resume' }).click();
    await expect(page.getByRole('button', { name: 'Pause' })).toBeVisible();
    await page.getByRole('button', { name: 'Stop', exact: true }).click();
    await expect(page.locator('#s-Main')).toBeVisible();
    await expect(reply(page)).toHaveText('Navigation has stopped. Your wristband is no longer receiving turn instructions.');
  });

  test('PW-10 sample values are labelled as samples, never presented as real', async ({ page }) => {
    await command(page, 'How far is my destination?');
    await expect(reply(page)).toContainText('sample values');
    await command(page, 'Where am I?');
    await expect(reply(page)).toContainText('no location access');
  });

  test('PW-11 voice settings by command', async ({ page }) => {
    await command(page, 'Speak slower.');
    await expect(reply(page)).toHaveText('I will speak slower.');
    await command(page, 'Turn voice guidance off.');
    await open(page, 'Settings');
    await expect(page.getByRole('switch', { name: 'Voice guidance' })).toHaveAttribute('aria-checked', 'false');
    await command(page, 'Turn voice guidance on.');
    await open(page, 'Settings');
    await expect(page.getByRole('switch', { name: 'Voice guidance' })).toHaveAttribute('aria-checked', 'true');
  });
});

test.describe('Wristband', () => {
  test.beforeEach(async ({ page }) => { await skipIntro(page); });

  test('PW-12 no connected status is shown before a connection', async ({ page }) => {
    await open(page, 'Wristband');
    await expect(page.locator('#bandTitle')).toHaveText('Not connected');
    await page.getByRole('button', { name: /Test left/ }).click();
    await expect(reply(page)).toHaveText('Your wristband is not connected. Connect it first.');
    await command(page, 'Is my wristband connected?');
    await expect(reply(page)).toHaveText('No, your wristband is not connected.');
  });

  test('PW-13 connect, test signals, disconnect', async ({ page }) => {
    await open(page, 'Wristband');
    await page.getByRole('button', { name: 'Connect wristband' }).click();
    await expect(page.locator('#bandTitle')).toHaveText('Connecting');
    await expect(page.locator('#bandTitle')).toHaveText('Connected', { timeout: 5000 });
    await expect(page.locator('#bandText')).toContainText('simulated');
    await page.getByRole('button', { name: /Test left/ }).click();
    await expect(reply(page)).toContainText('2 short pulses');
    await page.getByRole('button', { name: /Test right/ }).click();
    await expect(reply(page)).toContainText('3 short pulses');
    await page.getByRole('button', { name: 'Stop the motor' }).click();
    await expect(reply(page)).toHaveText('The motor has stopped.');
    await page.getByRole('button', { name: 'Disconnect wristband' }).click();
    await expect(page.locator('#bandTitle')).toHaveText('Not connected');
  });

  test('PW-14 "Connect my wristband" by command updates every status in step', async ({ page }) => {
    await command(page, 'Connect my wristband.');
    await expect(page.locator('#s-Wristband')).toBeVisible();
    await expect(page.locator('#bandTitle')).toHaveText('Connected', { timeout: 5000 });
    await open(page, 'Main');
    await expect(page.locator('#bandChip')).toHaveText('Band on');
    await open(page, 'Connectivity');
    await expect(page.locator('#connBand')).toContainText('Connected');
    await expect(page.locator('#connCount')).toHaveText('1 thing needs attention');
    await command(page, 'Disconnect my wristband.');
    await expect(page.locator('#bandChip')).toHaveText('Band off');
  });
});

test.describe('School Navigation', () => {
  test.beforeEach(async ({ page }) => { await skipIntro(page); });

  test('PW-15 checkpoints are confirmed one at a time until arrival', async ({ page }) => {
    await command(page, 'Open school navigation.');
    await expect(page.locator('#s-School')).toBeVisible();
    await expect(page.locator('#schStep')).toHaveText('Next direction, step 2 of 3');
    await expect(page.locator('#s-School')).toContainText('The app does not track your position indoors');
    await page.locator('#schNext').click();
    await expect(page.locator('#schStep')).toHaveText('Next direction, step 3 of 3');
    await expect(page.locator('#ck2s')).toHaveText('Last confirmed checkpoint');
    await page.locator('#schNext').click();
    await expect(page.locator('#schStep')).toHaveText('Arrived');
    await expect(page.locator('#schInstr')).toHaveText('You have arrived at the library.');
    await expect(page.locator('#schNext')).toHaveText('Start the route again');
  });

  test('PW-16 "Next checkpoint" by command, repeat and stop', async ({ page }) => {
    await command(page, 'Next checkpoint.');
    await expect(page.locator('#s-School')).toBeVisible();
    await expect(page.locator('#schStep')).toHaveText('Next direction, step 3 of 3');
    await page.getByRole('button', { name: 'Repeat direction' }).click();
    await expect(reply(page)).toHaveText('Turn left through the library door.');
    await command(page, 'Stop school navigation.');
    await expect(page.locator('#s-Main')).toBeVisible();
    await expect(reply(page)).toHaveText('School navigation has stopped.');
  });
});

test.describe('Settings and connectivity', () => {
  test.beforeEach(async ({ page }) => { await skipIntro(page); });

  test('PW-17 every switch shows its state in words and can be toggled', async ({ page }) => {
    await open(page, 'Settings');
    const switches = page.getByRole('switch');
    const count = await switches.count();
    expect(count).toBeGreaterThanOrEqual(10);
    for (let i = 0; i < count; i++) {
      const sw = switches.nth(i);
      const before = await sw.getAttribute('aria-checked');
      await expect(sw).toHaveText(before === 'true' ? 'On' : 'Off');
      await sw.click();
      await expect(sw).toHaveAttribute('aria-checked', before === 'true' ? 'false' : 'true');
      await expect(sw).toHaveText(before === 'true' ? 'Off' : 'On');
    }
  });

  test('PW-18 reset restores the defaults', async ({ page }) => {
    await open(page, 'Settings');
    const handsFree = page.getByRole('switch', { name: 'Hands-free listening' });
    await handsFree.click();
    await expect(handsFree).toHaveAttribute('aria-checked', 'true');
    await page.locator('#vol').fill('20');
    await expect(page.locator('#volLbl')).toHaveText('20%');
    await page.getByRole('button', { name: 'Reset all settings' }).click();
    await expect(handsFree).toHaveAttribute('aria-checked', 'false');
    await expect(page.locator('#volLbl')).toHaveText('80%');
  });

  test('PW-19 hands-free listening is off by default', async ({ page }) => {
    await open(page, 'Settings');
    await expect(page.getByRole('switch', { name: 'Hands-free listening' })).toHaveAttribute('aria-checked', 'false');
  });

  test('PW-20 connectivity lists what needs attention and explains the map token', async ({ page }) => {
    await open(page, 'Settings');
    await page.getByRole('link', { name: 'Connectivity and permissions' }).click();
    await expect(page.locator('#s-Connectivity')).toBeVisible();
    await expect(page.locator('#connCount')).toHaveText('2 things need attention');
    await page.getByRole('button', { name: 'Help' }).click();
    await expect(reply(page)).toContainText('needs a Mapbox access token');
    await page.getByRole('button', { name: 'Read the list aloud' }).click();
    await expect(reply(page)).toContainText('Your wristband is not connected.');
    await page.getByRole('link', { name: 'Back to settings' }).click();
    await expect(page.locator('#s-Settings')).toBeVisible();
  });

  test('PW-21 "Check my connections" by command', async ({ page }) => {
    await command(page, 'Check my connections');
    await expect(page.locator('#s-Connectivity')).toBeVisible();
    await expect(reply(page)).toContainText(/needs? attention/);
  });
});

test.describe('Layout and accessibility', () => {
  test.beforeEach(async ({ page }) => { await skipIntro(page); });

  test('PW-22 the bottom menu opens every screen and marks the current one', async ({ page }) => {
    const tabs = { Home: 'Main', Navigate: 'Navigate', School: 'School', Band: 'Wristband', Settings: 'Settings' };
    for (const [label, screen] of Object.entries(tabs)) {
      const link = page.locator('#nav').getByRole('link', { name: label });
      await link.click();
      await expect(page.locator('#s-' + screen)).toBeVisible();
      await expect(link).toHaveAttribute('aria-current', 'page');
      await expect(page.locator('.screen.show')).toHaveCount(1);
    }
  });

  for (const screen of SCREENS) {
    test(`PW-23 ${screen}: controls are named, large enough and fit the phone width`, async ({ page }) => {
      await open(page, screen);
      const problems = await page.evaluate(() => {
        const out = [];
        const root = document.querySelector('.screen.show');
        const controls = [...root.querySelectorAll('button, a, input'), ...document.querySelectorAll('#nav a')];
        for (const el of controls) {
          const r = el.getBoundingClientRect();
          if (r.width === 0 && r.height === 0) continue;
          const name = (el.getAttribute('aria-label') || el.textContent || el.getAttribute('placeholder') || '').trim()
            || (el.id && document.querySelector('label[for="' + el.id + '"]') ? 'labelled' : '');
          if (!name) out.push('no accessible name: ' + el.outerHTML.slice(0, 80));
          if (el.type !== 'range' && r.height < 44) out.push('shorter than 44px: ' + (name || el.tagName) + ' (' + Math.round(r.height) + ')');
          if (r.right > window.innerWidth + 1 || r.left < -1) out.push('outside the screen: ' + name);
        }
        const view = document.getElementById('view');
        if (view.scrollWidth > view.clientWidth + 1) out.push('horizontal scrolling on this screen');
        return out;
      });
      expect(problems).toEqual([]);
    });
  }

  test('PW-24 keyboard: a command can be sent and the menu reached without a mouse', async ({ page }) => {
    await page.locator('#cmdInput').focus();
    await page.keyboard.type('Open settings');
    await page.keyboard.press('Enter');
    await expect(page.locator('#s-Settings')).toBeVisible();
    await page.locator('#nav a').first().focus();
    await page.keyboard.press('Enter');
    await expect(page.locator('#s-Main')).toBeVisible();
  });

  test('PW-25 the prototype is clearly marked as simulated', async ({ page }) => {
    await expect(page.locator('#strip')).toContainText('simulated');
  });
});
