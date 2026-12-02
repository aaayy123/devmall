/* Run against a disposable loopback fixture started in prod mode, never a deployed service. */
const assert = require('node:assert/strict')
const path = require('node:path')
const { createRequire } = require('node:module')
const { randomUUID } = require('node:crypto')
const base = process.env.DEVMALL_BROWSER_BASE
if (!/^http:\/\/127\.0\.0\.1:[1-9]\d{1,4}$/.test(base || '') ||
    process.env.DEVMALL_SMOKE_ALLOW_WRITES !== '1') {
  throw new Error('Use an isolated loopback production-mode fixture and opt into writes')
}
const { chromium } = createRequire(path.resolve(
  process.env.DEVMALL_PLAYWRIGHT_HOME || '.local/runtime-delivery/browser', 'package.json'))('playwright')

async function main() {
  const browser = await chromium.launch({ headless: true, executablePath: process.env.DEVMALL_CHROME })
  try {
    const page = await browser.newPage()
    const config = await page.request.get(base + '/api/v1/auth/registration-options')
    assert.equal(config.status(),200)
    assert.deepEqual(await config.json(), { channels: ['username'] })
    assert.match(config.headers()['cache-control'], /no-store/)
    const password='Fixture-Registration482!'
    const suffix=randomUUID().slice(0,12)
    for (const contact of [{ email: 'fixture-'+suffix+'@example.com' }, { phone: '13800138000' }]) {
      const res=await page.request.post(base + '/api/v1/auth/register', {
        headers: { 'X-DevMall-Session': '1' },data:{ nickname:'测试顾客', password, ...contact },
      })
      assert.equal(res.status(),403)
      assert.deepEqual(await res.json(),{code:'CONTACT_REGISTRATION_DISABLED'})
    }

    let attemptedRegistrations=0
    page.on('request',req=>{
      if(req.method()==='POST' && req.url().endsWith('/api/v1/auth/register')) attemptedRegistrations++
    })
    await page.route('**/api/v1/auth/registration-options', route=>route.abort())
    await page.goto(base + '/register')
    await page.getByRole('alert').filter({hasText:'注册方式暂时不可用。'}).waitFor()
    assert.equal(await page.getByRole('button',{name:'注册顾客'}).count(),0)
    assert.equal(attemptedRegistrations,0)
    await page.unroute('**/api/v1/auth/registration-options')
    await page.getByRole('button',{name:'重试'}).click()
    await page.locator('#auth-username').waitFor()
    assert.equal(await page.getByRole('radio').count(),0)
    await page.locator('#auth-name').fill('测试顾客')
    const username='fixture-'+suffix
    await page.locator('#auth-username').fill(username)
    await page.locator('#auth-password').fill(password)
    await page.locator('#auth-confirm').fill(password)
    const saved=page.waitForResponse(res=>res.url().endsWith('/api/v1/auth/register') && res.request().method()==='POST')
    await page.getByRole('button',{name:'注册顾客',exact:true}).click()
    assert.equal((await saved).status(),202)
    assert.equal(attemptedRegistrations,1)
    await page.waitForURL('**/login?registered=1')
    await page.locator('#auth-username').fill(username)
    await page.locator('#auth-password').fill(password)
    const loginResult=page.waitForResponse(res=>res.url().endsWith('/api/v1/auth/login') && res.request().method()==='POST')
    await page.getByRole('button',{name:'登录',exact:true}).click()
    const response=await loginResult
    assert.equal(response.status(),200)
    assert.equal((await response.json()).account.role,'CUSTOMER')
    await page.waitForURL(base+'/')
    console.log('PASS production browser: contact signup blocked, lookup failure disables form, username registration and customer login work')
  } finally { await browser.close() }
}
main().catch(error=>{console.error(error.message);process.exitCode=1})
