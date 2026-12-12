<script setup lang="ts">
import { onUnmounted, ref, watch } from 'vue'
import dayjs from 'dayjs'
import { errorText, http } from '@/api/http'
import { reviewStatuses, type OrderReview, type ReviewPage, type ReviewStatus } from '@/data/orderReviews'

const props = defineProps<{ refreshToken: number }>()
const root = '/operations/reviews'
const status = ref<ReviewStatus>('PENDING')
const search = ref('')
const queryOrder = ref('')
const items = ref<OrderReview[]>([])
const next = ref<string | null>(null)
const loading = ref(false)
const saving = ref(false)
const error = ref('')
const message = ref('')
const selection = ref<{ id: string; approved: boolean; note: string }>()
const writes = new AbortController()
let request: AbortController | undefined

async function load(more = false) {
  request?.abort()
  const current = new AbortController()
  request = current
  if (!more) {
    items.value = []
    next.value = null
    selection.value = undefined
  }
  loading.value = true
  error.value = ''
  try {
    const params = { status: status.value, orderId: queryOrder.value || undefined, before: next.value || undefined }
    const { data } = await http.get<ReviewPage<OrderReview>>(root, { params, signal: current.signal })
    if (current.signal.aborted) return
    items.value = items.value.concat(data.items)
    next.value = data.nextCursor
  } catch (err: unknown) {
    if (!current.signal.aborted) error.value = errorText(err)
  } finally {
    if (!current.signal.aborted) loading.value = false
  }
}

function filter(value: ReviewStatus) {
  if (saving.value) return
  const order = search.value.trim()
  if (order && !/^[1-9][0-9]{0,18}$/.test(order)) {
    error.value = '请填写完整的数字订单号。'
    return
  }
  status.value = value
  queryOrder.value = order
  message.value = ''
  void load()
}

function choose(id: string, approved: boolean) {
  message.value = error.value = ''
  selection.value = { id, approved, note: '' }
}

async function decide() {
  const selected = selection.value
  if (saving.value || loading.value || !selected || (!selected.approved && !selected.note.trim())) return
  saving.value = true
  error.value = ''
  try {
    const { approved, note, id } = selected
    await http.put(root + '/' + encodeURIComponent(id) + '/decision',
      { approved, note: note.trim() || null }, { signal: writes.signal })
    message.value = approved ? '已通过该评价，商品在售时公开展示。' : '已拒绝该评价，审核说明已保存在订单中。'
    items.value = items.value.filter(row => row.id !== id)
    selection.value = undefined
    if (!items.value.length && next.value) await load(true)
  } catch (err: unknown) {
    if (!writes.signal.aborted) error.value = errorText(err)
  } finally { saving.value = false }
}

watch(() => props.refreshToken, () => { if (!saving.value) void load() }, { immediate: true })
onUnmounted(() => {
  request?.abort()
  writes.abort()
})
</script>

<template>
  <section class="commerce-panel review-queue" aria-label="评价审核">
    <h2>评价审核</h2>
    <p>请核对个人信息、无关推广和违规内容。真实的低星反馈也可以公开。</p>
    <form class="filters" @submit.prevent="filter(status)">
      <label>订单号 <input v-model="search" type="text" inputmode="numeric" maxlength="19" placeholder="全部订单" /></label>
      <button class="demo-btn" type="submit" :disabled="saving">查询</button>
      <button v-for="(label, key) in reviewStatuses" :key="key" type="button" class="demo-btn"
        :aria-pressed="status === key" :disabled="saving" @click="filter(key)">{{ label }}</button>
    </form>
    <p v-if="message" role="status">{{ message }}</p>
    <p v-if="error" role="alert">{{ error }} <button type="button" class="demo-btn" :disabled="saving" @click="load()">刷新列表</button></p>
    <article v-for="row in items" :key="row.id">
      <header>
        <strong>{{ row.rating }} 星 · {{ row.name }} · {{ row.spec }}</strong>
        <span>{{ dayjs(row.createdAt).format('YYYY-MM-DD HH:mm') }}</span>
      </header>
      <p>订单 {{ row.orderId }} · 评价 {{ row.id }}</p>
      <p class="review-text">{{ row.content }}</p>
      <template v-if="row.status === 'PENDING'">
        <form v-if="selection?.id === row.id" class="decision" @submit.prevent="decide">
          <label>审核说明（{{ selection.approved ? '选填' : '必填' }}，顾客本人可见）
            <textarea v-model="selection.note" rows="3" maxlength="200" :disabled="saving" :required="!selection.approved" />
          </label>
          <small>确认后无法更改审核结果。</small>
          <div class="actions">
            <button class="demo-btn demo-btn--primary" type="submit"
              :disabled="saving || loading || (!selection.approved && !selection.note.trim())">
              {{ saving ? '提交中…' : selection.approved ? '确认通过并公开' : '确认拒绝' }}
            </button>
            <button class="demo-btn" type="button" :disabled="saving" @click="selection = undefined">取消</button>
          </div>
        </form>
        <div v-else class="actions">
          <button class="demo-btn" type="button" :disabled="saving || loading" @click="choose(row.id, true)">通过</button>
          <button class="demo-btn" type="button" :disabled="saving || loading" @click="choose(row.id, false)">拒绝</button>
        </div>
      </template>
      <template v-else>
        <p>{{ reviewStatuses[row.status] }} · {{ dayjs(row.reviewedAt).format('YYYY-MM-DD HH:mm') }}</p>
        <p v-if="row.note" class="review-text">审核说明：{{ row.note }}</p>
      </template>
    </article>
    <p v-if="loading" role="status">正在读取评价…</p>
    <button v-else-if="next" class="demo-btn" type="button" :disabled="saving" @click="load(true)">加载更多评价</button>
    <p v-else-if="!error && !items.length">没有符合条件的评价。</p>
  </section>
</template>

<style scoped>
.review-queue { padding: 18px; min-width: 0; overflow-wrap: anywhere; }
h2 { margin: 0; font-size: 19px; }
.filters, .actions, header { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; }
.filters button[aria-pressed="true"] { border-color: var(--mall-accent); color: var(--mall-accent); }
input, textarea { border: 1px solid var(--mall-border, #ddd); border-radius: 6px; padding: 8px; font: inherit; max-width: 100%; box-sizing: border-box; }
textarea { display: block; width: 100%; margin-top: 6px; resize: vertical; }
.decision { display: grid; gap: 10px; }
header { justify-content: space-between; }
article { border-top: 1px solid var(--mall-border, #ddd); margin-top: 16px; padding: 16px 0; }
article p, header span, small { font-size: 14px; color: var(--mall-muted); }
article .review-text { color: inherit; white-space: pre-wrap; font-size: 16px; line-height: 1.6; }
</style>
