import puppeteer from 'puppeteer';

(async () => {
  const browser = await puppeteer.launch({ headless: true });
  const page = await browser.newPage();
  
  page.on('console', msg => console.log('PAGE LOG:', msg.text()));
  page.on('pageerror', err => console.log('PAGE ERROR:', err.toString()));

  await page.goto('http://localhost:5173/');
  
  // Wait for the UI to load
  await page.waitForSelector('button');
  
  // Switch to Deepseek
  const select = await page.$('select');
  if (select) {
    await select.select('deepseek');
    console.log('Switched to deepseek');
  }

  // Click random bio
  const randomBtn = await page.evaluateHandle(() => {
    return Array.from(document.querySelectorAll('button')).find(b => b.textContent.includes('随机人设'));
  });
  if (randomBtn) {
    await randomBtn.click();
    console.log('Clicked random bio');
  }
  
  await new Promise(r => setTimeout(r, 1000));
  
  // Click Next Page
  const nextBtn = await page.evaluateHandle(() => {
    return Array.from(document.querySelectorAll('button')).find(b => b.textContent.includes('进入下一页') || b.textContent.includes('下一步'));
  });
  if (nextBtn) {
    await nextBtn.click();
    console.log('Clicked Next Page');
  } else {
    console.log('No next btn found');
  }

  await new Promise(r => setTimeout(r, 1000));

  // Now we should be on CharacterCreationView
  const allocateBtn = await page.evaluateHandle(() => {
    return Array.from(document.querySelectorAll('button')).find(b => b.textContent.includes('下一步创建') || b.textContent.includes('进入世界') || b.textContent.includes('创建'));
  });
  if (allocateBtn) {
    await allocateBtn.click();
    console.log('Clicked allocate Next step to create');
  } else {
    console.log('No allocate btn found');
  }

  // Wait 5 seconds to see what happens
  await new Promise(r => setTimeout(r, 5000));
  
  const html = await page.content();
  console.log('Body HTML after 5s:', html.slice(0, 1000));
  
  await browser.close();
})();
