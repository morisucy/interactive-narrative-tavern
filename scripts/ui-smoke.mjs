import puppeteer from 'puppeteer';

const baseUrl = process.env.APP_URL || 'http://127.0.0.1:4174/';

function log(step, detail) {
  console.log(`[${step}] ${detail}`);
}

async function waitForText(page, text, timeout = 15000) {
  await page.waitForFunction(
    (expected) => document.body.innerText.includes(expected),
    { timeout },
    text
  );
}

async function clickByText(page, selector, text, timeout = 15000) {
  await page.waitForFunction(
    ({ selector: targetSelector, text: targetText }) =>
      [...document.querySelectorAll(targetSelector)].some((el) =>
        el.textContent?.includes(targetText)
      ),
    { timeout },
    { selector, text }
  );

  const clicked = await page.evaluate(
    ({ selector: targetSelector, text: targetText }) => {
      const el = [...document.querySelectorAll(targetSelector)].find((node) =>
        node.textContent?.includes(targetText)
      );
      if (!el) return false;
      el.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }));
      return true;
    },
    { selector, text }
  );

  if (!clicked) {
    throw new Error(`Unable to click "${text}" in ${selector}`);
  }
}

async function setInputValue(page, selector, value) {
  await page.waitForSelector(selector, { timeout: 15000 });
  await page.click(selector, { clickCount: 3 });
  await page.type(selector, value);
}

async function waitForInputValue(page, selector, value, timeout = 15000) {
  await page.waitForFunction(
    ({ targetSelector, expectedValue }) => {
      const input = document.querySelector(targetSelector);
      return input instanceof HTMLInputElement && input.value === expectedValue;
    },
    { timeout },
    { targetSelector: selector, expectedValue: value }
  );
}

async function setPersistedState(page, updater) {
  await page.evaluate((updateSource) => {
    const key = 'tavern-game-storage';
    const existing = localStorage.getItem(key);
    const parsed = existing ? JSON.parse(existing) : { state: {}, version: 0 };
    const nextState = eval(`(${updateSource})`)(parsed.state);
    localStorage.setItem(key, JSON.stringify({ ...parsed, state: nextState }));
  }, updater.toString());
}

const browser = await puppeteer.launch({
  headless: 'new',
  args: ['--no-sandbox', '--disable-setuid-sandbox'],
});

const page = await browser.newPage();
page.on('dialog', async (dialog) => {
  log('dialog', `${dialog.type()}: ${dialog.message()}`);
  await dialog.accept();
});

try {
  log('boot', `Open ${baseUrl}`);
  await page.goto(baseUrl, { waitUntil: 'networkidle2' });
  await waitForText(page, '交互式叙事酒馆');
  log('setup', 'Landing page rendered');

  await setInputValue(page, 'input[placeholder="输入或生成..."]', '测试者');
  await clickByText(page, 'button', '骑士');
  await page.click('input[type="checkbox"]');
  await clickByText(page, 'button', '下一步');
  await waitForText(page, '逆天改命');
  await waitForText(page, '测试者');
  log('preset-flow', 'Setup -> character creation succeeded');

  await clickByText(page, 'button', '上一步');
  await waitForText(page, '交互式叙事酒馆');
  await waitForInputValue(page, 'input[placeholder="输入或生成..."]', '测试者');
  log('back-flow', 'Character creation back to setup succeeded');

  await clickByText(page, 'button', '骑士');
  await page.click('input[type="checkbox"]');
  await clickByText(page, 'button', '下一步');
  await waitForText(page, '逆天改命');
  await clickByText(page, 'button', '开启征程');
  await waitForText(page, 'ROUND');
  await page.waitForFunction(
    () =>
      document.body.innerText.includes('环顾四周') ||
      document.body.innerText.includes('小心翼翼地观察四周') ||
      document.body.innerText.includes('大声呼喊'),
    { timeout: 20000 }
  );
  log('gameplay-entry', 'Creation -> gameplay with fallback opening succeeded');

  await page.evaluate(() => {
    const optionButtons = [...document.querySelectorAll('button')].filter((button) =>
      ['环顾四周', '小心翼翼地观察四周', '大声呼喊', '试图大声呼救', '检查身上的随身物品'].some((label) =>
        button.textContent?.includes(label)
      )
    );
    const first = optionButtons[0];
    if (!(first instanceof HTMLButtonElement)) {
      throw new Error('No first-turn option button found');
    }
    first.click();
  });
  await page.waitForFunction(
    () =>
      document.body.innerText.includes('稳住局势，谨慎试探下一步') ||
      document.body.innerText.includes('寻找能改变局面的新线索') ||
      document.body.innerText.includes('重新审视'),
    { timeout: 20000 }
  );
  log('second-turn', 'First option produced a follow-up narrative and next options');

  await clickByText(page, 'button', 'Save & Exit');
  await waitForText(page, '往期冒险回顾');
  await waitForText(page, '继续冒险');
  log('save-exit', 'Save & Exit returned to setup with unfinished history');

  await clickByText(page, 'button', '继续冒险');
  await waitForText(page, 'ROUND');
  await waitForText(page, 'RESTART');
  log('continue', 'Continue adventure restored gameplay');

  await clickByText(page, 'button', 'RESTART');
  await waitForText(page, '交互式叙事酒馆');
  log('restart', 'Restart returned to setup');

  await page.evaluate(() => {
    window.dispatchEvent(
      new CustomEvent('customWorldReady', {
        detail: {
          parsedWorld: {
            id: 'custom_world',
            title: '雾海列岛',
            theme: '漂浮群岛之间以雾潮航线维系文明，旧神遗骸化作能源核心。',
            attributes: {
              survival: { id: 'survival', name: '体魄', icon: '❤️', max: 10, color: '#ef4444' },
              core: { id: 'core', name: '雾能', icon: '🌫️', max: 10, color: '#3b82f6' },
              social: { id: 'social', name: '声誉', icon: '✨', max: 10, color: '#f59e0b' },
              resource: { id: 'resource', name: '筹码', icon: '💰', max: 10, color: '#10b981' },
            },
            talentPool: [
              { id: 'mist', name: '雾航直觉', desc: '在雾中辨认正确航线。', icon: '✨', rarity: 'rare' },
            ],
          },
        },
      })
    );
  });
  await waitForText(page, '雾海列岛');
  await waitForText(page, '切换回预设世界');
  await clickByText(page, 'button', '切换回预设世界');
  await waitForText(page, '交互式叙事酒馆');
  log('custom-world', 'Custom world summary and fallback action rendered');

  await setPersistedState(page, (state) => ({
    ...state,
    setup: {
      playerName: '',
      playerClass: '',
      playerBio: '',
      worldType: 'fantasy',
      age: '',
      gender: '',
      personality: '',
      origin: '',
    },
    customWorldConfig: null,
    history: [],
    attributes: [],
    talents: [],
    roundCount: 0,
    finalTitle: '',
    finalComment: '',
    pendingOptions: [],
    pendingEvent: '',
    adventureHistory: [
      {
        id: 'finished-1',
        date: '2026/05/10 21:00:00',
        setup: {
          playerName: '归档骑士',
          playerClass: '骑士',
          playerBio: '曾在北境守夜，如今带着旧誓言重返王都。',
          worldType: 'fantasy',
          age: '31',
          gender: '男',
          personality: '',
          origin: '',
        },
        attributes: [
          { id: 'hp', value: 8 },
          { id: 'mp', value: 4 },
          { id: 'charm', value: 6 },
          { id: 'gold', value: 5 },
        ],
        talents: ['lucky'],
        history: [{ role: 'assistant', content: '王都的钟声为你敲响。' }],
        finalTitle: '北境归人',
        finalComment: '他带着风雪与旧日荣光，再次迈入纷争中心。',
        roundCount: 7,
        isFinished: true,
        customWorldConfig: null,
        pendingOptions: [],
        pendingEvent: '',
      },
    ],
  }));

  await page.reload({ waitUntil: 'networkidle2' });
  await waitForText(page, '复刻配置');
  await clickByText(page, 'button', '复刻配置');
  await waitForText(page, '归档骑士');
  const restored = await page.$eval(
    'input[placeholder="输入或生成..."]',
    (input) => input.value
  );
  if (restored !== '归档骑士') {
    throw new Error(`Expected restored name to be 归档骑士, got ${restored}`);
  }
  log('finished-replay', 'Finished history replay restored setup fields');

  console.log(JSON.stringify({
    ok: true,
    scenarios: [
      'preset_new_game',
      'creation_back',
      'gameplay_entry',
      'second_turn',
      'save_exit',
      'continue_adventure',
      'restart',
      'custom_world_summary',
      'finished_replay',
    ],
  }, null, 2));
} finally {
  await page.close();
  await browser.close();
}
