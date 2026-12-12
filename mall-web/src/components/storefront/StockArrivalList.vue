<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { errorText, http } from '@/api/http'
import { arrivalPath, type ArrivalState, type WaitingPage, type WaitingSubscription } from '@/api/stockArrival'
import { useDemoSession } from '@/stores/demoSession'

const props = defineProps<{ refreshVersion: number }>()
const session = useDemoSession()
const customer = computed(() => session.account?.role === 'customer' ? session.account.id : undefined)
const open = ref(false)
const rows = ref<WaitingSubscription[]>([])
const next = ref<string | null>(null)
const busy = ref(false)
const error = ref('')
const feedback = ref('')
let generation = 0

async function load(before?: string) {
  if (busy.value || !customer.value) return
  const current = generation
  busy.value = true
  error.value = feedback.value = ''
  try {
    const { data } = await http.get<WaitingPage>('/products/arrival-subscriptions', { params: { before } })
    if (generation !== current) return
    rows.value = before ? rows.value.concat(data.items) : data.items
    next.value = data.nextCursor
  } catch (err: unknown) {
    if (generation === current) error.value = errorText(err)
  } finally {
    if (generation === current) busy.value = false
  }
}

async function cancel(row: WaitingSubscription) {
  if (busy.value || !customer.value) return
  const current = generation
  busy.value = true
  error.value = feedback.value = ''
  try {
    const { data } = await http.delete<ArrivalState>(arrivalPath(row.productId, row.skuId),
      { params: { subscription: row.id } })
    if (generation !== current) return
    rows.value = rows.value.filter(item => item.id !== row.id)
    if (data.subscribed) feedback.value = '此规格已有新的订阅，刷新通知后可查看。'
    else if (data.available) feedback.value = '该规格已恢复可售，刷新通知可查看到货记录。'
    else feedback.value = '已取消此规格的到货提醒。'
  } catch (err: unknown) {
    if (generation === current) error.value = errorText(err)
  } finally {
    if (generation === current) busy.value = false
  }
}

watch([customer, open, () => props.refreshVersion], (_, __, cleanup) => {
  cleanup(() => { generation++ })
  rows.value = []
  next.value = null
  busy.value = false
  error.value = feedback.value = ''
  if (open.value) void load()
}, { immediate: true })
</script>

<template>
  <section v-if="customer" class="commerce-panel arrivals">
    <button class="demo-btn" type="button" :aria-expanded="open" aria-controls="waiting-arrivals" @click="open = !open">
      {{ open ? '收起到货订阅' : '管理到货订阅' }}
    </button>
    <div v-if="open" id="waiting-arrivals" :aria-busy="busy">
      <p v-if="feedback" role="status">{{ feedback }}</p>
      <p v-if="error" role="alert">{{ error }} <button class="demo-btn" @click="load()">重新查询</button></p>
      <p v-if="!busy && !error && !rows.length && !next">暂无等待到货的规格。</p>
      <div v-for="row in rows" :key="row.id" class="waiting-row">
        <RouterLink class="demo-link" :to="{ name: 'product-detail', params: { id: row.productId }, query: { sku: row.skuId } }">
          {{ row.name }} · {{ row.spec }}
        </RouterLink>
        <button type="button" class="demo-btn" :disabled="busy" @click="cancel(row)">取消提醒</button>
      </div>
      <p v-if="busy" role="status">正在更新订阅…</p>
      <button v-else-if="next" type="button" class="demo-btn" @click="load(next)">加载更多</button>
    </div>
  </section>
</template>

<style scoped>
.arrivals { padding: 16px; margin-bottom: 16px; }
.arrivals p { color: var(--mall-muted); font-size: 14px; }
.waiting-row { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: 8px; margin: 12px 0; overflow-wrap: anywhere; }
</style>
