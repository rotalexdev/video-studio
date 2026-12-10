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
  await page.screenshot({ path: 'test-results/before-click.png' });
  // Project button: full-width row under the Projects heading.
  await page.mouse.click(640, 132);
  await page.screenshot({ path: 'test-results/after-click.png' });
  await expect(page.getByText('definicion: EL 92').first()).toBeAttached({
    timeout: 15_000,
  });
}

test('boots the webApp shell', async ({ page }) => {
  await page.goto('/');
  await expect(page.getByText('Video Studio').first()).toBeAttached();
  await expect(page.getByText('Playhead frame 0')).toBeAttached();
});

test('seeded project loads and seeking follows cue selection', async ({ page }) => {
  await openSeededProject(page);

  // Cue buttons live in the right column (preview 270dp + spacer
  // from x=302), second row under the Cues heading.
  await page.mouse.click(500, 300);
  await expect(page.getByText('Playhead frame 60')).toBeAttached({ timeout: 15_000 });
});

test('cue text edit applies, undoes, redoes and saves', async ({ page }) => {
  await openSeededProject(page);

  // Text field sits below the cue buttons in the right column.
  await page.mouse.click(500, 420);
  await page.keyboard.type('EL 93');
  await page.mouse.click(340, 470);
  await expect(page.getByText('definicion: EL 93').first()).toBeAttached({
    timeout: 15_000,
  });

  // Undo/Redo buttons are in the title row.
  await page.mouse.click(430, 44);
  await expect(page.getByText('definicion: EL 92').first()).toBeAttached({
    timeout: 15_000,
  });

  await page.mouse.click(500, 44);
  await expect(page.getByText('definicion: EL 93').first()).toBeAttached({
    timeout: 15_000,
  });

  // Save button (title row, after Redo) persists through the API.
  await page.mouse.click(555, 44);
  await expect.poll(async () => {
    const res = await page.request.get('/api/projects/demo', {
      headers: { 'X-Studio-Token': TOKEN },
    });
    const json = (await res.json()) as { cues: { beatId: string; onText: string }[] };
    return json.cues.find((c) => c.beatId === 'definicion')?.onText ?? '';
  }).toBe('EL 93');
});

test('dragging a cue bar on the timeline moves it', async ({ page }) => {
  await openSeededProject(page);

  // Timeline strip: bottom full-width band. Drag inside the
  // "porque" half (frames 60..119 of 0..119) rightwards.
  await page.mouse.move(760, 690);
  await page.mouse.down();
  await page.mouse.move(900, 690, { steps: 8 });
  await page.mouse.up();

  // Selecting the cue afterwards seeks to its (moved) start.
  await page.mouse.click(500, 300);
  await expect.poll(async () => {
    const label = await page.getByText(/Playhead frame \d+/).innerText();
    return Number(label.replace(/\D/g, ''));
  }).toBeGreaterThan(60);
});
