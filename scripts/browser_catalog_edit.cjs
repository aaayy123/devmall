/* Run against the isolated catalog QA API and its Vue preview. */
const assert = require('node:assert/strict')
const { randomUUID } = require('node:crypto')
const { createRequire } = require('node:module')
const path = require('node:path')

const base = process.env.DEVMALL_BROWSER_BASE
const prefix = process.env.DEVMALL_DB_PREFIX
if (!/^http:\/\/127\.0\.0\.1:[1-9]\d{1,4}$/.test(base || '') ||
    !['catqd26', 'refdev'].includes(prefix) || process.env.DEVMALL_SMOKE_ALLOW_WRITES !== '1') {
  throw Error('Use the isolated loopback catalog QA runtime')
}
const local = process.env.DEVMALL_PLAYWRIGHT_HOME || '.local/runtime-delivery/browser'
const { chromium } = createRequire(path.resolve(local, 'package.json'))('playwright')

async function main() {
  const browser = await chromium.launch({ headless: true, executablePath: process.env.DEVMALL_CHROME || undefined })
  try {
    const page = await browser.newPage()
    const marker = `多规格QA-${randomUUID().slice(0, 8)}`
    await page.goto(`${base}/login`)
    await page.locator('#auth-username').fill('dev-operator')
    await page.locator('#auth-password').fill('DevOperator-2026!')
    const signedIn = page.waitForResponse(response => response.url().endsWith('/api/v1/auth/login'))
    await page.getByRole('button', { name: '登录', exact: true }).click()
    const login = await signedIn
    assert.equal(login.status(), 200)
    const { accessToken } = await login.json()
    await page.waitForURL(`${base}/operations`)

    const key = randomUUID()
    const headers = { Authorization: `Bearer ${accessToken}` }
    const created = await page.request.post(`${base}/api/v1/operations/products/drafts`, {
      headers: { ...headers, 'Idempotency-Key': key, 'X-Request-Nonce': key, 'X-Request-Time': String(Date.now()) },
      data: { categoryId: '820000000000001022', name: marker, summary: '浏览器验收', spec: '标准款',
        saleCents: 1200, listCents: 1500 },
    })
    assert.equal(created.status(), 200)
    const { productId } = await created.json()
    const endpoint = `${base}/api/v1/operations/products/${productId}/editor`
    await page.reload()
    const article = page.locator('article.staff-row').filter({ hasText: marker })
    await article.getByRole('button', { name: '编辑商品', exact: true }).click()
    const editor = page.getByRole('dialog', { name: '编辑商品' })
    const name = editor.getByLabel('编辑商品名称')
    await name.fill(`${marker} 已编辑`)

    // Commit a newer product version through a second connection while the editor is open.
    const initial = await page.request.get(endpoint, { headers })
    assert.equal(initial.status(), 200)
    const { version, categoryId, brandId } = await initial.json()
    const concurrent = await page.request.put(endpoint, {
      headers, data: { version, categoryId, brandId, name: marker, summary: '并发更新', variants: [] },
    })
    assert.equal(concurrent.status(), 200)
    await editor.getByRole('button', { name: '保存商品' }).click()
    await editor.getByRole('alert').filter({ hasText: '商品在其他地方已更新' }).waitFor()
    await editor.getByRole('button', { name: '重新加载并放弃本次修改' }).click()
    await name.fill(`${marker} 已编辑`)
    await editor.getByRole('button', { name: '添加规格', exact: true }).click()
    const added = editor.locator('.edit-variant').last()
    await added.getByRole('textbox').fill('大容量款')
    await added.getByRole('spinbutton', { name: '售价（分）' }).fill('950')
    await added.getByRole('spinbutton', { name: '划线价（分）' }).fill('1300')
    await editor.getByRole('button', { name: '添加规格', exact: true }).click()
    await editor.getByRole('button', { name: /移除新规格/ }).last().click()
    await editor.getByRole('button', { name: '保存商品' }).click()
    await editor.waitFor({ state: 'hidden' })
    await article.getByText(`${marker} 已编辑`, { exact: false }).waitFor()

    const after = await page.request.get(endpoint, { headers })
    assert.equal(after.status(), 200)
    assert.deepEqual((await after.json()).variants.map(row => [row.spec, row.saleCents, row.enabled]),
      [['标准款', 1200, false], ['大容量款', 950, false]])

    await article.getByRole('button', { name: '设置初始库存' }).click()
    const inventory = page.getByRole('dialog', { name: '设置初始库存' })
    for (const [spec, amount] of [['标准款', '5'], ['大容量款', '7']]) {
      const row = inventory.locator('article').filter({ hasText: spec })
      await row.getByRole('spinbutton').fill(amount)
      await row.getByRole('button', { name: '保存库存' }).click()
      await row.getByText(`已初始化 ${amount} 件`).waitFor()
    }
    await inventory.getByRole('button', { name: '关闭', exact: true }).last().click()
    await article.getByRole('button', { name: '发布商品', exact: true }).click()
    await page.getByRole('button', { name: '确认发布', exact: true }).click()
    await article.getByRole('button', { name: '下架', exact: true }).waitFor()
    const published = await page.request.get(`${base}/api/v1/catalog/products/${productId}`)
    assert.equal(published.status(), 200)
    assert.deepEqual((await published.json()).map(row => [row.spec, row.priceCents, row.available]),
      [['大容量款', 950, true], ['标准款', 1200, true]])

    await article.getByRole('button', { name: '编辑商品', exact: true }).click()
    await editor.getByText('大容量款', { exact: true }).waitFor()
    assert.equal(await editor.getByRole('button', { name: '添加规格' }).count(), 0)
    console.log('PASS Chrome: stale editor recovery, add/remove drafts, per-SKU inventory, publication and public variants')
  } finally {
    await browser.close()
  }
}

main().catch(error => { console.error(error.message); process.exitCode = 1 })
