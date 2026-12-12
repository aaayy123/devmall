<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue'
import { errorText, http } from '@/api/http'
import { reviewDate, type PublicReviews } from '@/data/orderReviews'

const props = defineProps<{ productId: string; skuId: string; spec: string }>()
const onlySku = ref(false)
const rating = ref<number>()
const page = ref<PublicReviews>()
const error = ref('')
const loading = ref(false)
const skuFilter = computed(() => onlySku.value ? props.skuId : undefined)
let request: AbortController | undefined

async function load(more = false) {
  request?.abort()
  const current = new AbortController()
  request = current
  const before = more ? page.value?.nextCursor : undefined
  if (!more) page.value = undefined
  loading.value = true
  error.value = ''
  try {
    const { data } = await http.get<PublicReviews>('/catalog/products/' + encodeURIComponent(props.productId) + '/reviews',
      { params: { sku: skuFilter.value, rating: rating.value, before }, signal: current.signal })
    if (current.signal.aborted) return
    if (more && page.value) data.items = page.value.items.concat(data.items)
    page.value = data
  } catch (err: unknown) {
    if (!current.signal.aborted) error.value = errorText(err)
  } finally {
    if (!current.signal.aborted) loading.value = false
  }
}

watch(() => props.productId, () => { onlySku.value = false })
watch([() => props.productId, skuFilter], () => { rating.value = undefined })
watch([() => props.productId, skuFilter, rating], () => void load(), { immediate: true })
onUnmounted(() => request?.abort())
</script>

<template>
  <section class="commerce-panel product-reviews" aria-label="已购评价" :aria-busy="loading">
    <header>
      <h2>已购评价<span v-if="page"> · {{ page.total }} 条</span></h2>
      <label><input v-model="onlySku" type="checkbox" /> 只看当前规格「{{ spec }}」</label>
    </header>
    <p v-if="error" role="alert">{{ error }} <button type="button" class="demo-btn" @click="load()">重新加载</button></p>
    <template v-if="page?.total">
      <div class="summary">
        <div>
          <strong>{{ page.average.toFixed(1) }}</strong> / 5
          <p>仅统计已完成订单的公开评价</p>
          <button v-if="rating" class="demo-btn" type="button" @click="rating = undefined">查看全部星级</button>
        </div>
        <div class="distribution" role="group" aria-label="按星级筛选">
          <button v-for="star in [5, 4, 3, 2, 1]" :key="star" type="button" :aria-pressed="rating === star"
            :disabled="!page.counts[star - 1]" @click="rating = rating === star ? undefined : star">
            {{ star }} 星
            <progress aria-hidden="true" :max="page.total" :value="page.counts[star - 1] ?? 0" />
            <span>{{ page.counts[star - 1] }} 条</span>
          </button>
        </div>
      </div>
      <article v-for="item in page.items" :key="item.id">
        <header>
          <span><b>{{ item.rating }} 星</b> · {{ item.spec }}</span>
          <time :datetime="new Date(item.createdAt).toISOString()">{{ reviewDate.format(item.createdAt) }}</time>
        </header>
        <p>{{ item.content }}</p>
      </article>
      <button v-if="page.nextCursor" type="button" class="demo-btn" :disabled="loading" @click="load(true)">更多评价</button>
    </template>
    <p v-else-if="page">{{ onlySku ? '此规格暂无公开评价。' : '暂无公开评价，确认收货后可在订单详情分享购买体验。' }}</p>
    <p v-if="loading" role="status">正在读取评价…</p>
  </section>
</template>

<style scoped>
.product-reviews { margin-top: 18px; padding: 18px; min-width: 0; overflow-wrap: anywhere; }
header { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 10px; }
h2 { margin: 0; font-size: 19px; }
.summary { display: grid; gap: 20px; grid-template-columns: minmax(140px, 1fr) minmax(180px, 2fr); align-items: center; padding: 16px 0; }
.summary strong { font-size: 32px; }
.summary p, time, h2 span { color: var(--mall-muted); font-size: 14px; }
.distribution { display: grid; gap: 3px; }
.distribution button { display: grid; align-items: center; grid-template-columns: auto 1fr auto; gap: 12px; min-height: 32px; border: 1px solid transparent; border-radius: 8px; background: transparent; color: inherit; cursor: pointer; }
.distribution button[aria-pressed="true"], .distribution button:hover:not(:disabled) { border-color: var(--mall-accent); }
.distribution button:disabled { color: var(--mall-muted); cursor: default; }
progress { width: 100%; height: 12px; accent-color: var(--mall-accent); }
article { padding: 16px 0; border-top: 1px solid var(--mall-border, #ddd); }
article p { white-space: pre-wrap; line-height: 1.65; margin-bottom: 0; }
@media (max-width: 560px) { .summary { grid-template-columns: minmax(0, 1fr); gap: 8px; } }
</style>
