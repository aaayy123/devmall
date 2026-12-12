<script setup lang="ts">
import { ElDialog } from 'element-plus'
import 'element-plus/es/components/dialog/style/css'
import { computed, nextTick, onUnmounted, ref, watch } from 'vue'
import { errorText, http } from '@/api/http'
import {
  PICKING_LIMIT, canExportPicking, checkedTime, fillPickingSelection, pickableIds, pickingSections,
  pickingText, type PickingPreview,
} from '@/data/orderPicking'

const props = defineProps<{ orders: readonly { id: string; status: number }[] }>()
const eligible = computed(() => pickableIds(props.orders))
const selected = ref<string[]>([])
const open = ref(false)
const loading = ref(false)
const preview = ref<PickingPreview>()
const message = ref('')
const error = ref('')
const removed = ref(0)
const manualCopy = ref('')
const previewPane = ref<HTMLElement>()
const frame = ref<HTMLIFrameElement>()
const reasons = {
  UNAVAILABLE: '未找到可处理的订单',
  STATUS_CHANGED: '已不处于待发货状态',
  INVALID_ITEMS: '商品明细或件数异常',
}
let request: AbortController | undefined

function disabled(id: string) {
  return loading.value || !eligible.value.includes(id) ||
    (selected.value.length >= PICKING_LIMIT && !selected.value.includes(id))
}

function toggle(id: string) {
  if (disabled(id)) return
  removed.value = 0
  selected.value = selected.value.includes(id) ? selected.value.filter(value => value !== id) : [...selected.value, id]
}

defineExpose({ selected, disabled, toggle })

function close() {
  request?.abort()
  loading.value = open.value = false
  preview.value = undefined
  manualCopy.value = message.value = error.value = ''
  frame.value?.contentDocument?.body?.replaceChildren()
}

watch(eligible, ids => {
  const kept = selected.value.filter(id => ids.includes(id))
  if (kept.length === selected.value.length) return
  removed.value = selected.value.length - kept.length
  selected.value = kept
  close()
})
onUnmounted(() => request?.abort())

function printList(data: PickingPreview) {
  // Isolate the print document from staff navigation and unrelated orders.
  const target = frame.value?.contentWindow
  if (!target) throw new Error('Print frame unavailable')
  const doc = target.document
  doc.title = '自营拣货单'
  doc.body.replaceChildren()
  for (const section of pickingSections(data)) {
    const block = doc.createElement('section')
    block.style.cssText = 'font:14px/1.65 sans-serif;overflow-wrap:anywhere;margin:0 0 14px;break-inside:avoid'
    section.forEach((line, index) => {
      const row = doc.createElement(index === 0 ? 'strong' : 'div')
      row.textContent = line
      block.append(row)
    })
    doc.body.append(block)
  }
  target.print()
}

async function check(action: 'preview' | 'copy' | 'print' = 'preview') {
  if (loading.value || !selected.value.length) return
  const prior = preview.value
  request = new AbortController()
  const { signal } = request
  open.value = loading.value = true
  removed.value = 0
  manualCopy.value = error.value = message.value = ''
  try {
    const { data } = await http.post<PickingPreview>('/operations/orders/picking-list',
      { orderIds: selected.value }, { signal })
    if (signal.aborted) return
    preview.value = data
    if (action === 'preview') return
    if (!prior || !canExportPicking(prior, data)) {
      error.value = '订单信息已变化，已暂停导出。请核对下方更新后的清单。'
      return
    }
    if (action === 'copy') {
      const value = pickingText(data)
      try {
        await navigator.clipboard.writeText(value)
        if (!signal.aborted) message.value = '已复制规格汇总和分装明细。'
      } catch {
        if (!signal.aborted) {
          manualCopy.value = value
          await nextTick()
          previewPane.value?.querySelector('textarea')?.focus()
        }
      }
    } else {
      try {
        printList(data)
      } catch {
        error.value = '无法打开打印窗口，请复制拣货单后打印。'
      }
    }
  } catch (e: unknown) {
    if (!signal.aborted) {
      preview.value = undefined
      error.value = errorText(e)
    }
  } finally {
    if (!signal.aborted) {
      loading.value = false
      if (previewPane.value && (error.value || preview.value?.excluded.length)) previewPane.value.scrollTop = 0
    }
  }
}

function excludeUnavailable() {
  selected.value = preview.value?.packs.map(pack => pack.orderId) ?? []
  if (selected.value.length) void check()
  else close()
}
</script>

<template>
  <section v-if="eligible.length || removed" class="commerce-panel picking" aria-label="自营订单拣货">
    <div>
      <strong>待发货拣货 · 已选 {{ selected.length }} / {{ PICKING_LIMIT }} 单</strong>
      <p>按规格汇总，再按订单分装。生成清单不会发货。</p>
      <p v-if="removed" role="status">订单列表已变化，已取消勾选 {{ removed }} 单。</p>
    </div>
    <div v-if="eligible.length" class="pick-actions">
      <button type="button" class="demo-btn" :disabled="loading || selected.length >= Math.min(PICKING_LIMIT, eligible.length)"
        @click="selected = fillPickingSelection(selected, eligible); removed = 0">
        {{ eligible.length > PICKING_LIMIT ? `补选至 ${PICKING_LIMIT} 单` : '全选待发货' }}
      </button>
      <button type="button" class="demo-btn" :disabled="!selected.length || loading"
        @click="selected = []; removed = 0">清空选择</button>
      <button type="button" class="demo-btn demo-btn--primary" :disabled="!selected.length || loading"
        @click="check()">预览拣货单</button>
    </div>
  </section>

  <ElDialog :model-value="open" title="自营拣货单" width="min(780px, calc(100vw - 24px))"
    top="6vh" :close-on-click-modal="false" @close="close">
    <p v-if="loading" role="status">正在核对订单状态和数量…</p>
    <p v-if="message" role="status">{{ message }}</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <div v-if="preview" ref="previewPane" class="pick-preview">
      <div v-if="manualCopy">
        <p role="status">请手动复制下方拣货单。</p>
        <textarea readonly aria-label="手动复制拣货单" :value="manualCopy"
          @focus="($event.target as HTMLTextAreaElement).select()" />
      </div>
      <section v-if="preview.excluded.length" class="excluded" role="alert">
        <strong>以下 {{ preview.excluded.length }} 单未计入清单，请移除后重新核对。</strong>
        <p v-for="item in preview.excluded" :key="item.orderId">
          订单 {{ item.orderId }} · {{ reasons[item.reason] }}
        </p>
        <button type="button" class="demo-btn" :disabled="loading" @click="excludeUnavailable">
          {{ preview.packs.length ? '移除失效订单并复核' : '清空失效选择' }}
        </button>
      </section>
      <p v-if="preview.duplicates" role="status">已忽略 {{ preview.duplicates }} 个重复订单号。</p>
      <template v-if="preview.packs.length">
        <strong>{{ preview.packs.length }} 笔订单 · {{ preview.summary.length }} 个规格 · {{ preview.totalQuantity }} 件</strong>
        <p>{{ checkedTime(preview.checkedAt) }} 核对 · 复制或打印前会再次核对，不会自动发货。</p>
        <h3>按规格汇总</h3>
        <ul>
          <li v-for="row in preview.summary" :key="row.skuId">
            <div>{{ row.name }} · {{ row.spec }}<small>SKU {{ row.skuId }} · {{ row.orderCount }} 单</small></div>
            <strong>{{ row.quantity }} 件</strong>
          </li>
        </ul>
        <h3>按单分装</h3>
        <section v-for="pack in preview.packs" :key="pack.orderId" class="pack">
          <strong>订单 {{ pack.orderId }} · {{ pack.quantity }} 件</strong>
          <ul>
            <li v-for="row in pack.items" :key="row.skuId">
              <div>{{ row.name }} · {{ row.spec }}<small>SKU {{ row.skuId }}</small></div>
              <strong>{{ row.quantity }} 件</strong>
            </li>
          </ul>
        </section>
      </template>
    </div>
    <template #footer>
      <div class="pick-actions">
        <button type="button" class="demo-btn" @click="close">关闭</button>
        <button type="button" class="demo-btn" :disabled="loading" @click="check()">重新核对</button>
        <template v-if="preview?.packs.length && !preview.excluded.length">
          <button type="button" class="demo-btn" :disabled="loading" @click="check('copy')">复制拣货单</button>
          <button type="button" class="demo-btn demo-btn--primary" :disabled="loading"
            @click="check('print')">打印拣货单</button>
        </template>
      </div>
    </template>
  </ElDialog>
  <iframe v-if="open" ref="frame" class="print-frame" title="拣货单打印内容" tabindex="-1" aria-hidden="true" />
</template>

<style scoped>
.picking, .pick-actions, li {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
}
.picking, .pick-actions { flex-wrap: wrap; }
.picking { padding: 14px; }
.pick-actions { justify-content: flex-end; gap: 8px; }
.picking p, .pick-preview p, small { margin: 5px 0; color: var(--mall-muted); font-size: 13px; }
.pick-preview { max-height: 56vh; overflow: auto; overflow-wrap: anywhere; }
.pick-preview textarea { width: 100%; min-height: 100px; }
h3 { margin: 16px 0 8px; font-size: 16px; }
ul { padding: 0; margin: 0; list-style: none; }
li { padding: 9px 0; border-top: 1px solid var(--mall-border-muted); }
li strong { white-space: nowrap; color: var(--mall-accent); }
small { display: block; margin-bottom: 0; }
.excluded, .pack { margin-bottom: 10px; padding: 12px; background: var(--mall-canvas); border-radius: 8px; }
.pack ul { margin-top: 8px; }
.print-frame { position: fixed; height: 1px; width: 1px; opacity: 0; pointer-events: none; border: 0; }
</style>
