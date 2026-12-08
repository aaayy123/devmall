import assert from 'node:assert/strict'
import { test } from 'node:test'
import axios from 'axios'

function response(config, data, status = 200) {
  return { config, data, status, statusText: '', headers: {} }
}

function unauthorized(config) {
  const failure = response(config, { code: 'AUTH_REQUIRED' }, 401)
  return new axios.AxiosError('Unauthorized', 'ERR_BAD_REQUEST', config, undefined, failure)
}

function access(id, token) {
  return { account: { id }, accessToken: token }
}

async function loadClient(scenario, adapter) {
  const original = axios.defaults.adapter
  axios.defaults.adapter = adapter
  try {
    return await import(`../src/api/http.ts?scenario=${scenario}`)
  } finally {
    axios.defaults.adapter = original
  }
}

test('requests in one session share one refresh and retry with the refreshed token', async () => {
  const refreshStarted = Promise.withResolvers()
  const finishRefresh = Promise.withResolvers()
  let refreshCount = 0
  const headers = []
  const client = await loadClient('same-session', async (config) => {
    if (config.url === '/auth/login') return response(config, access('1', 'original'))
    if (config.url === '/auth/refresh') {
      refreshCount++
      refreshStarted.resolve()
      await finishRefresh.promise
      return response(config, access('1', 'refreshed'))
    }
    const header = config.headers.get('Authorization')
    headers.push(header)
    if (header === 'Bearer original') throw unauthorized(config)
    return response(config, {})
  })
  await client.login('buyer', 'unused')
  const requests = Promise.all([client.http.get('/orders'), client.http.get('/cart')])
  await refreshStarted.promise
  finishRefresh.resolve()
  await requests
  assert.equal(refreshCount, 1)
  assert.deepEqual(headers, ['Bearer original', 'Bearer original', 'Bearer refreshed', 'Bearer refreshed'])
})

test('a response from an earlier login cannot trigger a retry after a new login', async () => {
  const requestStarted = Promise.withResolvers()
  const finishRequest = Promise.withResolvers()
  let signIns = 0
  let requestCount = 0
  const client = await loadClient('new-login', async (config) => {
    if (config.url === '/auth/login') return response(config, access('1', `login-${++signIns}`))
    assert.equal(config.url, '/account')
    requestCount++
    requestStarted.resolve()
    await finishRequest.promise
    throw unauthorized(config)
  })
  await client.login('buyer', 'unused')
  const finished = assert.rejects(client.http.get('/account'), { message: 'Unauthorized' })
  await requestStarted.promise
  await client.login('buyer', 'unused')
  finishRequest.resolve()
  await finished
  assert.equal(requestCount, 1)
})

test('a refresh that completes after a local session reset cannot restore the old account', async () => {
  const refreshStarted = Promise.withResolvers()
  const finishRefresh = Promise.withResolvers()
  let currentAccount
  const client = await loadClient('reset', async (config) => {
    if (config.url === '/auth/login') return response(config, access('1', 'original'))
    assert.equal(config.url, '/auth/refresh')
    refreshStarted.resolve()
    await finishRefresh.promise
    return response(config, access('1', 'refreshed'))
  })
  client.watchAccount((account) => { currentAccount = account })
  await client.login('buyer', 'unused')
  const refresh = client.refreshSession()
  await refreshStarted.promise
  client.resetSession()
  finishRefresh.resolve()
  assert.equal(await refresh, null)
  assert.equal(currentAccount, null)
})

test('a refreshed account from another tab cannot inherit an earlier request', async () => {
  let requests = 0
  const client = await loadClient('different-account', async (config) => {
    if (config.url === '/auth/login') return response(config, access('1', 'original'))
    if (config.url === '/auth/refresh') return response(config, access('2', 'switched'))
    requests++
    throw unauthorized(config)
  })
  await client.login('buyer', 'unused')
  await assert.rejects(client.http.get('/account'), { message: 'Unauthorized' })
  assert.equal(requests, 1)
})
