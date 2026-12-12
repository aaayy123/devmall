<script setup lang="ts">
import { onMounted, onUnmounted, reactive, ref } from 'vue'
import { errorText, http } from '@/api/http'
import { reviewStatuses, type OrderReview } from '@/data/orderReviews'

const props = defineProps<{ orderId: string; items: { skuId: string; name: string; spec: string }[] }>()
const path = '/orders/' + encodeURIComponent(props.orderId) + '/reviews'
const saved = ref<Record<string, OrderReview>>({})
const drafts = reactive<Record<string, { rating: number; content: string }>>({})
const editing = ref('')
const loading = ref(true)
const submitting = ref(false)
const error = ref('')
const feedback = ref('')
const abort = new AbortController()

async function load() {
  loading.value = true
  error.value = feedback.value = ''
  try {
    const { data } = await http.get<OrderReview[]>(path, { signal: abort.signal })
    saved.value = Object.fromEntries(data.map(review => [review.skuId, review]))
    if (saved.value[editing.value]) editing.value = ''
  } catch (err: unknown) {
    if (!abort.signal.aborted) error.value = errorText(err)
  } finally { loading.value = false }
}

function edit(sku: string) {
  drafts[sku] ??= { rating: 0, content: '' }
  editing.value = editing.value === sku ? '' : sku
  feedback.value = error.value = ''
}

async function submit(sku: string) {
  const draft = drafts[sku]
  if (loading.value || submitting.value || !draft?.rating || !draft.content.trim() || saved.value[sku]) return
  submitting.value = true
  error.value = feedback.value = ''
  try {
    const { data } = await http.put<OrderReview>(path + '/' + encodeURIComponent(sku),
      { rating: draft.rating, content: draft.content.trim() }, { signal: abort.signal })
    saved.value[sku] = data
    delete drafts[sku]
    editing.value = ''
    feedback.value = '已提交“' + data.spec + '”的评价。'
  } catch (err: unknown) {
    if (!abort.signal.aborted) error.value = errorText(err)
  } finally { submitting.value = false }
}

onMounted(load)
onUnmounted(() => abort.abort())
</script>

<template>
  <section class="commerce-panel order-reviews" aria-label="购买评价">
    <header>
      <h2>购买评价</h2>
      <button class="demo-btn" type="button" :disabled="loading || submitting" @click="load">刷新评价</button>
    </header>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="feedback" role="status">{{ feedback }}</p>
    <p v-if="loading" role="status">正在查询评价…</p>
    <template v-else>
      <article v-for="item in items" :key="item.skuId">
        <header>
          <strong>{{ item.name }} · {{ item.spec }}</strong>
          <span v-if="saved[item.skuId]">{{ reviewStatuses[saved[item.skuId]!.status] }}</span>
          <button v-else type="button" class="demo-btn" :disabled="submitting" :aria-expanded="editing === item.skuId"
            @click="edit(item.skuId)">{{ editing === item.skuId ? '收起' : '写评价' }}</button>
        </header>
        <template v-if="saved[item.skuId]">
          <p class="review-text">{{ saved[item.skuId]!.rating }} 星 · {{ saved[item.skuId]!.content }}</p>
          <p v-if="saved[item.skuId]!.note">审核说明：{{ saved[item.skuId]!.note }}</p>
        </template>
        <form v-else-if="editing === item.skuId && drafts[item.skuId]" @submit.prevent="submit(item.skuId)">
          <fieldset :disabled="submitting">
            <legend>本次购买体验</legend>
            <label v-for="n in 5" :key="n">
              <input v-model="drafts[item.skuId]!.rating" type="radio" :value="n" name="rating" required /> {{ n }} 星
            </label>
          </fieldset>
          <label>使用感受
            <textarea v-model="drafts[item.skuId]!.content" rows="4" maxlength="500" required :disabled="submitting"
              placeholder="分享使用体验、优点或不足。请勿填写姓名、联系方式和订单号。" />
          </label>
          <small>{{ drafts[item.skuId]!.content.length }} / 500 · 每个订单行只能提交一次，审核通过后匿名展示。</small>
          <button type="submit" class="demo-btn demo-btn--primary"
            :disabled="submitting || !drafts[item.skuId]!.rating || !drafts[item.skuId]!.content.trim()">
            {{ submitting ? '提交中…' : '提交评价' }}
          </button>
        </form>
      </article>
    </template>
  </section>
</template>

<style scoped>
.order-reviews { padding: 18px; overflow-wrap: anywhere; min-width: 0; }
header { display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 8px; }
h2 { margin: 0; font-size: 18px; }
article { margin-top: 16px; border-top: 1px solid var(--mall-border, #ddd); padding-top: 14px; }
form { display: grid; gap: 10px; margin-top: 14px; }
fieldset { display: flex; flex-wrap: wrap; gap: 12px; border: none; padding: 0; min-width: 0; }
legend { margin-bottom: 8px; }
textarea { display: block; margin-top: 6px; width: 100%; box-sizing: border-box; padding: 10px; font: inherit; resize: vertical; }
small, header span { color: var(--mall-muted); }
.review-text { white-space: pre-wrap; }
form button { justify-self: start; }
</style>
