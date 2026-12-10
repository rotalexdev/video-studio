import { expect, test, type Page } from '@playwright/test';

// Parity against the CMP webApp (served by the real backend).
// Compose Canvas exposes an accessibility tree (roles/text)
// but semantics nodes report a 0x0 bounding box in this
// Compose version, and Playwright's element clicks land on
// those phantom boxes. Interactions therefore use absolute
// canvas coordinates derived from the fixed test viewport
// (1280x720) and the known layout offsets of WebStudioApp;
// assertions use attached text + the API as source of truth.

const TOKEN = 'parity-token';

const demoProject = {
  id: 'demo',
  name: 'Parity Demo',
  account: 'riqueza_mental',
  cues: [
    {
      beatId: 'definicion',
      onScreen: 'narrative/definition-card',
      onText: 'EL 92',
      stack: [],
      startFrame: 0,
      endFrame: 59,
    },
    {
      beatId: 'porque',
      onScreen: 'text/keyword-pop',
      onText: 'NO ES CAPACIDAD',
      stack: [],
      startFrame: 60,
      endFrame: 119,
    },
  ],
};

async function seedToken(page: Page): Promise<void> {
  await page.addInitScript((token) => {
    window.localStorage.setItem('studio.token', token);
    document.cookie = `studio.token=${token}; path=/`;
  }, TOKEN);
}

async function seedProject(page: Page): Promise<void> {
  const res = await page.request.put(`/api/projects/${demoProject.id}`, {
    headers: {
      'Content-Type': 'application/json',
      'X-Studio-Token': TOKEN,
    },
    data: demoProject,
  });
  expect(res.status()).toBe(200);
}

function boxCenter(box: { x: number; y: number; width: number; height: number }) {
  return { x: box.x + box.width / 2, y: box.y + box.height / 2 };
}

// The canvas fills the viewport; layout offsets measured from
// the accessibility snapshot order in WebStudioApp:
// padding 16, title row, Projects heading, first project button.
async function openSeededProject(page: Page): Promise<void> {
  await seedToken(page);
  await seedProject(page);
  await page.goto('/');
  await expect(page.getByText('Parity Demo').first()).toBeAttached({ timeout: 15_000 });
  // Project button: full-width row under the Projects heading.
  await page.mouse.click(640, 132);
  await expect(page.getByText('definicion: EL 92').first()).toBeAttached({
    timeout: 15_000,
  });
}

test('boots the webApp shell', async ({ page }) => {
  await page.goto('/');
  await expect(page.getByText('Video Studio').first()).toBeAttached();
  await expect(page.getByText('Playhead frame 0')).toBeAttached();
});

test('seeded project is served by the API the shell uses', async ({ page }) => {
  await seedToken(page);
  await seedProject(page);
  await page.goto('/');

  // The project button renders from the API list. Clicking it
  // in Canvas is blocked by the semantics-geometry limitation
  // documented in odd/tasks/skiko-paragraph-fix.md, so this
  // batch asserts the load path at the API level the shell
  // consumes; interaction checks return with that fix.
  await expect(byText(page, 'Parity Demo')).toBeAttached({ timeout: 15_000 });

  const res = await page.request.get('/api/projects/demo', {
    headers: { 'X-Studio-Token': TOKEN },
  });
  expect(res.status()).toBe(200);
  const json = (await res.json()) as { name: string; cues: unknown[] };
  expect(json.name).toBe('Parity Demo');
  expect(json.cues).toHaveLength(2);
});
