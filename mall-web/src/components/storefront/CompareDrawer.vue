<script setup lang="ts">
import { isAxiosError } from 'axios'
import { onUnmounted, ref, watch } from 'vue'
import { http } from '@/api/http'
import { comparisonLimit, type Variant } from '@/data/comparison'
import { useComparison } from '@/data/useComparison'
import { priceLabel } from '@/data/storefront'

const comparison = useComparison()
const drawer = ref<HTMLDialogElement>()
const price = (cents: number) => priceLabel(cents / 100)

function refresh() {
  void comparison.refresh(async (id, signal) => {
    try {
      const { data } = await http.get<Variant[]>('/catalog/products/' + encodeURIComponent(id), { signal })
      return data
    } catch (error) {
      if (isAxiosError(error) && error.response?.status === 404) return []
      throw error
    }
  })
}

function open() {
  refresh()
  drawer.value?.showModal()
}

watch(() => comparison.entries.length, count => {
  if (!count) drawer.value?.close()
})
onUnmounted(() => comparison.cancel())
</script>

<template>
  <button v-if="comparison.entries.length" type="button" class="trigger demo-btn"
    aria-haspopup="dialog" @click="open">
    规格对比 <strong>{{ comparison.entries.length }}/{{ comparisonLimit }}</strong>
  </button>
  <dialog ref="drawer" aria-labelledby="compare-title" @close="comparison.cancel()">
    <header>
      <h2 id="compare-title">规格对比</h2>
      <button type="button" class="demo-btn" autofocus @click="drawer?.close()">继续逛</button>
    </header>
    <div class="body">
      <div class="tools">
        <p>最多对比 {{ comparisonLimit }} 个规格。刷新页面或切换账号后清空。</p>
        <button type="button" class="demo-link" :disabled="comparison.loading" @click="refresh">刷新价格与库存</button>
      </div>
      <p v-if="comparison.loading" role="status">正在核对规格和库存…</p>
      <ul>
        <li v-for="entry in comparison.entries" :key="entry.id + ':' + entry.skuId">
          <div class="info">
            <strong>{{ entry.current?.name ?? entry.name }}</strong>
            <span>{{ entry.current?.spec ?? entry.spec }}</span>
            <RouterLink v-if="entry.current" class="demo-link" @click="drawer?.close()"
              :to="{ name: 'product-detail', params: { id: entry.id }, query: { sku: entry.skuId } }">
              查看此规格
            </RouterLink>
          </div>
          <div class="status">
            <span v-if="entry.state === 'loading'">核对中…</span>
            <span v-else-if="entry.state === 'missing'">已下架或规格不可用</span>
            <span v-else-if="entry.state === 'failed'" role="alert">查询失败，请刷新重试</span>
            <template v-else-if="entry.current">
              <strong>{{ price(entry.current.priceCents) }}</strong>
              <span v-if="!entry.current.available">暂时缺货</span>
              <span v-else-if="comparison.loading || comparison.inStock.length < 2">有货</span>
              <span v-else-if="entry.current.priceCents === comparison.lowest" class="lowest">有货中最低价</span>
              <span v-else>比最低价高 {{ price(entry.current.priceCents - comparison.lowest) }}</span>
            </template>
          </div>
          <div class="actions">
            <label v-if="entry.current?.available">
              <input v-model="entry.included" type="checkbox" :aria-label="'计入合计 ' + entry.current.name + ' ' + entry.current.spec" />
              计入合计
            </label>
            <button type="button" class="demo-link" :aria-label="'移除 ' + entry.name + ' ' + entry.spec"
              @click="comparison.remove(entry)">移除</button>
          </div>
        </li>
      </ul>
      <section aria-label="预算试算">
        <label>总预算（元）
          <input v-model="comparison.budget" inputmode="decimal" placeholder="选填" :aria-invalid="comparison.budgetCents === null" />
        </label>
        <p v-if="comparison.budgetCents === null" role="alert">请输入非负金额，整数不超过 12 位，最多两位小数。</p>
        <div v-if="!comparison.loading" class="summary" aria-live="polite">
          <strong v-if="comparison.selected.length">{{ comparison.selected.length }} 件现价合计 {{ price(comparison.total) }}</strong>
          <span v-else>还没有计入合计的有货规格。</span>
          <template v-if="comparison.balance !== undefined">
            <strong v-if="comparison.balance < 0">超出预算 {{ price(-comparison.balance) }}</strong>
            <strong v-else-if="comparison.balance > 0" class="lowest">剩余预算 {{ price(comparison.balance) }}</strong>
            <strong v-else>刚好用完预算</strong>
          </template>
        </div>
        <p>只计算已勾选且确认有货的规格，每款一件。未计算优惠和运费，实际到手价以结算页为准。</p>
      </section>
    </div>
  </dialog>
</template>

<style scoped>
.trigger { position: fixed; z-index: 9; right: 18px; bottom: calc(18px + env(safe-area-inset-bottom)); gap: 8px; min-height: 42px; padding: 8px 14px; border-radius: 24px; box-shadow: var(--mall-shadow-floating); color: var(--mall-accent); border-color: var(--mall-accent-border); background: var(--mall-surface); }
.trigger strong { padding: 3px 8px; border-radius: 16px; background: var(--mall-tint); }
dialog { margin: 0 0 0 auto; padding: 0; border: 0; border-left: 1px solid var(--mall-border); width: min(680px, 100vw); max-width: 100%; height: 100dvh; max-height: 100%; background: var(--mall-surface); color: var(--mall-ink); overscroll-behavior: contain; }
dialog::backdrop { background: #0f172a66; }
header, .tools, .summary { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 8px; }
header { position: sticky; top: 0; background: var(--mall-surface); padding: 16px 22px; border-bottom: 1px solid var(--mall-border-muted); }
h2 { margin: 0; font-size: 20px; }
.body { display: grid; gap: 16px; padding: 20px 22px; font-size: 14px; }
p { margin: 0; font-size: 13px; color: var(--mall-muted); line-height: 1.6; }
ul { list-style: none; padding: 0; margin: 0; }
li { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, .8fr) auto; align-items: center; gap: 12px; padding: 16px 0; border-bottom: 1px solid var(--mall-border-muted); overflow-wrap: anywhere; }
.info, .status, .actions { display: grid; justify-items: start; gap: 5px; }
.info span, .status span { color: var(--mall-muted); }
.status strong, .summary strong { font-size: 16px; font-variant-numeric: tabular-nums; }
.status .lowest, .lowest { color: var(--mall-success-text); }
label { display: flex; align-items: center; flex-wrap: wrap; gap: 6px; }
input[type=checkbox] { margin: 0; width: 16px; height: 16px; accent-color: var(--mall-accent); }
button:disabled { opacity: .6; cursor: default; }
.demo-link { min-height: 26px; display: inline-flex; align-items: center; }
section { display: grid; gap: 12px; padding: 16px; background: var(--mall-canvas); border-radius: 12px; }
section input { width: min(180px, 100%); padding: 8px; border: 1px solid var(--mall-border); border-radius: 6px; color: inherit; background: var(--mall-surface); font: inherit; }
@media (max-width: 540px) {
  header, .body { padding: 14px; }
  li { grid-template-columns: minmax(0, 1fr) minmax(0, .9fr); gap: 8px; }
  .status { justify-items: end; text-align: right; }
  .actions { grid-column: 1 / -1; display: flex; flex-wrap: wrap; gap: 14px; justify-content: space-between; }
  .demo-link, .actions label { min-height: 34px; }
}
</style>
