<script setup lang="ts">
import { onMounted, onUnmounted, ref, watch } from 'vue'
import { isAxiosError } from 'axios'
import { errorText, http } from '@/api/http'
import AfterSaleDetails from '@/components/storefront/AfterSaleDetails.vue'
import { afterSaleReasons, afterSaleStatuses, type AfterSaleDetail, type AfterSaleItem,
  type AfterSalePage, type AfterSaleStatus } from '@/data/afterSales'

const props = defineProps<{ mode: 'operator' | 'support'; orderId: string; refreshToken: number }>()
const root = (props.mode === 'operator' ? '/operations' : '/support') + '/after-sales'
const abort = new AbortController()
const rows = ref<AfterSaleItem[]>([])
const next = ref<string | null>(null)
const orderNumber = ref(props.orderId)
const appliedOrder = ref(props.orderId)
const status = ref<AfterSaleStatus | ''>(props.mode === 'operator' && !props.orderId ? 'PENDING' : '')
const appliedStatus = ref(status.value)
const detail = ref<AfterSaleDetail>()
const focusedId = ref('')
const loading = ref(false)
const loadingDetail = ref(false)
const saving = ref(false)
const listError = ref('')
const actionError = ref('')
const notice = ref('')
const decision = ref<'approve' | 'reject' | ''>('')
const note = ref('')

async function loadList(more = false) {
  if (loading.value || (more && !next.value)) return
  loading.value = true
  listError.value = ''
  try {
    const { data } = await http.get<AfterSalePage>(root, {
      params: { status: appliedStatus.value || undefined, orderId: appliedOrder.value || undefined, before: more ? next.value : undefined },
      signal: abort.signal,
    })
    rows.value = more ? [...rows.value, ...data.items] : data.items
    next.value = data.nextCursor
  } catch (e: unknown) {
    listError.value = errorText(e)
  } finally {
    loading.value = false
  }
}

function filter() {
  if (loading.value || loadingDetail.value || saving.value) return
  const id = orderNumber.value.trim()
  if (id && !/^[1-9][0-9]{0,18}$/.test(id)) {
    listError.value = '请输入完整订单号。'
    return
  }
  appliedOrder.value = id
  appliedStatus.value = status.value
  rows.value = []
  next.value = null
  detail.value = undefined
  focusedId.value = ''
  actionError.value = ''
  notice.value = ''
  void loadList()
}

async function open(id: string, preserve = false) {
  focusedId.value = id
  loadingDetail.value = true
  if (!preserve) detail.value = undefined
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
  decision.value = ''
  note.value = ''
  notice.value = ''
  actionError.value = ''
  void open(id)
}

function refresh() {
  if (saving.value || loading.value || loadingDetail.value) return
  actionError.value = ''
  void loadList()
  if (focusedId.value) void open(focusedId.value, true)
}

async function saveOutcome() {
  const current = detail.value?.item
  const explanation = note.value.trim()
  if (!current || props.mode !== 'operator' || saving.value || loading.value || loadingDetail.value || !explanation) return
  const completing = current.status === 'APPROVED'
  if (!completing && (current.status !== 'PENDING' || !decision.value)) return
  saving.value = true
  notice.value = ''
  actionError.value = ''
  try {
    const endpoint = root + '/' + encodeURIComponent(current.id)
    const { data } = await http.post<AfterSaleItem>(endpoint + (completing ? '/complete' : '/review'),
      completing ? { note: explanation } : { approved: decision.value === 'approve', note: explanation },
      { signal: abort.signal })
    notice.value = completing ? '已登记处理完成。' : '已保存审核结果。'
    note.value = ''
    decision.value = ''
    detail.value = { item: data, timeline: [...(detail.value?.timeline ?? []), { status: data.status, time: data.updatedAt }] }
    await Promise.all([loadList(), open(data.id, true)])
  } catch (e: unknown) {
    actionError.value = errorText(e)
    if (isAxiosError(e) && e.response?.status === 409) await Promise.all([loadList(), open(current.id)])
  } finally {
    saving.value = false
  }
}

onMounted(() => void loadList())
watch(() => props.refreshToken, refresh)
onUnmounted(() => abort.abort())
</script>

<template>
  <section class="commerce-stack">
    <form class="queue-search" @submit.prevent="filter">
      <label>审核状态
        <select v-model="status" :disabled="loading || loadingDetail || saving">
          <option value="">全部状态</option>
          <option v-for="(label, value) in afterSaleStatuses" :key="value" :value="value">{{ label }}</option>
        </select>
      </label>
      <label>订单号
        <input v-model="orderNumber" inputmode="numeric" maxlength="19" :disabled="loading || loadingDetail || saving" />
      </label>
      <button class="demo-btn" type="submit" :disabled="loading || loadingDetail || saving">查找申请</button>
    </form>
    <p v-if="listError" role="alert">{{ listError }}</p>
    <p v-else-if="loading" role="status">正在读取售后队列…</p>
    <p v-else-if="!rows.length">没有符合条件的售后申请。</p>
    <ul v-if="rows.length" class="queue-list">
      <li v-for="item in rows" :key="item.id" class="commerce-panel queue-row">
        <div>
          <strong>订单 {{ item.orderId }}</strong>
          <div>{{ afterSaleReasons[item.reason] }} · {{ afterSaleStatuses[item.status] }}</div>
        </div>
        <button class="demo-btn" type="button" :disabled="loadingDetail || saving" :aria-pressed="focusedId === item.id"
          @click="view(item.id)">查看申请</button>
      </li>
    </ul>
    <button v-if="next" class="demo-btn queue-more" type="button" :disabled="loading || saving"
      @click="loadList(true)">更多申请</button>
    <section v-if="detail" class="commerce-panel queue-detail" aria-label="售后申请详情">
      <AfterSaleDetails :detail="detail" />
      <form v-if="mode === 'operator' && ['PENDING', 'APPROVED'].includes(detail.item.status)"
        class="queue-review" @submit.prevent="saveOutcome">
        <template v-if="detail.item.status === 'PENDING'">
          <label for="after-sale-decision">审核结果</label>
          <select id="after-sale-decision" v-model="decision" required :disabled="saving">
            <option value="" disabled>选择审核结果</option>
            <option value="approve">审核通过</option>
            <option value="reject">未通过</option>
          </select>
        </template>
        <label for="after-sale-note">{{ detail.item.status === 'APPROVED' ? '给顾客的处理结果' : '给顾客的审核说明' }}</label>
        <textarea id="after-sale-note" v-model="note" rows="3" maxlength="500" required :disabled="saving" />
        <button class="demo-btn demo-btn--primary" type="submit"
          :disabled="saving || loading || loadingDetail || !note.trim() || (detail.item.status === 'PENDING' && !decision)">
          {{ detail.item.status === 'APPROVED' ? '登记处理完成' : '提交审核' }}
        </button>
      </form>
    </section>
    <p v-if="loadingDetail" role="status">正在读取申请…</p>
    <p v-if="actionError" role="alert">{{ actionError }}</p>
    <p v-if="notice" role="status">{{ notice }}</p>
  </section>
</template>

<style scoped>
.queue-search, .queue-row { display: flex; flex-wrap: wrap; align-items: end; gap: 10px; }
.queue-search label, .queue-review { display: grid; gap: 8px; }
.queue-search input, .queue-search select, .queue-review select, .queue-review textarea {
  color: inherit; font: inherit; padding: 8px; border: 1px solid var(--mall-border-muted); border-radius: 6px;
}
.queue-list { display: grid; gap: 8px; list-style: none; padding: 0; margin: 0; }
.queue-row, .queue-detail { padding: 16px; }
.queue-row { align-items: center; justify-content: space-between; }
.queue-more, .queue-review button { justify-self: start; }
.queue-review { border-top: 1px solid var(--mall-border-muted); margin-top: 14px; padding-top: 12px; max-width: 440px; }
</style>
