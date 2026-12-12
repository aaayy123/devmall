<script setup lang="ts">
import { onUnmounted, ref, watch } from 'vue'
import { errorText, http } from '@/api/http'
import { priceLabel } from '@/data/storefront'
import { useDemoCommerce } from '@/stores/demoCommerce'

interface SavedItem {
  skuId: string
  name: string
  spec: string
  quantity: number
  inCart: number
  priceCents: number | null
  restoreQuantity: number
  restoreToken: string | null
  discardToken: string
  unavailableReason: string | null
}
interface Page { items: SavedItem[]; next: string | null }

defineProps<{ blocked: boolean }>()
defineEmits<{
  refresh: []
  apply: [change: { action: 'RESTORE' | 'DISCARD'; skuId: string; token: string; quantity: number }]
}>()

const commerce = useDemoCommerce()
const items = ref<SavedItem[]>([])
const next = ref<string | null>(null)
const loading = ref(false)
const failure = ref('')
const removing = ref('')
let request: AbortController | undefined

async function load(more = false) {
  request?.abort()
  request = new AbortController()
  const { signal } = request
  loading.value = true
  removing.value = failure.value = ''
  try {
    const { data } = await http.get<Page>('/cart/saved', {
      signal, params: { after: more ? next.value : undefined },
    })
    if (signal.aborted) return
    items.value = more ? items.value.concat(data.items) : data.items
    next.value = data.next
  } catch (e: unknown) {
    if (signal.aborted) return
    items.value = []
    next.value = null
    failure.value = errorText(e)
  } finally {
    if (!signal.aborted) loading.value = false
  }
}

watch(() => commerce.cartLines, () => void load(), { immediate: true })
onUnmounted(() => request?.abort())
</script>

<template>
  <section v-if="items.length || failure" class="saved commerce-panel" aria-labelledby="saved-cart-heading"
    :aria-busy="loading">
    <header>
      <h2 id="saved-cart-heading">稍后再买</h2>
      <button type="button" class="demo-link" :disabled="blocked || loading" @click="$emit('refresh')">
        {{ loading ? '核对中…' : '刷新库存' }}
      </button>
    </header>
    <p v-if="failure" role="alert">暂时无法读取稍后再买清单。{{ failure }}</p>
    <p v-else>已保存至当前账号。商品不占库存，放回购物车后可自行结算。</p>
    <ul>
      <li v-for="item in items" :key="item.skuId">
        <div>
          <h3>{{ item.name }} · {{ item.spec }}</h3>
          <p>
            <span v-if="item.priceCents != null">现价 {{ priceLabel(item.priceCents / 100) }} · </span>
            保留 {{ item.quantity }} 件 · 车内 {{ item.inCart }} 件
          </p>
          <p v-if="item.unavailableReason">{{ item.unavailableReason }}</p>
          <p v-else-if="item.restoreQuantity < item.quantity">
            可放回 {{ item.restoreQuantity }} 件，其余 {{ item.quantity - item.restoreQuantity }} 件继续保留。
          </p>
        </div>
        <div class="actions">
          <template v-if="removing === item.discardToken">
            <span>移除保留的 {{ item.quantity }} 件？</span>
            <button type="button" class="demo-btn" :disabled="blocked || loading"
              @click="$emit('apply', { action: 'DISCARD', skuId: item.skuId, token: item.discardToken, quantity: item.quantity })">
              确认移除
            </button>
            <button type="button" class="demo-link" :disabled="blocked" @click="removing = ''">取消</button>
          </template>
          <template v-else>
            <button v-if="item.restoreToken" type="button" class="demo-btn demo-btn--primary"
              :disabled="blocked || loading"
              @click="$emit('apply', { action: 'RESTORE', skuId: item.skuId, token: item.restoreToken, quantity: item.restoreQuantity })">
              放回购物车 {{ item.restoreQuantity }} 件
            </button>
            <button type="button" class="demo-link" :disabled="blocked || loading"
              :aria-label="`从稍后再买移除 ${item.name} ${item.spec}`" @click="removing = item.discardToken">
              移除
            </button>
          </template>
        </div>
      </li>
    </ul>
    <button v-if="next" type="button" class="demo-btn" :disabled="blocked || loading" @click="load(true)">
      加载更多
    </button>
  </section>
</template>

<style scoped lang="less">
.saved { margin-top: 16px; padding: 16px; }
header, li, .actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
ul { margin: 14px 0 0; padding: 0; }
li { border-top: 1px solid var(--mall-border-muted); padding: 14px 0; overflow-wrap: anywhere; }
li:last-child { padding-bottom: 4px; }
h2, h3 { margin: 0; font-size: 16px; }
h3 { font-size: 15px; }
p { margin: 5px 0 0; font-size: 13px; color: var(--mall-muted); }
.actions { font-size: 14px; }
</style>
