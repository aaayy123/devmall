import { computed, ref, watch } from 'vue'

type Selection = { productId: string; skuId: string }
export type Visit = Selection & { viewedAt: number }
export type History = { enabled: boolean; items: Visit[] }
export type Action = { kind: 'read' | 'clear' } | { kind: 'preference'; enabled: boolean }
  | ({ kind: 'record' | 'remove' } & Selection)
type Request = (action: Action, signal: AbortSignal) => Promise<History>
type StorageAccess = () => Pick<Storage, 'getItem' | 'setItem' | 'removeItem'>
const key = 'devmall:recent-views:guest'
const limit = 10
const validId = (value: unknown) => typeof value === 'string' && /^[1-9]\d{0,18}$/.test(value)
const same = (a: Selection, b: Selection) => a.productId === b.productId && a.skuId === b.skuId

function guestHistory(raw: string | null): History {
  const items: Visit[] = []
  const saved = raw ? JSON.parse(raw) : undefined
  if (Array.isArray(saved?.items)) {
    for (const row of saved.items) {
      if (validId(row?.productId) && validId(row.skuId) && Number.isSafeInteger(row.viewedAt)
        && row.viewedAt > 0 && row.viewedAt <= 8.64e15 && !items.some(item => same(item, row))) {
        items.push({ productId: row.productId, skuId: row.skuId, viewedAt: row.viewedAt })
      }
      if (items.length === limit) break
    }
  }
  return { enabled: saved?.enabled !== false, items }
}

function editGuest(history: History, action: Action) {
  switch (action.kind) {
    case 'preference': history.enabled = action.enabled; break
    case 'clear': history.items = []; break
    case 'remove': history.items = history.items.filter(item => !same(item, action)); break
    case 'record':
      if (!history.enabled) return
      history.items = [
        { productId: action.productId, skuId: action.skuId, viewedAt: Date.now() },
        ...history.items.filter(item => !same(item, action)),
      ].slice(0, limit)
  }
}

export function createRecentViews(owner: () => string | undefined, request: Request, storage: StorageAccess) {
  const history = ref<History>()
  const pending = ref(0)
  const error = ref('')
  const temporary = ref(false)
  let controller = new AbortController()
  let queue = Promise.resolve()

  watch(owner, (account, previous) => {
    controller.abort()
    controller = new AbortController()
    queue = Promise.resolve()
    history.value = undefined
    pending.value = 0
    error.value = ''
    temporary.value = false
    if (account === 'guest') {
      try {
        history.value = guestHistory(storage().getItem(key))
      } catch {
        history.value = { enabled: true, items: [] }
        temporary.value = true
      }
    } else if (previous === 'guest' || account) {
      // Do not merge or reveal a previous visitor's choices when leaving a signed-in session.
      try {
        const saved = guestHistory(storage().getItem(key))
        if (saved.enabled) storage().removeItem(key)
        else storage().setItem(key, JSON.stringify({ enabled: false, items: [] }))
      } catch { /* No accessible guest storage. */ }
    }
  }, { immediate: true, flush: 'sync' })

  function run(action: Action) {
    const account = owner()
    if (!account) return Promise.resolve()
    if (account === 'guest' && history.value) {
      if (action.kind !== 'read') {
        editGuest(history.value, action)
        try {
          storage().setItem(key, JSON.stringify(history.value))
          temporary.value = false
        } catch {
          temporary.value = true
        }
      }
      return Promise.resolve()
    }

    // Serialize writes across detail-page transitions, including a subsequent read or clear.
    const { signal } = controller
    pending.value++
    queue = queue.then(async () => {
      if (signal.aborted) return
      error.value = ''
      try {
        if (action.kind === 'record' && !history.value?.enabled) {
          const latest = await request({ kind: 'read' }, signal)
          if (signal.aborted) return
          history.value = latest
          if (!latest.enabled) return
        }
        const result = await request(action, signal)
        if (!signal.aborted) history.value = result
      } catch {
        if (!signal.aborted) error.value = action.kind === 'record'
          ? '本次浏览记录未能同步。' : '最近浏览操作未能确认，请刷新记录后重试。'
      } finally {
        if (!signal.aborted) pending.value--
      }
    })
    return queue
  }

  return { history, busy: computed(() => pending.value > 0), temporary, error, run }
}
