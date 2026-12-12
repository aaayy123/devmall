<script setup lang="ts">
import { nextTick, onMounted, onUnmounted, ref } from 'vue'
import { isAxiosError } from 'axios'
import { errorText, http } from '@/api/http'
import AfterSaleDetails from '@/components/storefront/AfterSaleDetails.vue'
import { afterSaleReasons, afterSaleStatuses, type AfterSaleDetail, type AfterSaleItem, type AfterSalePage,
  type AfterSaleReason, type AfterSaleStatus } from '@/data/afterSales'

const props = defineProps<{ orderId: string; linkedCase?: string; linkedStep?: AfterSaleStatus }>()
const root = '/orders/' + encodeURIComponent(props.orderId) + '/after-sales'
const abort = new AbortController()
const entries = ref<AfterSaleItem[]>([])
const next = ref<string | null>(null)
const detail = ref<AfterSaleDetail>()
const detailPanel = ref<HTMLElement>()
const focusedId = ref(props.linkedCase)
const canSubmit = ref(false)
const reason = ref<AfterSaleReason | ''>('')
const description = ref('')
const loading = ref(false)
const loadingDetail = ref(false)
const saving = ref(false)
const listError = ref('')
const actionError = ref('')
const notice = ref('')
let attempt: { key: string; reason: AfterSaleReason; description: string } | undefined

async function loadList(more = false) {
  if (loading.value || (more && !next.value)) return
  loading.value = true
  listError.value = ''
  try {
    const { data } = await http.get<{ claims: AfterSalePage; canSubmit: boolean }>(root, {
      params: { before: more ? next.value : undefined }, signal: abort.signal,
    })
    entries.value = more ? [...entries.value, ...data.claims.items] : data.claims.items
    canSubmit.value = data.canSubmit
    next.value = data.claims.nextCursor
  } catch (e: unknown) {
    listError.value = errorText(e)
  } finally {
    loading.value = false
  }
}

async function loadDetail(id: string) {
  focusedId.value = id
  loadingDetail.value = true
  detail.value = undefined
  try {
    const { data } = await http.get<AfterSaleDetail>(root + '/' + encodeURIComponent(id), { signal: abort.signal })
    detail.value = data
  } catch (e: unknown) {
    actionError.value = errorText(e)
  } finally {
    loadingDetail.value = false
  }
}

function view(id: string) {
  actionError.value = ''
  notice.value = ''
  void loadDetail(id)
}

function refresh() {
  actionError.value = ''
  const id = focusedId.value
  void loadList()
  if (id) void loadDetail(id)
}

async function submit() {
  if (!canSubmit.value || saving.value || loading.value || loadingDetail.value || !reason.value || !description.value.trim()) return
  const message = description.value.trim()
  if (attempt?.reason !== reason.value || attempt.description !== message) {
    attempt = { key: crypto.randomUUID(), reason: reason.value, description: message }
  }
  saving.value = true
  actionError.value = ''
  notice.value = ''
  try {
    const { data } = await http.post<AfterSaleItem>(root, { reason: attempt.reason, description: attempt.description }, {
      headers: { 'Idempotency-Key': attempt.key }, signal: abort.signal,
    })
    attempt = undefined
    reason.value = ''
    description.value = ''
    canSubmit.value = false
    notice.value = '售后申请已提交。'
    await Promise.all([loadList(), loadDetail(data.id)])
  } catch (e: unknown) {
    actionError.value = errorText(e)
    if (isAxiosError(e) && e.response?.status === 409) await loadList()
  } finally {
    saving.value = false
  }
}

async function withdraw() {
  const item = detail.value?.item
  if (!item || item.status !== 'PENDING' || saving.value) return
  saving.value = true
  actionError.value = ''
  notice.value = ''
  try {
    await http.post(root + '/' + encodeURIComponent(item.id) + '/withdraw', undefined, { signal: abort.signal })
    notice.value = '申请已撤回。'
    await Promise.all([loadList(), loadDetail(item.id)])
  } catch (e: unknown) {
    actionError.value = errorText(e)
    if (isAxiosError(e) && e.response?.status === 409) await Promise.all([loadList(), loadDetail(item.id)])
  } finally {
    saving.value = false
  }
}

onMounted(async () => {
  if (!props.linkedCase) return loadList()
  await Promise.all([loadList(), loadDetail(props.linkedCase)])
  await nextTick()
  if (focusedId.value === props.linkedCase) detailPanel.value?.focus()
})
onUnmounted(() => abort.abort())
</script>

<template>
  <section class="commerce-panel after-sale-panel">
    <div class="after-sale-actions">
      <h2>订单售后</h2>
      <button class="demo-btn" type="button" :disabled="loading || loadingDetail || saving" @click="refresh">刷新申请</button>
    </div>
    <p v-if="listError" role="alert">{{ listError }}</p>
    <p v-else-if="loading && !entries.length" role="status">正在加载申请…</p>
    <p v-else-if="!entries.length">暂无售后申请。</p>
    <ul v-if="entries.length" class="after-sale-items">
      <li v-for="item in entries" :key="item.id">
        <span>{{ afterSaleReasons[item.reason] }} · {{ afterSaleStatuses[item.status] }}</span>
        <button class="demo-btn" type="button" :aria-pressed="detail?.item.id === item.id"
          :disabled="loadingDetail || saving" @click="view(item.id)">查看申请 {{ item.id }}</button>
      </li>
    </ul>
    <button v-if="next" class="demo-btn" type="button" :disabled="loading || saving" @click="loadList(true)">查看更早申请</button>
    <section v-if="detail" ref="detailPanel" class="after-sale-detail" tabindex="-1" aria-label="售后申请详情">
      <AfterSaleDetails :detail="detail" :highlight="detail.item.id === linkedCase ? linkedStep : undefined" />
      <button v-if="detail.item.status === 'PENDING'" class="demo-btn" type="button" :disabled="saving || loading"
        @click="withdraw">撤回申请</button>
    </section>
    <p v-if="loadingDetail" role="status">正在读取申请…</p>
    <form v-if="canSubmit" class="after-sale-form" @submit.prevent="submit">
      <h3>新建售后申请</h3>
      <label for="after-sale-reason">问题类型</label>
      <select id="after-sale-reason" v-model="reason" required :disabled="saving">
        <option disabled value="">选择问题类型</option>
        <option v-for="(label, value) in afterSaleReasons" :key="value" :value="value">{{ label }}</option>
      </select>
      <label for="after-sale-description">问题说明</label>
      <textarea id="after-sale-description" v-model="description" rows="3" maxlength="500" required :disabled="saving" />
      <button class="demo-btn demo-btn--primary" type="submit"
        :disabled="saving || loading || loadingDetail || !reason || !description.trim()">提交申请</button>
    </form>
    <p v-if="actionError" role="alert">{{ actionError }}</p>
    <p v-if="notice" role="status">{{ notice }}</p>
  </section>
</template>

<style scoped>
.after-sale-panel { padding: 18px; }
.after-sale-actions, .after-sale-items li { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; justify-content: space-between; }
.after-sale-items { display: grid; gap: 8px; list-style: none; padding: 0; }
.after-sale-detail, .after-sale-form { margin-top: 16px; padding-top: 12px; border-top: 1px solid var(--mall-border-muted); }
.after-sale-form { display: grid; gap: 8px; }
.after-sale-form select, .after-sale-form textarea { color: inherit; font: inherit; padding: 8px; border: 1px solid var(--mall-border-muted); border-radius: 6px; }
.after-sale-form button { justify-self: start; }
</style>
