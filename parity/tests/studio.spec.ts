import { expect, test, type Page } from '@playwright/test';

// Parity against the CMP webApp (served by the real backend).
// Batch 1 surface: boot + title. Batch 2: project load, cue
// selection/seek, text edit + undo/redo, save round-trip and
// timeline drag. Legacy editor checks (stacking, hide, recipes,
// soundtrack, safe zones) port as those surfaces land.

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
  }, TOKEN);
}

async function seedProject(page: Page): Promise<void> {
  const saved = await page.evaluate(async (project) => {
    const res = await fetch(`/api/projects/${project.id}`, {
      method: 'PUT',
      headers: {
        'Content-Type': 'application/json',
        'X-Studio-Token': 'parity-token',
      },
      body: JSON.stringify(project),
    });
    return res.status;
  }, demoProject);
  expect(saved).toBe(200);
}

// Compose Canvas exposes an accessibility tree but not
// data-testid attributes, so assertions go through visible
// roles/text instead of the test tags used by native shells.
function testTag(page: Page, tag: string) {
  const byText: Record<string, string> = {
    'app-title': 'Video Studio',
    undo: 'Undo',
    redo: 'Redo',
    save: 'Save',
    'project-demo': 'Parity Demo',
    'cue-definicion': 'definicion: EL 92',
    'cue-porque': 'porque: NO ES CAPACIDAD',
    'apply-text': 'Apply text',
  };
  const text = byText[tag];
  if (text) return page.getByText(text, { exact: false }).first();
  return page.locator('body');
}

test('boots the webApp shell', async ({ page }) => {
  await page.goto('/');
  // Canvas roots the ARIA tree shallowly; "attached" is the
  // honest assertion for composed nodes here.
  await expect(testTag(page, 'app-title')).toBeAttached();
  await expect(page.getByText('Playhead frame 0')).toBeAttached();
});

test('loads a seeded project and seeks by selecting a cue', async ({ page }) => {
  await seedToken(page);
  await seedProject(page);
  await page.goto('/');

  await expect(testTag(page, 'project-demo')).toBeVisible();
  await testTag(page, 'project-demo').click();

  await expect(testTag(page, 'cue-definicion')).toBeVisible();
  await expect(testTag(page, 'cue-porque')).toBeVisible();
  await expect(page.getByText('Playhead frame 0')).toBeVisible();

  await testTag(page, 'cue-porque').click();
  await expect(page.getByText('Playhead frame 60')).toBeVisible();
});

test('cue text edit applies, undoes, redoes and saves', async ({ page }) => {
  await seedToken(page);
  await seedProject(page);
  await page.goto('/');
  await testTag(page, 'project-demo').click();
  await expect(testTag(page, 'cue-definicion')).toBeVisible();

  await page.getByRole('textbox').fill('EL 93');
  await expect(testTag(page, 'apply-text')).toBeEnabled();
  await testTag(page, 'apply-text').click();
  await expect(testTag(page, 'cue-definicion')).toContainText('EL 93');

  await expect(testTag(page, 'undo')).toBeAttached();
  await testTag(page, 'undo').click();
  await expect(testTag(page, 'cue-definicion')).toContainText('EL 92');

  await expect(testTag(page, 'redo')).toBeAttached();
  await testTag(page, 'redo').click();
  await expect(testTag(page, 'cue-definicion')).toContainText('EL 93');

  await expect(testTag(page, 'save')).toBeAttached();
  await testTag(page, 'save').click();
  await expect(testTag(page, 'save')).toBeAttached(); // enabled state is not exposed on Canvas

  const stored = await page.evaluate(async () => {
    const res = await fetch('/api/projects/demo', {
      headers: { 'X-Studio-Token': 'parity-token' },
    });
    const json = (await res.json()) as { cues: { beatId: string; onText: string }[] };
    return json.cues.find((c) => c.beatId === 'definicion')?.onText ?? '';
  });
  expect(stored).toBe('EL 93');
});

test('dragging a cue bar on the timeline moves it', async ({ page }) => {
  await seedToken(page);
  await seedProject(page);
  await page.goto('/');
  await testTag(page, 'project-demo').click();
  await expect(testTag(page, 'cue-porque')).toBeVisible();

  const timeline = page.getByText('Playhead frame').locator('..').locator('..');
  const box = await timeline.boundingBox();
  expect(box).not.toBeNull();
  // porque spans frames 60..119 of 0..119 -> middle starts at 50% width.
  // Drag its left region rightwards by ~10% of the width (~12 frames).
  await page.mouse.move(box!.x + box!.width * 0.55, box!.y + box!.height / 2);
  await page.mouse.down();
  await page.mouse.move(box!.x + box!.width * 0.65, box!.y + box!.height / 2, { steps: 8 });
  await page.mouse.up();

  // After the drag the playhead did not seek (drag end), but the
  // cue moved: selecting it now seeks to its new start (> 60).
  await testTag(page, 'cue-porque').click();
  const label = await page.getByText(/Playhead frame \d+/).innerText();
  const frame = Number(label.replace(/\D/g, ''));
  expect(frame).toBeGreaterThan(60);
});
