/* End-to-end checkout prerequisites: isolated DEV API, Vue preview and Chrome. */
const assert = require('node:assert/strict')
const { randomUUID } = require('node:crypto')
const { createRequire } = require('node:module')
const path = require('node:path')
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
    const name = `浏览器草稿-${randomUUID().slice(0, 8)}`
    await page.goto(`${base}/login`)
    await page.locator('#auth-username').fill('dev-operator')
    await page.locator('#auth-password').fill('DevOperator-2026!')
    await page.getByRole('button', { name: '登录', exact: true }).click()
    await page.waitForURL(`${base}/operations`)
    await page.getByRole('button', { name: '新建商品草稿' }).click()
    const dialog = page.getByRole('dialog', { name: '新建商品草稿' })
    await dialog.getByText('请选择二级分类', { exact: true }).click()
    await page.getByRole('option', { name: '生活 / 杯壶餐具' }).click()
    await dialog.getByLabel('商品名称').fill(name)
    await dialog.getByLabel('首个规格').fill('浏览器标准款')
    await dialog.getByRole('button', { name: '保存草稿' }).click()
    await dialog.getByText('请填齐商品和规格，售价至少 1 分，划线价不低于售价。').waitFor()
    await dialog.getByRole('spinbutton', { name: '售价（分）' }).fill('1200')
    await dialog.getByRole('spinbutton', { name: '划线价（分）' }).fill('1500')
    let first
    let requestKey
    await page.route('**/api/v1/operations/products/drafts', async route => {
      const res = await route.fetch()
      assert.equal(res.status(), 200)
      first = await res.json()
      requestKey = route.request().headers()['idempotency-key']
      await route.abort('connectionreset')
    }, { times: 1 })
    await dialog.getByRole('button', { name: '保存草稿' }).click()
    await dialog.getByText(/重试会使用原请求/).waitFor()
    assert.equal(await dialog.getByLabel('商品名称').isDisabled(), true)
    const retryRequest = page.waitForRequest(req => req.url().endsWith('/operations/products/drafts'))
    const retryResponse = page.waitForResponse(res => res.url().endsWith('/operations/products/drafts'))
    await dialog.getByRole('button', { name: '重试保存' }).click()
    assert.equal((await retryRequest).headers()['idempotency-key'], requestKey)
    assert.deepEqual(await (await retryResponse).json(), first)
    await page.getByRole('status').filter({ hasText: '已保存，尚未上架' }).waitFor()
    const row = page.locator('article').filter({ hasText: name })
    await row.getByText('草稿 · 未上架').waitFor()
    assert.equal(await row.getByRole('button', { name: '上架', exact: true }).count(), 0)
    console.log('PASS Chrome: operator form, price boundary, committed response lost and replayed once; draft has no legacy visibility toggle')
    await row.getByRole('button', { name: '设置初始库存' }).click()
    const stockDialog=page.getByRole('dialog', {name: '设置初始库存'})
    await stockDialog.getByRole('button', { name: '保存库存' }).click()
    await stockDialog.getByText('初始库存须为 1 到 100,000 之间的整数。').waitFor()
    await stockDialog.getByRole('spinbutton', { name: '浏览器标准款 初始库存' }).fill('42')
    await stockDialog.getByRole('button', { name: '保存库存' }).click()
    await stockDialog.getByRole('status').filter({ hasText: '初始库存已保存，商品仍未上架。' }).waitFor()
    await stockDialog.getByRole('button', { name: '关闭', exact: true }).last().click()
    await row.getByRole('button', { name: '设置初始库存' }).click()
    await stockDialog.getByText('已初始化 42 件').waitFor()
    assert.equal(await stockDialog.getByRole('button', { name: '保存库存' }).count(), 0)
    console.log('PASS Chrome: authorized drafts set stock once and preserve the saved state across dialog re-open')
    await stockDialog.getByRole('button', { name: '关闭', exact: true }).last().click()
    await row.getByRole('button', { name: '发布商品', exact: true }).click()
    await page.getByRole('button', { name: '确认发布', exact: true }).click()
    await page.getByRole('status').filter({ hasText: '首次发布已确认' }).waitFor()
    await row.getByRole('button', { name: '下架', exact: true }).waitFor()
    const storefront=await page.request.get(`${base}/api/v1/catalog/products/${first.productId}`)
    assert.equal(storefront.status(),200)
    assert.deepEqual((await storefront.json()).map(sku=>[sku.skuId,sku.available]),[[first.skuId,true]])
    console.log('PASS Chrome: confirm first publication; public catalog exposes the available SKU')
  } finally { await browser.close() }
}
main().catch(error => { console.error(error.message);process.exitCode = 1 })
