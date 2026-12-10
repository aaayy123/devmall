<script setup lang="ts">
import { isAxiosError } from 'axios'
import { ElButton, ElDialog, ElInput, ElInputNumber, ElOption, ElSelect } from 'element-plus'
import 'element-plus/es/components/button/style/css'
import 'element-plus/es/components/dialog/style/css'
import 'element-plus/es/components/input/style/css'
import 'element-plus/es/components/input-number/style/css'
import 'element-plus/es/components/option/style/css'
import 'element-plus/es/components/select/style/css'
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { errorText, http } from '@/api/http'
import { useDemoSession } from '@/stores/demoSession'

interface Variant {
  id: string
  spec: string
  capacityQty: number | null
  availableQty: number | null
  reservedQty: number | null
  soldQty: number | null
}

interface InventoryPage {
  variants: Variant[]
  nextSku: string | null
}

interface Restock {
  id: string
  quantity: number
  reason: string
  createdAt: number | string
  actorId: string
}

interface HistoryPage {
  entries: Restock[]
  nextCursor: string | null
}

interface RestockAttempt {
  key: string
  quantity: number
  reason: string
}

const props = defineProps<{ productId: string }>()
const emit = defineEmits<{ close: []; replenished: [] }>()
const session = useDemoSession()
const operatorId = session.account?.id
const endpoint = `/operations/products/${encodeURIComponent(props.productId)}/inventory`
const abort = new AbortController()
const maxQuantity = 100_000
const maxReasonLength = 200
const dateFormat = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' })

const inventory = ref<Variant[]>([])
const inventoryLoaded = ref(false)
const loadingInventory = ref(false)
const inventoryError = ref('')
const afterSku = ref<string | null>(null)
const nextSku = ref<string | null>(null)
const previousPages = ref<(string | null)[]>([])
const selectedId = ref('')
const selected = computed(() => inventory.value.find(variant => variant.id === selectedId.value))

const entries = ref<Restock[]>([])
const nextHistory = ref<string | null>(null)
const loadingHistory = ref(false)
const historyError = ref('')
const exporting = ref(false)
const exportError = ref('')
let historyRequest = 0

const quantity = ref<number>()
const reason = ref('')
const attempt = ref<RestockAttempt>()
const saving = ref(false)
const submitError = ref('')
const notice = ref('')

function restocks(sku: string) {
  return `${endpoint}/${encodeURIComponent(sku)}/restocks`
}

function attemptStorageKey(sku: string) {
  return `devmall:restock:${operatorId}:${props.productId}:${sku}`
}

function readAttempt(sku: string): RestockAttempt | undefined {
  if (!operatorId || !sku) return
  try {
    const stored = sessionStorage.getItem(attemptStorageKey(sku))
    if (!stored) return
    const saved = JSON.parse(stored) as Partial<RestockAttempt> | null
    if (typeof saved?.key === 'string' && typeof saved.quantity === 'number' &&
        Number.isSafeInteger(saved.quantity) && saved.quantity >= 1 && saved.quantity <= maxQuantity &&
        typeof saved.reason === 'string' && saved.reason.length >= 2 && saved.reason.length <= maxReasonLength) {
      return { key: saved.key, quantity: saved.quantity, reason: saved.reason }
    }
  } catch { /* Session storage can be unavailable in a restricted browser. */ }
}

function saveAttempt(sku: string, value?: RestockAttempt) {
  attempt.value = value
  if (!operatorId) return
  try {
    const storageKey = attemptStorageKey(sku)
    if (value) sessionStorage.setItem(storageKey, JSON.stringify(value))
    else sessionStorage.removeItem(storageKey)
  } catch { /* The open dialog can still safely retry with its in-memory attempt. */ }
}

async function loadInventory(cursor = afterSku.value) {
  if (loadingInventory.value) return false
  loadingInventory.value = true
  inventoryError.value = ''
  try {
    const { data } = await http.get<InventoryPage>(endpoint, {
      params: { afterSku: cursor ?? undefined }, signal: abort.signal,
    })
    inventory.value = data.variants
    afterSku.value = cursor
    nextSku.value = data.nextSku
    inventoryLoaded.value = true
    if (!inventory.value.some(variant => variant.id === selectedId.value)) {
      selectedId.value = inventory.value[0]?.id ?? ''
    }
    return true
  } catch (error: unknown) {
    inventoryError.value = errorText(error)
    return false
  } finally {
    loadingInventory.value = false
  }
}

async function navigateInventory(direction: 'next' | 'previous') {
  if (loadingInventory.value || saving.value) return
  const cursor = direction === 'next' ? nextSku.value : previousPages.value.at(-1)
  if (cursor === undefined || (direction === 'next' && cursor === null)) return
  const from = afterSku.value
  if (!(await loadInventory(cursor))) return
  if (direction === 'next') previousPages.value.push(from)
  else previousPages.value.pop()
}

async function loadHistory(append = false) {
  const sku = selectedId.value
  if (!sku || (append && !nextHistory.value)) return
  const request = ++historyRequest
  loadingHistory.value = true
  historyError.value = ''
  try {
    const { data } = await http.get<HistoryPage>(restocks(sku), {
      params: { before: append ? nextHistory.value : undefined }, signal: abort.signal,
    })
    if (request !== historyRequest) return
    entries.value = append ? [...entries.value, ...data.entries] : data.entries
    nextHistory.value = data.nextCursor
  } catch (error: unknown) {
    if (request === historyRequest) historyError.value = errorText(error)
  } finally {
    if (request === historyRequest) loadingHistory.value = false
  }
}

async function exportHistory() {
  const sku = selectedId.value
  if (!sku || exporting.value) return
  exporting.value = true
  exportError.value = ''
  try {
    const { data } = await http.get<Blob>(restocks(sku) + '/export', { responseType: 'blob', signal: abort.signal })
    const url = URL.createObjectURL(data)
    const download = document.createElement('a')
    download.href = url
    download.download = `restocks-${sku}.csv`
    document.body.append(download)
    download.click()
    download.remove()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  } catch (e: unknown) {
    if (sku === selectedId.value) exportError.value = errorText(e)
  } finally {
    exporting.value = false
  }
}

watch(selectedId, sku => {
  historyRequest++
  loadingHistory.value = false
  entries.value = []
  nextHistory.value = null
  historyError.value = ''
  exportError.value = ''
  submitError.value = ''
  notice.value = ''
  attempt.value = readAttempt(sku)
  quantity.value = attempt.value?.quantity
  reason.value = attempt.value?.reason ?? ''
  if (sku) void loadHistory()
}, { flush: 'sync' })

async function submit() {
  const variant = selected.value
  if (!variant || saving.value || loadingInventory.value || (variant.capacityQty === null && !attempt.value)) return
  submitError.value = ''
  notice.value = ''
  let request = attempt.value
  if (!request) {
    const amount = quantity.value
    const description = reason.value.trim()
    if (amount === undefined || !Number.isSafeInteger(amount) || amount < 1 || amount > maxQuantity) {
      submitError.value = '补货数量须为 1 到 100,000 之间的整数。'
      return
    }
    if (description.length < 2 || description.length > maxReasonLength) {
      submitError.value = `请输入 2 到 ${maxReasonLength} 个字符的补货原因。`
      return
    }
    request = { key: crypto.randomUUID(), quantity: amount, reason: description }
    saveAttempt(variant.id, request)
  }

  saving.value = true
  try {
    const { data } = await http.post<Restock>(restocks(variant.id), {
      quantity: request.quantity, reason: request.reason,
    }, {
      headers: { 'Idempotency-Key': request.key, 'X-Request-Nonce': crypto.randomUUID(), 'X-Request-Time': Date.now() },
      signal: abort.signal,
    })
    saveAttempt(variant.id)
    quantity.value = undefined
    reason.value = ''
    notice.value = `已补货 ${data.quantity} 件。`
    emit('replenished')
    await Promise.all([loadInventory(), loadHistory()])
  } catch (error: unknown) {
    const status = isAxiosError(error) ? error.response?.status : undefined
    if (status === 400 || status === 404 || status === 409) saveAttempt(variant.id)
    submitError.value = errorText(error)
  } finally {
    saving.value = false
  }
}

function formattedDate(value: number | string) {
  const date = new Date(value)
  return Number.isNaN(date.valueOf()) ? '时间未知' : dateFormat.format(date)
}

onMounted(() => void loadInventory())
onUnmounted(() => abort.abort())
</script>

<template>
  <ElDialog :model-value="true" title="库存补货" width="min(680px, calc(100vw - 28px))"
    :show-close="!saving" :close-on-press-escape="!saving" :close-on-click-modal="false"
    @update:model-value="value => { if (!value && !saving) emit('close') }">
    <div class="restock-toolbar">
      <label for="restock-sku">商品规格</label>
      <ElSelect v-model="selectedId" id="restock-sku" aria-label="补货规格" :disabled="!inventory.length || loadingInventory || saving">
        <ElOption v-for="variant in inventory" :key="variant.id" :label="variant.spec" :value="variant.id" />
      </ElSelect>
      <ElButton :loading="loadingInventory" :disabled="saving" @click="loadInventory()">刷新库存</ElButton>
    </div>
    <div v-if="previousPages.length || nextSku" class="restock-pagination" aria-label="规格分页">
      <ElButton size="small" :disabled="!previousPages.length || loadingInventory || saving" @click="navigateInventory('previous')">上一组规格</ElButton>
      <ElButton size="small" :disabled="!nextSku || loadingInventory || saving" @click="navigateInventory('next')">下一组规格</ElButton>
    </div>
    <p v-if="inventoryError" role="alert">{{ inventoryError }}</p>
    <p v-else-if="inventoryLoaded && !inventory.length">暂无可管理的规格。</p>

    <template v-if="selected">
      <dl class="restock-balances" aria-label="库存余额">
        <div><dt>可售</dt><dd>{{ selected.availableQty ?? '—' }}</dd></div>
        <div><dt>已预留</dt><dd>{{ selected.reservedQty ?? '—' }}</dd></div>
        <div><dt>已售</dt><dd>{{ selected.soldQty ?? '—' }}</dd></div>
        <div><dt>总库存</dt><dd>{{ selected.capacityQty ?? '—' }}</dd></div>
      </dl>
      <p v-if="selected.capacityQty === null">该规格暂无库存记录。</p>
      <form v-if="selected.capacityQty !== null || attempt" class="restock-form" @submit.prevent="submit">
        <div>
          <label for="restock-quantity">补货数量</label>
          <ElInputNumber id="restock-quantity" v-model="quantity" aria-label="补货数量" :min="1" :max="maxQuantity"
            :controls="false" :disabled="saving || !!attempt" />
        </div>
        <div>
          <label for="restock-reason">补货原因</label>
          <ElInput id="restock-reason" v-model="reason" aria-label="补货原因" :maxlength="maxReasonLength" :disabled="saving || !!attempt" />
        </div>
        <ElButton type="primary" native-type="submit" :loading="saving" :disabled="loadingInventory">
          {{ attempt && !saving ? '重试补货' : '确认补货' }}
        </ElButton>
      </form>
      <p v-if="submitError" role="alert">{{ submitError }}</p>
      <p v-if="attempt && !saving" role="status">补货结果待确认，重试将沿用原请求。</p>
      <p v-if="notice" role="status">{{ notice }}</p>

      <div class="restock-history-heading">
        <h3>补货流水</h3>
        <ElButton size="small" :loading="loadingHistory" :disabled="saving" @click="loadHistory()">刷新流水</ElButton>
        <ElButton size="small" :loading="exporting" :disabled="saving" @click="exportHistory">导出最近 500 条</ElButton>
      </div>
      <p v-if="exportError" role="alert">{{ exportError }}</p>
      <p v-if="historyError" role="alert">{{ historyError }}</p>
      <p v-else-if="!loadingHistory && !entries.length">暂无补货记录。</p>
      <ul v-if="entries.length" class="restock-entries" aria-label="补货流水">
        <li v-for="entry in entries" :key="entry.id">
          <strong>+{{ entry.quantity }} 件</strong>
          <span class="restock-reason">{{ entry.reason }}</span>
          <span class="restock-note">{{ formattedDate(entry.createdAt) }} · 操作人 {{ entry.actorId }}</span>
        </li>
      </ul>
      <ElButton v-if="nextHistory" class="restock-history-more" size="small" :disabled="loadingHistory || saving" @click="loadHistory(true)">
        加载更多流水
      </ElButton>
    </template>
    <template #footer>
      <ElButton :disabled="saving" @click="emit('close')">关闭</ElButton>
    </template>
  </ElDialog>
</template>

<style scoped>
.restock-toolbar, .restock-pagination, .restock-history-heading { display: flex; align-items: center; gap: 12px; }
.restock-toolbar label { flex-shrink: 0; }
.restock-toolbar :deep(.el-select) { flex: 1; min-width: 0; }
.restock-pagination, .restock-history-more { margin-top: 12px; }
.restock-balances { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 12px; margin: 20px 0; }
.restock-balances > div { border: 1px solid var(--mall-border-muted); border-radius: 6px; padding: 10px; }
.restock-balances dd { margin: 4px 0 0; font-size: 1.125rem; font-weight: 600; overflow-wrap: anywhere; }
.restock-form { display: grid; grid-template-columns: minmax(95px, 125px) minmax(0, 1fr) auto; align-items: end; gap: 12px; }
.restock-form label { display: block; margin-bottom: 4px; }
.restock-form :deep(.el-input-number) { width: 100%; }
.restock-history-heading { justify-content: space-between; margin-top: 18px; }
.restock-entries { margin: 0; padding: 0; list-style: none; }
.restock-entries li { display: grid; grid-template-columns: minmax(68px, auto) minmax(0, 1fr); gap: 4px 12px; padding: 9px 0; border-bottom: 1px solid var(--mall-border-muted); }
.restock-reason, .restock-note { overflow-wrap: anywhere; }
.restock-note { grid-column: 2; font-size: 0.82rem; }
@media (max-width: 520px) {
  .restock-toolbar { flex-wrap: wrap; }
  .restock-balances { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .restock-form { grid-template-columns: minmax(0, 1fr); }
  .restock-form > button { justify-self: start; }
}
</style>
