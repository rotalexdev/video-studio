import { expect, test, type Page } from '@playwright/test';
function traceNetwork(page: Page): string[] {
  const lines: string[] = [];
  page.on('console', (msg) => lines.push(`console:${msg.type()}:${msg.text()}`));
  page.on('pageerror', (err) => lines.push(`pageerror:${err.message}`));
  page.on('requestfailed', (req) =>
    lines.push(`reqfail:${req.url()} ${req.failure()?.errorText ?? ''}`),
  );
  page.on('response', (res) => {
    if (res.url().includes('/assets/engines/') || res.url().includes('/api/projects')) {
      lines.push(`resp:${res.status()} ${res.url()}`);
    }
  });
  return lines;
}


// Batch 1: boot + engines, i18n detection/persistence, token flow.
// Later batches port the legacy editor checks (timeline edits,
// audio lane, recipes, soundtrack, safe zones) as those surfaces
// land in the CMP shells.

test('boots and reports the vendored engines', async ({ page }) => {
  const trace = traceNetwork(page);
  await page.goto('/');
  const probe = await page.evaluate(async () => {
    const out: string[] = [];
    const resp = await fetch('/assets/engines/manifest.json');
    out.push(`manifest:${resp.status}`);
    const manifest = await resp.json();
    for (const url of manifest.scripts as string[]) {
      const ok = await new Promise<boolean>((resolve) => {
        const s = document.createElement('script');
        s.src = url;
        const timer = setTimeout(() => resolve(false), 3000);
        s.onload = () => {
          clearTimeout(timer);
          resolve(true);
        };
        s.onerror = () => {
          clearTimeout(timer);
          resolve(false);
        };
        document.head.appendChild(s);
      });
      out.push(`${ok ? 'ok' : 'FAIL'} ${url}`);
      if (!ok) break;
    }
    const w = window as unknown as Record<string, unknown>;
    out.push(`CueLib=${typeof w.CueLib} M3Kit=${typeof w.M3Kit}`);
    try {
      const cards = (w.CueLib as { cards?: () => unknown[] })?.cards?.();
      out.push(`cards=${Array.isArray(cards) ? cards.length : typeof cards}`);
    } catch (err) {
      out.push(`cards-error=${String(err)}`);
    }
    return out.join('\n');
  });
  expect(probe, probe).not.toContain('FAIL');
  await expect(page.locator('#app-title')).toHaveText('Video Studio');
  await expect(page.locator('#engines-status')).toContainText('CueLib 35 cards', {
    timeout: 30_000,
  });
  await expect(page.locator('#engines-status')).toContainText('M3Kit');
  await expect(page.locator('#engines-status')).toContainText('CaptionKit');
  await expect(page.locator('#engines-status')).toContainText('PosterKit');
  await expect(page.locator('#engines-status')).toContainText('GuionStyles');
});

test('spanish locale renders the spanish shell', async ({ browser }) => {
  const context = await browser.newContext({ locale: 'es-AR' });
  const page = await context.newPage();
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Proyectos' })).toBeVisible();
  await expect(page.getByText('Token de acceso')).toBeVisible();
  await context.close();
});

test('english locale renders english and persisted override wins', async ({ browser }) => {
  const context = await browser.newContext({ locale: 'en-US' });
  const page = await context.newPage();
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Projects' })).toBeVisible();

  await page.click('#lang-es');
  await expect(page.getByRole('heading', { name: 'Proyectos' })).toBeVisible();

  await page.reload();
  await expect(page.getByRole('heading', { name: 'Proyectos' })).toBeVisible();
  await expect(page.getByText('Token de acceso')).toBeVisible();
  await context.close();
});

test('without a token the shell asks for one', async ({ page }) => {
  await page.goto('/');
  await expect(page.locator('#projects-status')).toContainText(
    'Enter your studio token to load projects.',
  );
});

test('a wrong token is rejected and the right token loads projects', async ({ page }) => {
  const trace = traceNetwork(page);
  await page.goto('/');

  const apiProbe = await page.evaluate(async () => {
    const res = await fetch('/api/projects', {
      headers: { 'X-Studio-Token': 'wrong-token' },
    });
    return `${res.status} ${(await res.text()).slice(0, 120)}`;
  });
  expect(apiProbe, apiProbe).toContain('401');

  await page.fill('#token', 'wrong-token');
  await page.click('#token-save');
  await expect(
    page.locator('#projects-status'),
    `network trace:\n${trace.join('\n')}`,
  ).toContainText('Token rejected. Check the token and try again.');

  await page.fill('#token', 'parity-token');
  await page.click('#token-save');
  await expect(page.locator('#projects-status')).toContainText(
    'No projects yet. Create your first project to get started.',
  );
});
