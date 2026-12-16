import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { join } from 'node:path';
import { randomBytes } from 'node:crypto';

// 可选浏览器验收；应用本身不依赖 Node.js 或 Playwright。
const root = fileURLToPath(new URL('..', import.meta.url));
const require = createRequire(join(root, 'target/browser-tools/package.json'));
const { chromium } = require('playwright');
const candidates = [
  'C:/Program Files/Google/Chrome/Application/chrome.exe',
  'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',
];
const executablePath = process.env.BROWSER_PATH || candidates.find(existsSync);
const browser = await chromium.launch({
  headless: true,
  ...(executablePath ? { executablePath } : {}),
  args: ['--disable-gpu'],
});
const context = await browser.newContext({
  viewport: { width: 1440, height: 1000 },
  locale: 'zh-CN',
  acceptDownloads: true,
});
const page = await context.newPage();
const errors = [];
page.on('pageerror', (error) => errors.push(error.message));
page.on('console', (message) => {
  if (message.type() === 'error' && !message.text().includes('401')) errors.push(message.text());
});
const out = join(root, 'target/e2e');
mkdirSync(out, { recursive: true });
const base = process.env.BASE_URL || 'http://localhost:8080';
const username = 'e2e_' + randomBytes(6).toString('hex');
const password = randomBytes(12).toString('base64url');
try {
  await page.goto(base);
  await page.locator('#auth-form').waitFor();
  await page.screenshot({ path: join(out, '01-auth.png'), fullPage: true });
  await page.locator('[data-action=auth-tab][data-tab=register]').click();
  await page.locator('#username').fill(username);
  await page.locator('#displayName').fill('练习同学');
  await page.locator('#password').fill(password);
  await page.locator('#auth-form button[type=submit]').click();
  await page.waitForSelector('.hero');
  await page.screenshot({ path: join(out, '02-home.png'), fullPage: true });
  await page.locator('[data-nav=bank]').click();
  await page.waitForSelector('#bank-filter');
  await page.locator('#bank-filter select[name=tag]').selectOption('mysql');
  await page.locator('#bank-filter select[name=difficulty]').selectOption('MID');
  await page.locator('#bank-filter button[type=submit]').click();
  await page.waitForFunction(() => document.querySelectorAll('.question-card').length === 4);
  await page.locator('.question-card summary').first().click();
  assert.equal(await page.locator('.question-card').first().locator('.rubric-list li').count(), 4);
  // 验证独立自测弹窗与暗色主题切换
  await page.locator('[data-action=practice-question]').first().click();
  await page.locator('#practice-dialog[open]').waitFor();
  await page.locator('[data-action=close-practice]').first().click();
  await page.locator('[data-action=toggle-theme]').click();
  assert.equal(await page.evaluate(() => document.documentElement.dataset.theme), 'dark');
  await page.locator('[data-action=toggle-theme]').click();
  assert.equal(await page.evaluate(() => document.documentElement.dataset.theme), 'light');
  await page.screenshot({ path: join(out, '03-bank.png'), fullPage: true });
  await page.locator('[data-nav=new]').click();
  await page.waitForSelector('#new-form');
  await page.locator('#interview-title').fill('Java 后端练习 · 自动验收');
  await page.getByText('Spring', { exact: true }).click();
  await page.locator('#resume').fill('使用 Java、Spring Boot 和 MySQL 开发过订单项目，负责事务管理。');
  await page.screenshot({ path: join(out, '04-new.png'), fullPage: true });
  // 后端已提交创建事务，但前端没拿到响应正文。重试应回到同一场面试。
  let createdId;
  await page.route('**/api/interviews', async (route) => {
    const response = await route.fetch();
    assert.equal(response.status(), 202);
    createdId = (await response.json()).id;
    await route.fulfill({ status: 202, contentType: 'application/json', body: '' });
  }, { times: 1 });
  await page.locator('#new-form button[type=submit]').click();
  await page.waitForFunction(() => document.querySelector('#new-error')?.textContent.includes('未收到面试编号'));
  await page.locator('#new-form button[type=submit]').click();
  await page.waitForSelector('#answer', { timeout: 20000 });
  const interviewId = new URL(page.url()).hash.split('/')[2];
  assert.equal(interviewId, createdId);
  assert.equal(await page.evaluate(async () => (await (await fetch('/api/quota')).json()).used), 1);
  await page.locator('#answer').fill('未提交的回答草稿，刷新后应该继续保留。');
  await page.reload();
  await page.waitForSelector('#answer');
  assert.equal(await page.locator('#answer').inputValue(), '未提交的回答草稿，刷新后应该继续保留。');
  // 使用真实 Cookie 请求 SSE，验证持久化重放与 Last-Event-ID。
  const readEvents = async (last) =>
    page.evaluate(
      async ({ id, last }) => {
        const response = await fetch('/api/interviews/' + id + '/events?after=0', {
          headers: last ? { 'Last-Event-ID': String(last) } : {},
        });
        if (!response.ok) throw new Error('SSE status ' + response.status);
        const reader = response.body.getReader(),
          decoder = new TextDecoder();
        let raw = '';
        const deadline = setTimeout(() => reader.cancel(), 5000);
        try {
          for (let i = 0; i < 30; i++) {
            const item = await reader.read();
            if (item.done) break;
            raw += decoder.decode(item.value, { stream: true });
            if (raw.includes('event:state')) break;
          }
        } finally {
          clearTimeout(deadline);
          await reader.cancel();
        }
        return raw
          .split(String.fromCharCode(10))
          .filter((line) => line.startsWith('id:'))
          .map((line) => Number(line.slice(3)));
      },
      { id: interviewId, last },
    );
  const initialEvents = await readEvents(0);
  assert.ok(initialEvents.length > 0, 'SSE must replay persisted events');
  let replayVerified = false;
  let submissions = 0;
  while (!page.url().includes('#/report/')) {
    await page.waitForSelector('#answer', { timeout: 20000 });
    const questionId = await page.locator('#answer-form').getAttribute('data-question-id');
    await page
      .locator('#answer')
      .fill(
        '我理解需要比较机制和业务边界，但目前尚未掌握全部细节。希望通过具体案例补充理解。<script>window.__xss=1</script>',
      );
    if (submissions === 0) await page.screenshot({ path: join(out, '05-interview.png'), fullPage: true });
    await page.locator('#answer-form button[type=submit]').click();
    submissions++;
    assert.ok(submissions <= 6, 'At most one follow-up per main question');
    await page.waitForFunction(
      (old) =>
        location.hash.startsWith('#/report/') ||
        (document.querySelector('#answer-form')?.dataset.questionId &&
          document.querySelector('#answer-form').dataset.questionId !== old),
      questionId,
      { timeout: 25000 },
    );
    if (submissions === 1) {
      const replay = await readEvents(initialEvents[0]);
      assert.ok(
        replay.length > 0 && replay.every((id) => id > initialEvents[0]),
        'Last-Event-ID must exclude older events',
      );
      replayVerified = true;
    }
  }
  await page.waitForSelector('.score-ring');
  assert.equal(submissions, 6);
  assert.equal(await page.locator('.report-question').count(), 6);
  assert.equal(await page.evaluate(() => window.__xss), undefined);
  await page.screenshot({ path: join(out, '06-report.png'), fullPage: true });
  const downloadPromise = page.waitForEvent('download');
  await page.locator('[data-action=export-json]').click();
  const download = await downloadPromise;
  await download.saveAs(join(out, 'report.json'));
  const report = JSON.parse(
    readFileSync(join(out, 'report.json'), 'utf8').replace(String.fromCharCode(65279), ''),
  );
  assert.equal(report.source, 'demo');
  assert.equal(report.questions.length, 6);
  assert.ok(report.studyPlan.length > 0);
  await page.locator('[data-nav=history]').click();
  await page.waitForSelector('.history-table');
  assert.ok(
    await page
      .locator('.history-table')
      .innerText()
      .then((t) => t.includes('已完成')),
  );
  await page.locator('[data-nav=home]').click();
  await page.waitForSelector('.hero');
  await page.setViewportSize({ width: 390, height: 844 });
  await page.screenshot({ path: join(out, '07-mobile-home.png'), fullPage: true });
  assert.ok(
    await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth),
    'Mobile page must not overflow',
  );
  await page.locator('[data-nav=new]').click();
  await page.waitForSelector('#new-form');
  await page.screenshot({ path: join(out, '08-mobile-new.png'), fullPage: true });
  assert.ok(
    await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth),
    'Mobile form must not overflow',
  );
  await page.locator('.mobile-logout').click();
  await page.waitForSelector('#auth-form');
  await page.locator('#username').fill(username);
  await page.locator('#password').fill(password);
  await page.locator('#auth-form button[type=submit]').click();
  await page.waitForSelector('.hero');
  assert.deepEqual(errors, [], 'No unexpected browser errors');
  const result = {
    result: 'PASS',
    submissions,
    creationReplay: interviewId === createdId,
    reportQuestions: report.questions.length,
    sseReplay: replayVerified,
    mobileWidths: [390],
    screenshots: 8,
    browserErrors: errors,
  };
  writeFileSync(join(out, 'result.json'), JSON.stringify(result, null, 2));
  console.log(JSON.stringify(result));
} catch (error) {
  await page.screenshot({ path: join(out, 'failure.png'), fullPage: true });
  console.error(error);
  process.exitCode = 1;
} finally {
  await context.close();
  await browser.close();
}
