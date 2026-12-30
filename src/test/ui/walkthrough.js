/*
 * Walks through the workbench in a real browser the way a first-time user would:
 * set up a comparison, run it, watch it, open the results, replay a candidate.
 *
 *   ./frevo ui --port 8765 --no-browser &
 *   node src/test/ui/walkthrough.js [directory for screenshots]
 *
 * Needs Node.js with Playwright. Prints every step; exits with 1 if one fails.
 */
const { chromium } = require('playwright');
(async () => {
  const out = process.argv[2];
  let failed = 0;
  const shot = async (name, options = {}) => { if (out) await page.screenshot({ path: out + '/' + name, ...options }); };
  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: 1280, height: 860 } });
  const errors = [];
  page.on('pageerror', e => errors.push('pageerror: ' + e));
  page.on('console', m => { if (m.type() === 'error') errors.push('console: ' + m.text()); });
  page.on('dialog', d => d.accept());
  const step = async (name, fn) => { try { await fn(); console.log('ok   ' + name); } catch (e) { console.log('FAIL ' + name + ': ' + String(e).split('\n')[0]); failed++; } };

  await page.goto('http://127.0.0.1:8765/');
  await page.waitForSelector('.card');
  await step('choose problem', async () => { await page.click('.card:has-text("CartPole")'); });
  await step('set poles to 2', async () => { await page.fill('.setting:has(label:text-is("poles")) input', '2'); });
  await step('compare representations', async () => {
    await page.check('.panel:has(h2:text("Representation")) input[type=checkbox]');
    await page.click('.panel:has(h2:text("Representation")) .card:has-text("NeatNet")');
    await page.click('.panel:has(h2:text("Representation")) .card:has-text("RecurrentNet")');
    await page.click('.panel:has(h2:text("Representation")) .card:has-text("FeedForwardNet")'); // deselect the default
  });
  await step('choose NEAT, 60 generations, 3 runs', async () => {
    await page.click('.panel:has(h2:text("Method")) .card:has-text("NEAT")');
    await page.click('.settings:has-text("NEAT.") summary');
    await page.fill('.settings:has-text("NEAT.") .setting:has(label:text-is("generations")) input', '60');
    await page.fill('.setting:has(label:text-is("runs")) input', '3');
  });
  await page.waitForTimeout(700);
  console.log('text: ' + JSON.stringify(await page.inputValue('textarea.code')));
  console.log('status: ' + await page.textContent('.sticky .status'));
  await shot('workbench-setup.png');

  await step('start', async () => { await page.click('button.primary'); await page.waitForURL(/#\/runs\/\d+/); });
  await page.waitForTimeout(1500);
  await step('watch champion while running', async () => { await page.click('button:has-text("Watch the current champion")'); await page.waitForSelector('.replay canvas', { timeout: 8000 }); });
  await shot('workbench-running.png', { fullPage: true });
  await step('finish', async () => { await page.waitForSelector('a:has-text("Open the results")', { timeout: 120000 }); });
  await step('open results', async () => { await page.click('a:has-text("Open the results")'); await page.waitForSelector('h2:has-text("How fast")'); await page.waitForSelector('.chart svg'); });
  await page.waitForTimeout(500);
  await step('hover the chart', async () => { const box = await page.locator('.chart svg').first().boundingBox(); await page.mouse.move(box.x + box.width * 0.5, box.y + box.height * 0.5); await page.waitForSelector('.chart-tip', { state: 'visible' }); });
  await shot('workbench-results.png', { fullPage: true });
  await step('open a run and replay', async () => { await page.click('tr.clickable'); await page.waitForSelector('.replay canvas', { timeout: 15000 }); });
  await step('replay an early champion', async () => { await page.locator('.pill', { hasText: /^\d+$/ }).first().click(); await page.waitForTimeout(800); });
  await page.waitForTimeout(600);
  await page.locator('.replay').scrollIntoViewIfNeeded();
  await shot('workbench-replay.png');
  await step('results list', async () => { await page.click('nav a[data-view=results]'); await page.waitForSelector('tr.clickable'); });
  await step('components reference', async () => { await page.click('nav a[data-view=components]'); await page.waitForSelector('.reference'); });
  await step('example loads into the form', async () => {
    await page.click('nav a[data-view=new]'); await page.waitForSelector('.card');
    await page.selectOption('.sticky select', 'predator-prey'); await page.waitForTimeout(600);
    const sel = await page.locator('.card.selected b').allTextContents();
    if (!sel.includes('PredatorPrey') || !sel.includes('Coevolution')) throw new Error('selected: ' + sel);
  });
  await shot('workbench-example.png');
  await step('fine tuning is folded away', async () => {
    await page.click('nav a[data-view=components]'); await page.waitForSelector('.reference');
    await page.click('nav a[data-view=new]'); await page.waitForSelector('.card');
    await page.locator('.card', { has: page.locator('b', { hasText: /^Light$/ }) }).click();
    const ga = page.locator('.settings', { hasText: 'Generational genetic algorithm' });
    await ga.locator('summary').first().click();
    if (await ga.locator('.setting:has(label:text-is("rateStep"))').isVisible()) throw new Error('rateStep is visible');
    await ga.locator('.setting:has(label:text-is("generations")) input').fill('5');
    await page.fill('.setting:has(label:text-is("runs")) input', '2');
    await page.waitForTimeout(700);
  });
  await step('test the winners of a noisy problem again', async () => {
    await page.click('button.primary'); await page.waitForSelector('a:has-text("Open the results")', { timeout: 60000 });
    await page.click('a:has-text("Open the results")'); await page.waitForSelector('.retest button');
    await page.click('.retest button'); await page.waitForSelector('th:has-text("tested again")', { timeout: 60000 });
  });
  console.log(errors.length ? 'errors in the page: ' + errors.join('; ') : 'no errors in the page');
  await browser.close();
  process.exit(failed || errors.length ? 1 : 0);
})().catch(e => { console.error(String(e)); process.exit(1); });
