/* Run after verify_operations_catalog_page.py on the same disposable DEV API. */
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
    await page.goto(`${base}/login`)
    await page.locator('#auth-username').fill('dev-operator')
    await page.locator('#auth-password').fill('DevOperator-2026!')
    await page.getByRole('button', { name: '登录', exact: true }).click()
    await page.waitForURL(`${base}/operations`)
    await page.getByRole('textbox', { name: '商品名称筛选' }).fill("运营分页 O'Reilly 🍵")
    await page.locator('.staff-filter').click()
    await page.getByRole('option', { name: '已下架' }).click()
    await page.getByText('共 105 条商品', { exact: true }).waitFor()
    const rows=page.locator('article.staff-row')
    await rows.first().getByText(/104/).waitFor()
    assert.equal(await rows.count(),24)
    const pager=page.locator('[aria-label="运营商品分页"]')
    await pager.locator('button.btn-next').click()
    await rows.first().getByText(/080/).waitFor()
    assert.equal(await rows.filter({hasText:'104'}).count(),0)
    await pager.getByText('5', { exact: true }).click()
    await rows.last().getByText(/000/).waitFor()
    assert.equal(await rows.count(),9)
    await page.getByRole('textbox', { name: '商品名称筛选' }).fill('无匹配名 🧺')
    await page.getByRole('button', { name: '筛选商品' }).click()
    await page.getByText('没有符合条件的商品。', { exact: true }).waitFor()
    assert.equal(await rows.count(),0)
    console.log('PASS Chrome: real 105-product catalog, filters, next page, last page and empty search')
  } finally { await browser.close() }
}
main().catch(error=>{console.error(error.message);process.exitCode=1})
