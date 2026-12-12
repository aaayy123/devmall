<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { errorText, http } from '@/api/http'
import { arrivalPath, type ArrivalState } from '@/api/stockArrival'
import { useDemoSession } from '@/stores/demoSession'

const props = defineProps<{ productId: string; skuId: string; available: boolean }>()
const emit = defineEmits<{ available: [] }>()
const session = useDemoSession()
const customer = computed(() => session.account?.role === 'customer' ? session.account.id : undefined)
const state = ref<ArrivalState>()
const busy = ref(false)
const error = ref('')
const cancelled = ref(false)
let generation = 0

async function request(method: 'GET' | 'PUT' | 'DELETE') {
  if (busy.value || !customer.value || props.available) return
  const current = generation
  busy.value = true
  error.value = ''
  try {
    const { data } = await http.request<ArrivalState>({ method, url: arrivalPath(props.productId, props.skuId) })
    if (generation !== current) return
    state.value = data
    cancelled.value = method === 'DELETE' && !data.subscribed
  } catch (err: unknown) {
    if (generation === current) error.value = errorText(err)
  } finally {
    if (generation === current) busy.value = false
  }
}

watch([customer, () => props.productId, () => props.skuId, () => props.available], (_, __, cleanup) => {
  cleanup(() => { generation++ })
  state.value = undefined
  cancelled.value = busy.value = false
  error.value = ''
  void request('GET')
}, { immediate: true })
</script>

<template>
  <section v-if="customer && !available" class="arrival-choice" aria-label="到货提醒" :aria-busy="busy">
    <template v-if="error">
      <span role="alert">{{ error }}</span>
      <button type="button" class="demo-btn" @click="request('GET')">重新查询</button>
    </template>
    <span v-else-if="!state" role="status">正在查询到货提醒…</span>
    <template v-else-if="state.available">
      <span role="status">该规格已恢复可售。</span>
      <button type="button" class="demo-btn demo-btn--primary" @click="emit('available')">刷新商品</button>
    </template>
    <template v-else>
      <span role="status">
        <template v-if="state.subscribed">已订阅此规格，到货后可在<RouterLink class="demo-link" :to="{ name: 'notifications' }">消息通知</RouterLink>查看。</template>
        <template v-else>{{ cancelled ? '已取消到货提醒。' : '此规格下次到货时提醒一次，不预留库存。' }}</template>
      </span>
      <button type="button" class="demo-btn" :class="{ 'demo-btn--primary': !state.subscribed }"
        :disabled="busy" @click="request(state.subscribed ? 'DELETE' : 'PUT')">
        {{ busy ? '处理中…' : state.subscribed ? '取消到货提醒' : '到货提醒我' }}
      </button>
    </template>
  </section>
</template>

<style scoped>
.arrival-choice { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; margin-top: 12px; font-size: 14px; }
.arrival-choice span { color: var(--mall-muted); }
</style>
