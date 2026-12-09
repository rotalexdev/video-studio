import { expect, test } from '@playwright/test';

// Batch 1: boot + engines, i18n detection/persistence, token flow.
// Later batches port the legacy editor checks (timeline edits,
// audio lane, recipes, soundtrack, safe zones) as those surfaces
// land in the CMP shells.

test('boots and reports the vendored engines', async ({ page }) => {
  await page.goto('/');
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
  await page.goto('/');

  await page.fill('#token', 'wrong-token');
  await page.click('#token-save');
  await expect(page.locator('#projects-status')).toContainText(
    'Token rejected. Check the token and try again.',
  );

  await page.fill('#token', 'parity-token');
  await page.click('#token-save');
  await expect(page.locator('#projects-status')).toContainText(
    'No projects yet. Create your first project to get started.',
  );
});
