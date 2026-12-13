// Clicks through the whole app against a real backend: node e2e/run.mjs [baseUrl]
import { chromium } from 'playwright';
import { mkdirSync } from 'node:fs';

const BASE = (process.argv[2] || 'http://localhost:4321').replace(/\/$/, '');
mkdirSync('e2e/shots', { recursive: true });
const browser = await chromium.launch();
const page = await browser.newPage({ viewport: { width: 1280, height: 900 } });
const errors = [];
page.on('pageerror', (e) => errors.push(e.message));
page.on('console', (m) => m.type() === 'error' && errors.push(m.text()));
page.setDefaultTimeout(20_000);

let step = 0;
async function check(name, fn) {
  step++;
  try {
    await fn();
    await page.screenshot({ path: `e2e/shots/${String(step).padStart(2, '0')}-${name}.png`, fullPage: true });
    console.log(`ok   ${name}`);
  } catch (e) {
    await page.screenshot({ path: `e2e/shots/${String(step).padStart(2, '0')}-${name}-FAILED.png`, fullPage: true });
    console.log(`FAIL ${name}\n     ${e.message.split('\n')[0]}`);
    console.log((await page.locator('main').innerText().catch(() => '')).slice(0, 1500));
    process.exitCode = 1;
  }
}
const text = (s) => page.getByText(s, { exact: false }).first();

await check('demo-account', async () => {
  await page.goto(`${BASE}/login`);
  await page.getByRole('button', { name: 'Explore with a demo account' }).click();
  await page.waitForURL(/\/dashboard/, { timeout: 90_000 });
  await page.getByRole('heading', { name: 'Budgets' }).waitFor();
  await page.getByRole('heading', { name: 'Last 6 months' }).waitFor();
});

await check('groups-settle-up', async () => {
  await page.getByRole('link', { name: 'Groups', exact: true }).click();
  await page.getByRole('link', { name: /Goa trip \(demo\)/ }).click();
  await text('3 payments instead of 4').waitFor();
  const before = await page.getByRole('button', { name: 'Mark paid' }).count();
  await page.getByRole('button', { name: 'Mark paid' }).first().click();
  await text('Payment recorded').waitFor();
  await page.waitForFunction((n) => document.querySelectorAll('button').length && [...document.querySelectorAll('button')].filter((b) => b.textContent === 'Mark paid').length === n - 1, before);
});

await check('group-add-expense', async () => {
  await page.getByRole('button', { name: '+ Add expense' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Title').fill('Ferry tickets');
  await dialog.getByLabel('Amount (₹)').fill('1000');
  await dialog.getByRole('radio', { name: 'Percentages' }).click();
  const boxes = dialog.locator('input[aria-label$=": Percentages"]');
  const n = await boxes.count();
  for (let i = 0; i < n; i++) await boxes.nth(i).fill(i === 0 ? String(100 - 20 * (n - 1)) : '20');
  await dialog.getByText('₹200.00').first().waitFor();
  await boxes.nth(0).fill('5');
  await dialog.getByText(/add up to .*not 100%/).waitFor();
  await boxes.nth(0).fill(String(100 - 20 * (n - 1)));
  await dialog.getByRole('button', { name: 'Add expense' }).click();
  await text('Expense added').waitFor();
  await text('Ferry tickets').waitFor();
});

await check('budgets', async () => {
  await page.getByRole('link', { name: 'Budgets', exact: true }).click();
  await page.getByRole('heading', { name: 'Your budgets' }).waitFor();
  await page.waitForFunction(() => document.querySelectorAll('[role=meter]').length >= 4);
  await page.getByLabel('Monthly limit (₹)').fill('1500');
  await page.getByRole('button', { name: 'Save budget' }).click();
  await text('Budget saved').waitFor();
});

await check('recurring', async () => {
  await page.getByRole('link', { name: 'Recurring', exact: true }).click();
  await text('Rent').waitFor();
  await text('Netflix').waitFor();
  await text('about ').waitFor();
});

await check('import', async () => {
  await page.getByRole('link', { name: 'Import', exact: true }).click();
  await page.getByRole('button', { name: 'use a sample HDFC statement' }).click();
  await page.getByRole('button', { name: 'Preview' }).click();
  await text('5 spends found').waitFor();
  await text('1 deposits skipped').waitFor();
  await page.getByRole('button', { name: /^Import \d+ expenses?$/ }).click();
  await text('Imported ').waitFor();
  await page.getByRole('button', { name: 'use a sample HDFC statement' }).click();
  await page.getByRole('button', { name: 'Preview' }).click();
  await text('5 spends found').waitFor();
  const imported = await page.getByText('Already imported', { exact: true }).count();
  if (imported < 3) throw new Error(`expected re-preview to flag imported lines, got ${imported}`);
});

await check('insights', async () => {
  await page.getByRole('link', { name: 'Insights', exact: true }).click();
  await page.getByRole('heading', { name: 'By category' }).waitFor();
  await page.getByRole('heading', { name: 'Top merchants' }).waitFor();
  await page.getByRole('heading', { name: 'Spending by weekday' }).waitFor();
});

await check('dashboard-after', async () => {
  await page.getByRole('link', { name: 'Overview', exact: true }).click();
  await text('imported').waitFor();
});

await check('settle-up-lab', async () => {
  await page.goto(`${BASE}/how-settle-up-works`);
  const usual = page.locator('figure', { hasText: 'Usual method' });
  const ours = page.locator('figure', { hasText: 'This app' });
  await usual.getByText('4 payments').waitFor();
  await ours.getByText('3 payments').waitFor();
  for (const n of [5, 6, 7]) {
    await page.getByRole('button', { name: `Random ${n} people` }).click();
    const u = parseInt(await usual.locator('figcaption span').nth(1).innerText());
    const o = parseInt(await ours.locator('figcaption span').nth(1).innerText());
    if (!(o < u)) throw new Error(`random ${n}: optimal ${o} vs greedy ${u}`);
  }
});

await check('mobile-dashboard', async () => {
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto(`${BASE}/dashboard`);
  await page.getByRole('heading', { name: 'Budgets' }).waitFor();
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  if (overflow > 1) throw new Error(`page is ${overflow}px wider than the screen`);
});

const real = errors.filter((e) => !/favicon|Failed to load resource: the server responded with a status of 4\d\d/.test(e));
if (real.length) {
  console.log('Console errors:\n  ' + real.join('\n  '));
  process.exitCode = 1;
}
await browser.close();
