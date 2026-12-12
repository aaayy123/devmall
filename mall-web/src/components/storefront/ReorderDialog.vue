<script setup lang="ts">
import { isAxiosError } from 'axios'
import { ElDialog } from 'element-plus'
import 'element-plus/es/components/dialog/style/css'
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { errorText, http } from '@/api/http'
import { priceLabel } from '@/data/storefront'
import { useDemoCommerce, type OrderResponse } from '@/stores/demoCommerce'
import { useDemoSession } from '@/stores/demoSession'

interface Preview {
  original: OrderResponse['items'][number]
  currentName: string | null
  currentSpec: string | null
  currentPriceCents: number | null
  inCart: number
  maxAdd: number
  unavailableReason: string | null
  quoteToken: string | null
}
interface Choice { skuId: string; quantity: number; quoteToken: string }
interface Attempt { key: string; items: Choice[] }

const props = defineProps<{ orderId: string }>()
const emit = defineEmits<{ close: [] }>()
const commerce = useDemoCommerce()
const endpoint = '/cart/reorders/' + encodeURIComponent(props.orderId)
const storageKey = `devmall:reorder:${useDemoSession().account?.id}:${props.orderId}`
const abort = new AbortController()
const lines = ref<(Preview & { checked: boolean; quantity: number })[]>([])
const selected = computed(() => lines.value.filter(line => line.checked))
const valid = computed(() => selected.value.length > 0 && selected.value.every(line =>
  line.quoteToken && Number.isInteger(line.quantity) && line.quantity >= 1 && line.quantity <= line.maxAdd))
const total = computed(() => selected.value.reduce((sum, line) =>
  sum + (line.currentPriceCents ?? 0) * line.quantity, 0))
const pending = ref<Attempt>()
const loading = ref(false)
const saving = ref(false)
const added = ref(0)
const error = ref('')

function remember(attempt?: Attempt) {
  pending.value = attempt
  try {
    if (attempt) sessionStorage.setItem(storageKey, JSON.stringify(attempt))
    else sessionStorage.removeItem(storageKey)
  } catch { /* The current dialog still retains the request for a safe retry. */ }
}

async function preview() {
  if (loading.value || saving.value || pending.value) return
  error.value = ''
  loading.value = true
  try {
    const { data } = await http.get<Preview[]>(endpoint, { signal: abort.signal })
    lines.value = data.map(line => ({
      ...line,
      quantity: line.maxAdd,
      checked: line.maxAdd > 0 && line.maxAdd === line.original.quantity && !line.inCart &&
        line.currentPriceCents === line.original.priceCents && line.currentName === line.original.name &&
        line.currentSpec === line.original.spec,
    }))
  } catch (e: unknown) {
    error.value = errorText(e)
  } finally {
    loading.value = false
  }
}

async function submit() {
  if (saving.value || loading.value || added.value || (!pending.value && !valid.value)) return
  const attempt = pending.value ?? {
    key: crypto.randomUUID(),
    items: selected.value.map(line => ({
      skuId: line.original.skuId, quantity: line.quantity, quoteToken: line.quoteToken!,
    })),
  }
  remember(attempt)
  error.value = ''
  saving.value = true
  try {
    await http.post(endpoint, { items: attempt.items }, {
      headers: { 'Idempotency-Key': attempt.key, 'X-Request-Nonce': crypto.randomUUID(), 'X-Request-Time': Date.now() },
      signal: abort.signal,
    })
    remember()
    added.value = attempt.items.reduce((sum, item) => sum + item.quantity, 0)
    await commerce.refreshCart()
  } catch (e: unknown) {
    const status = isAxiosError(e) ? e.response?.status : undefined
    if (status && [400, 403, 404, 409].includes(status)) {
      remember()
      lines.value = []
    }
    error.value = status === 409 ? '商品或购物车信息已变化，请重新核对后加购。' : errorText(e)
  } finally {
    saving.value = false
  }
}

onMounted(() => {
  try {
    const stored = sessionStorage.getItem(storageKey)
    if (stored) {
      const attempt = JSON.parse(stored) as Attempt
      if (typeof attempt.key === 'string' && Array.isArray(attempt.items) && attempt.items.length > 0 &&
          attempt.items.every(item => item.skuId && item.quoteToken && Number.isInteger(item.quantity))) {
        pending.value = attempt
        return
      }
    }
  } catch { /* An unavailable or malformed saved request cannot be retried. */ }
  void preview()
})
onUnmounted(() => abort.abort())
</script>

<template>
  <ElDialog :model-value="true" title="再买一单" width="min(660px, calc(100vw - 28px))"
    :show-close="!saving" :close-on-click-modal="false" :close-on-press-escape="!saving" @close="emit('close')">
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="loading" role="status">正在核对现价、规格和可售数量…</p>
    <p v-else-if="added" role="status">已将 {{ added }} 件商品加入购物车。</p>
    <template v-else-if="pending">
      <p role="status">{{ saving ? '正在加入购物车…' : '上次加购结果待确认。重试沿用原请求，同一批商品只添加一次。' }}</p>
      <ul v-if="!saving">
        <li v-for="item in pending.items" :key="item.skuId">SKU {{ item.skuId }} × {{ item.quantity }}</li>
      </ul>
    </template>
    <template v-else-if="lines.length">
      <p class="reorder-intro">选择要加购的规格。信息有变化、数量受限或购物车中已有的商品需要手动勾选。</p>
      <ul class="reorder-list">
        <li v-for="line in lines" :key="line.original.skuId">
          <label>
            <input v-model="line.checked" type="checkbox" :disabled="!line.maxAdd" />
            <strong>{{ line.original.name }} · {{ line.original.spec }}</strong>
          </label>
          <div class="reorder-info">
            <span>原单 {{ priceLabel(line.original.priceCents / 100) }} × {{ line.original.quantity }}</span>
            <span v-if="line.currentName && (line.currentName !== line.original.name || line.currentSpec !== line.original.spec)">
              现商品 {{ line.currentName }} · {{ line.currentSpec }}
            </span>
            <strong v-if="line.currentPriceCents !== null">现价 {{ priceLabel(line.currentPriceCents / 100) }}</strong>
            <span v-if="line.inCart">购物车已有 {{ line.inCart }} 件</span>
            <span v-if="line.unavailableReason">{{ line.unavailableReason }}</span>
            <span v-else>本次可加 {{ line.maxAdd }} 件</span>
          </div>
          <label v-if="line.maxAdd" class="reorder-quantity">加购数量
            <input v-model="line.quantity" type="number" :aria-label="line.original.spec + ' 加购数量'"
              min="1" :max="line.maxAdd" step="1" :disabled="!line.checked" />
          </label>
        </li>
      </ul>
      <p v-if="valid" role="status">已选 {{ selected.length }} 个规格 · 按现价合计 {{ priceLabel(total / 100) }}</p>
      <p v-else-if="selected.length" role="alert">请输入 1 至本次可加数量之间的整数。</p>
    </template>
    <p v-else-if="!error">这笔订单暂时没有可再购的商品。</p>
    <template #footer>
      <div class="reorder-actions">
        <button class="demo-btn" :disabled="saving" @click="emit('close')">关闭</button>
        <RouterLink v-if="added || (pending && !saving)" class="demo-btn" :to="{ name: 'cart' }">查看购物车</RouterLink>
        <button v-if="pending" class="demo-btn demo-btn--primary" :disabled="saving" @click="submit">重试加购</button>
        <template v-else-if="!added && !loading">
          <button class="demo-btn" @click="preview">重新核对</button>
          <button v-if="lines.length" class="demo-btn demo-btn--primary" :disabled="!valid" @click="submit">
            加入购物车
          </button>
        </template>
      </div>
    </template>
  </ElDialog>
</template>

<style scoped>
.reorder-intro { margin-top: 0; }
.reorder-list { max-height: 48vh; overflow-y: auto; list-style: none; padding: 0; margin: 0; }
.reorder-list li { padding: 14px 0; border-top: 1px solid var(--mall-border-muted); overflow-wrap: anywhere; }
.reorder-list label, .reorder-info, .reorder-actions { display: flex; align-items: center; gap: 8px; }
.reorder-info, .reorder-quantity { flex-wrap: wrap; margin: 8px 0 0 24px; }
.reorder-info span { color: var(--mall-muted); }
.reorder-info strong { color: var(--mall-accent); }
.reorder-quantity input { width: 75px; padding: 5px; border: 1px solid var(--mall-border); border-radius: 6px; }
.reorder-actions { justify-content: flex-end; flex-wrap: wrap; }
</style>
