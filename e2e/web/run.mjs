import { chromium, firefox } from 'playwright';

// Boots the served webApp in real browsers and asserts the Compose
// canvas actually draws: container present, canvas sized, and no
// page errors (Wasm/Skiko/runtime failures surface here, which is
// exactly the class of bug the 2026-12 webapp outage was).
const base = process.env.BASE_URL || 'http://127.0.0.1:18080';
const token = process.env.STUDIO_TOKEN || 'e2e-token';

let failures = 0;
const runs = [
  ['chromium', chromium, { width: 1280, height: 800 }],
  ['chromium', chromium, { width: 800, height: 1000 }],
  ['chromium', chromium, { width: 390, height: 844 }],
  ['firefox', firefox, { width: 1280, height: 800 }],
];
for (const [engineName, launcher, viewport] of runs) {
  const name = `${engineName}-${viewport.width}`;
  const browser = await launcher.launch();
  try {
    const context = await browser.newContext({ viewport });
    await context.addInitScript((t) => {
      localStorage.setItem('studio.token', t);
    }, token);
    const page = await context.newPage();
    const errors = [];
    page.on('pageerror', (e) => errors.push(String(e)));
    page.on('console', (m) => {
      if (m.type() === 'error') errors.push(m.text());
    });
    page.on('requestfailed', (r) => {
      errors.push(`requestfailed ${r.method()} ${r.url()} ${r.failure()?.errorText ?? ''}`);
    });
    page.on('response', (r) => {
      if (r.status() >= 400) errors.push(`http ${r.status()} ${r.url()}`);
    });

    await page.goto(`${base}/`, { waitUntil: 'load', timeout: 30000 });
    const canvas = page.locator('#composeApplication canvas');
    try {
      await canvas.waitFor({ state: 'visible', timeout: 60000 });
    } catch (e) {
      await page.screenshot({ path: `e2e-${name}-timeout.png` }).catch(() => {});
      const html = await page.evaluate(() => document.body.innerHTML.slice(0, 2000)).catch(() => '?');
      throw new Error(
        `canvas never became visible (${e.message.split('\n')[0]}); ` +
        `page errors: ${JSON.stringify(errors)}; body: ${html}`,
      );
    }
    const box = await canvas.boundingBox();
    if (!box || box.width <= 0 || box.height <= 0) {
      throw new Error(`canvas has no size: ${JSON.stringify(box)}`);
    }
    await page.screenshot({ path: `e2e-${name}.png` });

    const fatal = errors.filter((e) =>
      /wasm|WebAssembly|Skiko|TypeError|ReferenceError|Uncaught|requestfailed|http 4|http 5/i.test(e),
    );
    if (fatal.length > 0) {
      throw new Error(`page errors: ${fatal.join(' | ')}`);
    }
    console.log(`${name}: OK canvas ${box.width}x${box.height}`);
  } catch (e) {
    failures += 1;
    console.error(`${name}: FAILED ${e.message}`);
  } finally {
    await browser.close();
  }
}
process.exit(failures === 0 ? 0 : 1);
