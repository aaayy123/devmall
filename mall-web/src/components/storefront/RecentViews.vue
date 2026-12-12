<script setup lang="ts">
import { isAxiosError } from 'axios'
import { computed, onUnmounted, ref, watch } from 'vue'
import { http } from '@/api/http'
import { useDemoSession } from '@/stores/demoSession'
import { useRecentViews } from '@/data/useRecentViews'
import { priceLabel, type DemoProduct } from '@/data/storefront'
import type { Visit } from '@/data/recentViews'
import type { Variant } from '@/data/comparison'

const props = defineProps<{ product?: DemoProduct }>()
const session = useDemoSession()
const recent = useRecentViews()
const panel = ref<HTMLDialogElement>()
const visible = ref(false)
const confirmClear = ref(false)
const variants = ref(new Map<string, Variant[] | null>())
const timestamp = new Intl.DateTimeFormat('zh-CN', { month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit' })
const rows = computed(() => (recent.history?.items ?? []).map(item => {
  const options = variants.value.get(item.productId)
  const current = options?.find(p => p.id === item.productId && p.skuId === item.skuId)
  return { item, current, failed: options === null, loading: options === undefined }
}))
let request: AbortController | undefined

watch([() => props.product?.id, () => props.product?.skuId], ([productId, skuId]) => {
  if (productId && skuId) void recent.run({ kind: 'record', productId, skuId })
}, { immediate: true })

function close() {
  visible.value = false
  confirmClear.value = false
  request?.abort()
  variants.value.clear()
  panel.value?.close()
}
watch(() => session.account?.id, close, { flush: 'sync' })
onUnmounted(() => request?.abort())

async function reload() {
  request?.abort()
  request = new AbortController()
  const { signal } = request
  confirmClear.value = false
  variants.value.clear()
  await recent.run({ kind: 'read' })
  if (signal.aborted || recent.error) return
  const ids = new Set(recent.history?.items.map(item => item.productId))
  await Promise.all([...ids].map(async id => {
    try {
      const { data } = await http.get<Variant[]>('/catalog/products/' + encodeURIComponent(id), { signal })
      if (!signal.aborted) variants.value.set(id, data)
    } catch (error) {
      if (!signal.aborted) variants.value.set(id, isAxiosError(error) && error.response?.status === 404 ? [] : null)
    }
  }))
}

function open() {
  panel.value?.showModal()
  visible.value = true
  void reload()
}

async function change(action: 'clear' | 'toggle' | Visit) {
  confirmClear.value = false
  if (action === 'clear') await recent.run({ kind: 'clear' })
  else if (action === 'toggle') await recent.run({ kind: 'preference', enabled: !recent.history?.enabled })
  else await recent.run({ kind: 'remove', productId: action.productId, skuId: action.skuId })
  if (visible.value && !recent.error && rows.value.some(row => row.loading)) await reload()
}
</script>

<template>
  <template v-if="!session.account || session.account.role === 'customer'">
    <button class="recent-trigger demo-btn" type="button" aria-haspopup="dialog" @click="open">
      最近浏览{{ recent.history?.enabled === false ? '（已停用）' : '' }}
    </button>
    <span v-if="product && recent.error && !visible" role="status">{{ recent.error }}</span>
    <dialog ref="panel" aria-labelledby="recent-heading" @close="close">
      <header>
        <h2 id="recent-heading">最近浏览</h2>
        <button class="demo-btn" type="button" autofocus @click="close">关闭</button>
      </header>
      <p>{{ session.account ? '登录本账号可跨设备查看。' : '仅保存在当前标签页，登录时清除游客记录。' }}最多保留 10 个规格。</p>
      <p v-if="recent.temporary" role="status">标签页存储不可用，记录和偏好仅在刷新前有效。</p>
      <div class="tools">
        <label v-if="recent.history">
          <input type="checkbox" :checked="recent.history.enabled" :disabled="recent.busy"
            @change="change('toggle')" />
          记录浏览
        </label>
        <button type="button" class="demo-link" :disabled="recent.busy" @click="reload">刷新记录与现价</button>
        <button v-if="rows.length" type="button" class="demo-link" :disabled="recent.busy"
          @click="confirmClear = true">清空记录</button>
      </div>
      <p v-if="recent.history?.enabled === false">已停止新增记录。已有记录可单独移除或清空。</p>
      <div v-if="confirmClear" class="tools" role="group" aria-label="清空确认">
        <span>清空后无法恢复，确定继续吗？</span>
        <button type="button" class="demo-btn" @click="confirmClear = false">取消</button>
        <button type="button" class="demo-btn" :disabled="recent.busy" @click="change('clear')">确认清空</button>
      </div>
      <p v-if="recent.error" role="alert">{{ recent.error }}</p>
      <p v-else-if="recent.busy" role="status">正在同步浏览记录…</p>
      <p v-else-if="!rows.length" role="status">还没有浏览记录。</p>
      <ul v-else>
        <li v-for="{ item, current, failed, loading } in rows" :key="item.productId + ':' + item.skuId">
          <div>
            <small>{{ timestamp.format(item.viewedAt) }}</small>
            <template v-if="current">
              <RouterLink class="demo-link" @click="close"
                :to="{ name: 'product-detail', params: { id: item.productId }, query: { sku: item.skuId } }">
                {{ current.name }} · {{ current.spec }}
              </RouterLink>
              <span>现价 {{ priceLabel(current.priceCents / 100) }} · {{ current.available ? '有货' : '暂时缺货' }}</span>
            </template>
            <span v-else-if="loading">正在核对价格与库存…</span>
            <span v-else>{{ failed ? '查询失败，请刷新重试' : '商品已下架或规格不可用' }} · 规格 {{ item.skuId }}</span>
          </div>
          <button type="button" class="demo-btn" @click="change(item)"
            :aria-label="'移除 ' + (current ? current.name + ' ' + current.spec : item.skuId)">移除</button>
        </li>
      </ul>
    </dialog>
  </template>
</template>

<style scoped>
.recent-trigger { font-size: 13px; min-height: 38px; padding-inline: 9px; }
dialog { width: min(540px, calc(100vw - 24px)); max-width: 100%; max-height: 88dvh; margin: auto; border: 1px solid var(--mall-border); border-radius: 14px; padding: 0 18px 18px; background: var(--mall-surface); color: var(--mall-ink); font-size: 14px; overscroll-behavior: contain; }
dialog::backdrop { background: #0f172a66; }
header, li, .tools, label { display: flex; gap: 10px; align-items: center; }
header, li { justify-content: space-between; padding: 12px 0; }
header { position: sticky; top: 0; background: var(--mall-surface); }
h2 { margin: 0; font-size: 20px; }
p, small, [role=status] { color: var(--mall-muted); font-size: 13px; }
p { margin: 4px 0 10px; }
.tools { gap: 6px 16px; flex-wrap: wrap; margin-bottom: 8px; }
.tools button, label { min-height: 36px; }
label { gap: 6px; }
input { width: 16px; height: 16px; accent-color: var(--mall-accent); margin: 0; }
ul { list-style: none; margin: 0; padding: 0; }
li { border-top: 1px solid var(--mall-border-muted); }
li > div { display: grid; min-width: 0; gap: 5px; overflow-wrap: anywhere; }
button:disabled { opacity: .55; cursor: default; }
</style>
