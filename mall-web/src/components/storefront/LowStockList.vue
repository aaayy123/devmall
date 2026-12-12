<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { errorText, http } from '@/api/http'
import { restockEstimate, type LowStockItem } from '@/data/stockPlan'
import CopyValueButton from './CopyValueButton.vue'
import StockRestockDialog from './StockRestockDialog.vue'

interface LowStockPage {
  items: LowStockItem[]
  nextSku: string | null
}

const props = defineProps<{ refreshToken: number }>()
const threshold = ref(10)
const appliedThreshold = ref(threshold.value)
const target = ref(20)
const releasePercent = ref(0)
const maxStock = 9_000_000_000_000_000
const cursors = ref<string[]>([])
const page = ref<LowStockPage>()
const selected = ref<LowStockItem>()
const loading = ref(false)
const error = ref('')
let request: AbortController | undefined

const validTarget = computed(() => Number.isSafeInteger(target.value) && target.value > 0 && target.value <= maxStock)
const estimates = computed(() => (page.value?.items ?? []).map(item => ({
  item,
  estimate: validTarget.value ? restockEstimate(item, target.value, releasePercent.value) : null,
})))
const plan = computed(() => {
  const lines = estimates.value.flatMap(({ item, estimate }) => {
    if (!estimate?.quantity) return []
    const product = (item.name + ' · ' + item.spec).replace(/[\r\n\t]+/g, ' ')
    return [`SKU ${item.skuId} ｜ ${product} ｜ 可售 ${item.availableQty}，预留 ${item.reservedQty}，拟补 ${estimate.quantity} 件，等待到货 ${item.waitingCount} 人`]
  })
  if (!lines.length) return ''
  const title = `备货试算 · 第 ${cursors.value.length + 1} 页 · 可售 ≤ ${appliedThreshold.value} 件 · 目标 ${target.value} 件 · 假设预留释放 ${releasePercent.value}%`
  return [title, ...lines].join('\n')
})

async function load() {
  request?.abort()
  request = new AbortController()
  const { signal } = request
  loading.value = true
  error.value = ''
  try {
    const { data } = await http.get<LowStockPage>('/operations/inventory/low-stock', {
      params: { threshold: appliedThreshold.value, afterSku: cursors.value.at(-1) }, signal,
    })
    if (!signal.aborted) page.value = data
  } catch (e: unknown) {
    if (!signal.aborted) error.value = errorText(e)
  } finally {
    if (!signal.aborted) loading.value = false
  }
}

function applyFilter() {
  appliedThreshold.value = threshold.value
  cursors.value = []
  void load()
}

function changePage(next: boolean) {
  if (next && page.value?.nextSku) cursors.value.push(page.value.nextSku)
  else if (!next) cursors.value.pop()
  void load()
}

onMounted(load)
watch(() => props.refreshToken, load)
onUnmounted(() => request?.abort())
</script>

<template>
  <section class="commerce-stack" aria-label="低库存规格">
    <form class="stock-filter" @submit.prevent="applyFilter">
      <label for="low-stock-threshold">可售量上限（件）</label>
      <input id="low-stock-threshold" v-model="threshold" type="number" inputmode="numeric"
        min="0" :max="maxStock" step="1" required />
      <button class="demo-btn" type="submit">筛选规格</button>
    </form>
    <p v-if="loading" role="status">正在查询库存…</p>
    <p v-else-if="error" role="alert">{{ error }} <button class="demo-btn" @click="load">重试</button></p>
    <template v-else-if="page">
      <p v-if="!page.items.length" role="status">
        {{ cursors.length ? '本页已无符合条件的规格。' : '暂无可售量 ≤ ' + appliedThreshold + ' 件的上架规格。' }}
      </p>
      <template v-else>
        <section class="commerce-panel stock-plan" aria-label="补货试算">
          <div class="plan-heading">
            <h2>补货试算</h2>
            <CopyValueButton v-if="plan" :value="plan" label="复制本页备货清单" />
          </div>
          <div class="plan-controls">
            <label class="stock-filter">目标可售量（件）
              <input v-model="target" type="number" inputmode="numeric" min="1" :max="maxStock" required />
            </label>
            <label class="release-control">假设预留释放
              <input v-model.number="releasePercent" type="range" min="0" max="100" step="10" />
              <strong>{{ releasePercent }}%</strong>
            </label>
          </div>
          <p v-if="!validTarget" role="alert">目标可售量须为 1 至 {{ maxStock }} 之间的整数。</p>
          <p v-else-if="!plan" role="status">按当前假设，本页所有规格均已达到目标。</p>
          <p v-else>订单取消时，预留库存会恢复可售。试算将每个规格的释放件数向下取整，实际到货后再入库。</p>
        </section>
        <div class="commerce-panel stock-list">
          <h2>已上架规格 · 可售量 ≤ {{ appliedThreshold }} 件</h2>
          <article v-for="{ item, estimate } in estimates" :key="item.skuId" class="stock-row">
            <div class="stock-product">
              <strong>{{ item.name }}</strong>
              <span>{{ item.spec }} · SKU {{ item.skuId }}</span>
            </div>
            <div class="stock-quantity">
              <strong>可售 {{ item.availableQty }} 件</strong>
              <span>预留 {{ item.reservedQty }} 件</span>
              <span v-if="item.waitingCount">等待到货 {{ item.waitingCount }} 人</span>
            </div>
            <div v-if="estimate" class="stock-quantity">
              <strong class="stock-gap">{{ estimate.quantity ? '拟补 ' + estimate.quantity + ' 件' : '无需补货' }}</strong>
              <span v-if="estimate.minimum !== estimate.maximum">
                假设释放 {{ estimate.released }} 件 · 缺口 {{ estimate.minimum }}–{{ estimate.maximum }} 件
              </span>
              <span v-else>目标 {{ target }} 件</span>
            </div>
            <button class="demo-btn" @click="selected = item">库存管理</button>
          </article>
        </div>
      </template>
      <nav v-if="cursors.length || page.nextSku" class="stock-pages" aria-label="低库存分页">
        <button class="demo-btn" :disabled="!cursors.length" @click="changePage(false)">上一页</button>
        <span>第 {{ cursors.length + 1 }} 页</span>
        <button class="demo-btn" :disabled="!page.nextSku" @click="changePage(true)">下一页</button>
      </nav>
    </template>
    <StockRestockDialog v-if="selected" :product-id="selected.productId" :sku-id="selected.skuId"
      @close="selected = undefined" @replenished="load" />
  </section>
</template>

<style scoped>
.stock-filter, .stock-pages { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; }
.stock-filter input {
  width: 120px;
  padding: 7px 10px;
  color: var(--mall-ink);
  background: var(--mall-surface);
  border: 1px solid var(--mall-border);
  border-radius: 7px;
  font: inherit;
}
.stock-plan { display: grid; gap: 12px; padding: 14px 16px; }
.plan-heading, .plan-controls, .release-control { display: flex; align-items: center; flex-wrap: wrap; gap: 12px; }
.plan-heading { justify-content: space-between; }
.plan-controls { column-gap: 32px; }
.release-control input { flex: 1; min-width: 64px; margin: 0; accent-color: var(--mall-accent); }
.release-control strong { min-width: 45px; font-variant-numeric: tabular-nums; }
.stock-plan p { margin: 0; color: var(--mall-muted); font-size: 14px; }
.stock-plan h2, .stock-list h2 { margin: 0; font-size: 16px; }
.stock-list h2 { padding: 14px 16px; }
.stock-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 16%) minmax(0, 28%) auto;
  align-items: center;
  gap: 12px 24px;
  padding: 14px 16px;
  border-top: 1px solid var(--mall-border-muted);
}
.stock-product, .stock-quantity { display: grid; gap: 4px; overflow-wrap: anywhere; }
.stock-row span { color: var(--mall-muted); font-size: 14px; }
.stock-quantity { font-variant-numeric: tabular-nums; }
.stock-gap { color: var(--mall-accent); }
.stock-row button { grid-column: -2; }
.stock-pages { justify-content: flex-end; }
@media (max-width: 760px) {
  .plan-controls { display: grid; }
  .stock-filter input { flex: 1; min-width: 70px; }
  .release-control input { width: 0; }
  .stock-row { grid-template-columns: minmax(0, 2fr) minmax(0, 3fr); gap: 12px; }
  .stock-product { grid-column: 1 / -1; }
  .stock-row button { grid-column: 1 / -1; }
}
</style>
