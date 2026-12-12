/* Test only against an isolated single-shop DEV inventory with no public invoice guide. */
const assert = require('node:assert/strict')
const path = require('node:path')
const { createRequire } = require('node:module')
const base = process.env.DEVMALL_BROWSER_BASE
if (!/^http:\/\/127\.0\.0\.1:[1-9]\d{1,4}$/.test(base || '') || process.env.DEVMALL_SMOKE_ALLOW_WRITES !== '1') {
  throw Error('Use an isolated local DEV API and enable smoke writes.')
}
const local = process.env.DEVMALL_PLAYWRIGHT_HOME || '.local/runtime-delivery/browser'
const { chromium } = createRequire(path.resolve(local, 'package.json'))('playwright')
const button = (scope, name) => scope.getByRole('button', { name, exact: true })
const text = (scope, value) => scope.getByText(value, { exact: true })

async function main() {
  const browser = await chromium.launch({ headless: true, executablePath: process.env.DEVMALL_CHROME || undefined })
  const errors = []
  async function login(role, to) {
    const page = await browser.newPage({ viewport: { width: 1360, height: 940 } })
    page.setDefaultTimeout(8000)
    page.on('pageerror', e => errors.push(e.message))
    await page.goto(base + '/login')
    await page.locator('#auth-username').fill('dev-' + role)
    await page.locator('#auth-password').fill('Dev' + role[0].toUpperCase() + role.slice(1) + '-2026!')
    await button(page, '登录').click()
    await page.waitForURL(base + to)
    return page
  }
  try {
    const ops = await login('operator', '/operations')
    await button(ops, '助手知识库').click()
    await button(ops, '发票服务').click()
    await ops.locator('.topics [aria-pressed=true]').filter({ hasText: '发票服务' }).waitFor()
    await ops.locator('.public').getByText(/未公开/).waitFor()
    const body = '开票测试说明 ' + Date.now()
    await ops.getByLabel('标题', { exact: true }).fill('开票指引')
    await ops.getByLabel('说明正文').fill(body)
    await button(ops, '保存草稿').click()
    await ops.getByText(/草稿已保存/).waitFor()
    await button(ops, '发布说明').click()
    await button(ops, '确认发布说明').click()
    await text(ops.locator('.public'), body).waitFor()
    if (process.env.DEVMALL_SCREENSHOTS) await ops.screenshot({ path: path.join(process.env.DEVMALL_SCREENSHOTS, 'studio.png') })

    const buyer = await login('buyer', '/')
    await buyer.getByRole('link', { name: '购物助手', exact: true }).click()
    await buyer.setViewportSize({ width: 390, height: 844 })
    await button(buyer, '怎么开发票').click()
    await button(buyer, '提问').click()
    const answer = buyer.locator('.assistant article').last()
    await text(answer, body).waitFor()
    await answer.locator('.citation').filter({ hasText: '开票指引' }).waitFor()
    await button(answer, '没解决').click()
    await button(answer, '缺少依据').click()
    await answer.locator('.reasons [aria-pressed=true]').waitFor()
    await button(answer, '转人工客服').click()
    await button(buyer, '确认发送').click()
    await buyer.waitForURL('**/chat/*')
    await button(ops, '刷新').click()
    await text(ops.locator('.stats'), '缺少依据').waitFor()

    const staff = await login('support', '/support')
    const sent = []
    staff.on('request', req => {
      if (req.method() === 'POST' && req.url().includes('/support/chat/')) sent.push(req.postDataJSON().text)
    })
    await button(staff, '生成回复草稿').click()
    await staff.locator('.suggestion').getByText(/引自《开票指引》/).waitFor()
    await button(staff, '填入回复框').click()
    assert.ok((await staff.getByLabel('回复内容').inputValue()).includes(body))
    assert.deepEqual(sent, [])
    const edited = '顾客您好，正在人工核对 ' + Date.now()
    await staff.getByLabel('回复内容').fill(edited)
    const delivered = staff.waitForResponse(r => r.request().method() === 'POST' && r.url().includes('/support/chat/'))
    await button(staff, '发送回复').click()
    assert.ok((await delivered).ok())
    await text(staff, '客服：' + edited).waitFor()
    assert.deepEqual(sent, [edited])
    await button(ops, '撤下说明').click()
    await button(ops, '确认撤下说明').click()
    await ops.locator('.public').getByText(/未公开/).waitFor()
    await buyer.goto(base + '/assistant')
    await answer.locator('small').filter({ hasText: '历史说明已失效' }).first().waitFor()
    assert.ok(!(await answer.innerText()).includes(body))
    assert.deepEqual(errors, [])
    console.log('PASS published source, feedback, reviewed support draft, one send and expired history')
  } finally {
    await browser.close()
  }
}

main().catch(e => { console.error(e); process.exitCode = 1 })
