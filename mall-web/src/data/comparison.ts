import { computed, ref, watch } from 'vue'
import type { DemoProduct } from './storefront'

export const comparisonLimit = 4
type Choice = Pick<DemoProduct, 'id' | 'skuId' | 'name' | 'spec'>
export type Variant = Choice & { priceCents: number; available: boolean }
interface Entry extends Choice {
  included: boolean
  state: 'loading' | 'ready' | 'missing' | 'failed'
  current?: Variant
}

function sameSku(left: Choice, right: Choice) {
  return left.id === right.id && left.skuId === right.skuId
}

function parseBudget(input: string) {
  const text = input.trim()
  if (!text) return undefined
  if (!/^\d{1,12}(\.\d{1,2})?$/.test(text)) return null
  const [yuan, cents = ''] = text.split('.')
  return Number(yuan) * 100 + Number(cents.padEnd(2, '0'))
}

export function createComparison(accountId: () => string | undefined) {
  const entries = ref<Entry[]>([])
  const budget = ref('')
  let request: AbortController | undefined

  function cancel() {
    request?.abort()
    request = undefined
  }

  function clear() {
    cancel()
    entries.value = []
    budget.value = ''
  }
  watch(accountId, clear, { flush: 'sync' })

  function has(item: Choice) {
    return entries.value.some(entry => sameSku(entry, item))
  }

  function remove(item: Choice) {
    entries.value = entries.value.filter(entry => !sameSku(entry, item))
    if (!entries.value.length) clear()
  }

  function toggle(item: Choice) {
    if (has(item)) return remove(item)
    if (entries.value.length >= comparisonLimit) return
    const { id, skuId, name, spec } = item
    entries.value.push({ id, skuId, name, spec, included: true, state: 'loading' })
  }

  async function refresh(fetchVariants: (id: string, signal: AbortSignal) => Promise<Variant[]>) {
    cancel()
    request = new AbortController()
    const { signal } = request
    // A single product response covers all its selected variants, never substitute the first SKU.
    const snapshot = [...entries.value]
    for (const entry of snapshot) {
      entry.state = 'loading'
      entry.current = undefined
    }
    const ids = new Set(snapshot.map(entry => entry.id))
    await Promise.all([...ids].map(async id => {
      const group = snapshot.filter(entry => entry.id === id)
      try {
        const rows = await fetchVariants(id, signal)
        if (signal.aborted) return
        for (const entry of group) {
          const row = rows.find(item => sameSku(item, entry))
          if (row && (!Number.isSafeInteger(row.priceCents) || row.priceCents < 0 ||
            row.priceCents > Number.MAX_SAFE_INTEGER / comparisonLimit || typeof row.available !== 'boolean')) {
            entry.state = 'failed'
            continue
          }
          entry.current = row
          entry.state = row ? 'ready' : 'missing'
        }
      } catch {
        if (!signal.aborted) for (const entry of group) entry.state = 'failed'
      }
    }))
  }

  const loading = computed(() => entries.value.some(entry => entry.state === 'loading'))
  const budgetCents = computed(() => parseBudget(budget.value))
  const inStock = computed(() => entries.value.filter(entry => entry.current?.available))
  const selected = computed(() => inStock.value.filter(entry => entry.included))
  const total = computed(() => selected.value.reduce((sum, entry) => sum + entry.current!.priceCents, 0))
  const lowest = computed(() => Math.min(...inStock.value.map(entry => entry.current!.priceCents)))
  const balance = computed(() => budgetCents.value == null || !selected.value.length || loading.value
    ? undefined : budgetCents.value - total.value)
  return { entries, budget, budgetCents, has, toggle, remove, clear, refresh, cancel,
    loading, inStock, selected, total, lowest, balance }
}
