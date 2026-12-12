/* Run against the disposable single-shop DEV runtime. */
const assert = require('node:assert/strict')
const path = require('node:path')
const { createRequire } = require('node:module')
const base = process.env.DEVMALL_BROWSER_BASE
if (!/^http:\/\/127\.0\.0\.1:[1-9]\d{1,4}$/.test(base || '') || process.env.DEVMALL_SMOKE_ALLOW_WRITES !== '1') {
  throw Error('Use the isolated loopback DEV runtime')
}
const local = process.env.DEVMALL_PLAYWRIGHT_HOME || '.local/runtime-delivery/browser'
const { chromium } = createRequire(path.resolve(local, 'package.json'))('playwright')

async function main() {
  const browser = await chromium.launch({ headless: true, executablePath: process.env.DEVMALL_CHROME || undefined })
  try {
    const page = await browser.newPage()
    page.setDefaultTimeout(9000)
    const button = name => page.getByRole('button', { name, exact: true })
    const errors = []
    const sent = []
    page.on('pageerror', e => errors.push(e.message))
    page.on('request', req => {
      if (req.method() === 'POST' && req.url().includes('/shop-chat/')) sent.push(req.postDataJSON().text)
    })
    await page.goto(base + '/login')
    await page.locator('#auth-username').fill('dev-buyer')
    await page.locator('#auth-password').fill('DevBuyer-2026!')
    await button('登录').click()
    await page.waitForURL(base + '/')
    await page.getByRole('link', { name: '购物助手', exact: true }).click()
    await page.getByText(/今天还可提问/).waitFor()
    const field = page.getByRole('textbox', { name: '向购物助手提问' })
    await field.fill('60 元以内的咖啡')
    const response = page.waitForResponse(r => r.url().endsWith('/assistant/questions') && r.request().method() === 'POST')
    await button('提问').click()
    const { turn } = await (await response).json()
    const last = page.locator('.assistant article').last()
    await last.getByText('60 元以内的咖啡', { exact: true }).waitFor()
    const card = last.locator('.cards a').first()
    assert.match(await card.innerText(), /咖啡/)
    assert.match(await card.innerText(), /59\.00/)
    await last.getByText('有帮助').click()
    await last.locator('button[aria-pressed=true]').waitFor()
    for (const width of [1280, 1024, 390, 360]) {
      await page.setViewportSize({ width, height: 820 })
      const pixels = await page.evaluate(() => document.documentElement.scrollWidth - innerWidth)
      assert.equal(pixels, 0, 'page overflow at ' + width)
      if (process.env.DEVMALL_SCREENSHOTS) await page.screenshot({ path: path.join(process.env.DEVMALL_SCREENSHOTS, 'assistant-' + width + '.png') })
    }
    await card.click()
    await page.waitForURL('**/products/*?sku=*')
    await page.locator('.product-view select').waitFor()
    assert.equal(await page.locator('.product-view select').inputValue(), turn.answer.cards[0].skuId)
    await page.goBack()
    await last.locator('button[aria-pressed=true]').waitFor()
    await last.getByText('转人工客服').click()
    const summary = page.getByRole('textbox', { name: '客服摘要' })
    assert.match(await summary.inputValue(), /60 元以内的咖啡/)
    await button('取消').click()
    assert.deepEqual(sent, [])
    await last.getByText('转人工客服').click()
    const edited = '请帮我了解咖啡规格 ' + Date.now()
    await summary.fill(edited)
    await button('确认发送').click()
    await page.waitForURL('**/chat/*')
    await page.getByText(edited, { exact: true }).first().waitFor()
    assert.deepEqual(sent, [edited])
    await page.setViewportSize({ width: 1280, height: 800 })
    await page.goto(base + '/?keyword=咖啡&brand=820000000000001102&maxCents=6000#catalog')
    const alternative = page.getByRole('link', { name: /不限品牌.*咖啡/ })
    await alternative.click()
    assert.equal(new URL(page.url()).searchParams.get('maxCents'), '6000')
    assert.equal(new URL(page.url()).searchParams.has('brand'), false)
    await page.goBack()
    await alternative.waitFor()
    assert.deepEqual(errors, [])
    console.log('Assistant, SKU, feedback, confirmed handoff and catalog alternatives passed')
  } finally {
    await browser.close()
  }
}
main().catch(error => { console.error(error); process.exitCode = 1 })
