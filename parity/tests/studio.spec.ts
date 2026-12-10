import { expect, test, type Page } from '@playwright/test';

// Parity against the CMP webApp (served by the real backend).
// Canvas exposes an accessibility tree (roles/text) but not
// data-testid attributes, so assertions go through visible
// text; clicks dispatch real pointer events at element centers.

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

function byText(page: Page, text: string) {
  return page.getByText(text, { exact: false }).first();
}

async function clickText(page: Page, text: string): Promise<void> {
  const target = byText(page, text);
  const box = await target.boundingBox();
  if (box) {
    await page.mouse.click(box.x + box.width / 2, box.y + box.height / 2);
  } else {
    await target.click();
  }
}

async function openSeededProject(page: Page): Promise<void> {
  await seedToken(page);
  await seedProject(page);
  await page.goto('/');
  const demoBox = await byText(page, 'Parity Demo').boundingBox();
  const bodyBox = await page.locator('body').boundingBox();
  const canvases = await page.locator('canvas').count();
  console.log(`PROBE demoBox=${JSON.stringify(demoBox)} bodyBox=${JSON.stringify(bodyBox)} canvases=${canvases}`);
  await clickText(page, 'Parity Demo');
  await expect(byText(page, 'definicion: EL 92')).toBeAttached({ timeout: 15_000 });
}

test('boots the webApp shell', async ({ page }) => {
  await page.goto('/');
  await expect(byText(page, 'Video Studio')).toBeAttached();
  await expect(byText(page, 'Playhead frame 0')).toBeAttached();
});

test('seeded project loads and seeking follows cue selection', async ({ page }) => {
  await openSeededProject(page);

  await expect(byText(page, 'Playhead frame 0')).toBeAttached();
  await clickText(page, 'porque: NO ES CAPACIDAD');
  await expect(byText(page, 'Playhead frame 60')).toBeAttached({ timeout: 15_000 });
});

test('cue text edit applies, undoes, redoes and saves', async ({ page }) => {
  await openSeededProject(page);

  await page.getByRole('textbox').fill('EL 93');
  await clickText(page, 'Apply text');
  await expect(byText(page, 'definicion: EL 93')).toBeAttached({ timeout: 15_000 });

  await clickText(page, 'Undo');
  await expect(byText(page, 'definicion: EL 92')).toBeAttached({ timeout: 15_000 });

  await clickText(page, 'Redo');
  await expect(byText(page, 'definicion: EL 93')).toBeAttached({ timeout: 15_000 });

  await clickText(page, 'Save');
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

  // The timeline strip is the wide surface at the bottom; find
  // it through the playhead label's ancestors and drag inside
  // the "porque" bar (frames 60..119 of 0..119 => right half).
  const timeline = page.getByText('Playhead frame').locator('..').locator('..');
  const box = await timeline.boundingBox();
  expect(box).not.toBeNull();
  await page.mouse.move(box!.x + box!.width * 0.55, box!.y + box!.height / 2);
  await page.mouse.down();
  await page.mouse.move(box!.x + box!.width * 0.65, box!.y + box!.height / 2, { steps: 8 });
  await page.mouse.up();

  await clickText(page, 'porque: NO ES CAPACIDAD');
  await expect.poll(async () => {
    const label = await page.getByText(/Playhead frame \d+/).innerText();
    return Number(label.replace(/\D/g, ''));
  }).toBeGreaterThan(60);
});
