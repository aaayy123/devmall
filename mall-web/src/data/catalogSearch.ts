import type { LocationQuery } from 'vue-router'

export interface SearchExample {
  name: string
  available: boolean
  priceCents: number
}

interface Alternative {
  filter: string
  label: string
  query: LocationQuery
  state: 'idle' | 'loading' | 'done' | 'failed'
  example?: SearchExample
}

function text(value: unknown) {
  return typeof value === 'string' ? value : undefined
}

export function catalogParams(query: LocationQuery) {
  return {
    q: text(query.keyword)?.trim() || undefined,
    category: text(query.category),
    shop: text(query.shop),
    brand: text(query.brand),
    minCents: text(query.minCents),
    maxCents: text(query.maxCents),
    sort: text(query.sort),
    recent: query.collection === 'new',
  }
}

export function alternativeSearches(query: LocationQuery): Alternative[] {
  const choices = []
  const { brand, category, recent } = catalogParams(query)
  if (brand) choices.push({ filter: 'brand', label: '不限品牌' })
  if (category) choices.push({ filter: 'category', label: '不限分类' })
  if (recent) choices.push({ filter: 'collection', label: '不限上架时间' })
  return choices.map(({ filter, label }) => {
    const next = { ...query }
    delete next[filter]
    return { filter, label, query: next, state: 'idle' }
  })
}

export async function checkAlternative(
  choice: Alternative,
  signal: AbortSignal,
  fetchPage: (params: ReturnType<typeof catalogParams>, signal: AbortSignal) => Promise<SearchExample[]>,
) {
  if (signal.aborted || (choice.state !== 'idle' && choice.state !== 'failed')) return
  choice.state = 'loading'
  try {
    const items = await fetchPage(catalogParams(choice.query), signal)
    if (signal.aborted) return
    choice.example = items.find(item => item.available === true)
    choice.state = 'done'
  } catch {
    if (!signal.aborted) choice.state = 'failed'
  }
}
