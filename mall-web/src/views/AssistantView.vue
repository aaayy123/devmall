<script setup lang="ts">
import { nextTick, ref, watch } from 'vue'
import { useResizeObserver } from '@vueuse/core'
import { useRouter } from 'vue-router'
import dayjs from 'dayjs'
import { errorText, http } from '@/api/http'
import { demoShops } from '@/data/storefront'
import { feedbackReasons, type Citation } from '@/data/storeGuides'
import StoreIcon from '@/components/storefront/StoreIcon.vue'
import { useDemoSession } from '@/stores/demoSession'

interface Card {
  kind: 'product-detail' | 'order-detail' | 'cart'
  id: string | null
  skuId: string | null
  title: string
  detail: string
}
interface Search { keyword: string, budgetCents: number | null, nextBudgetCents: number | null }
interface Turn {
  id: string
  question: string
  answer: { text: string, cards: Card[], source: string, search?: Search | null, citation?: Citation | null }
  rating: number | null
  reason?: string | null
  createdAt: number
}
interface History { items: Turn[], remaining: number, before: string | null, modelAvailable: boolean }
const session = useDemoSession()
const router = useRouter()
const history = ref<Turn[]>([])
const remaining = ref<number>()
const before = ref<string | null>()
const question = ref('')
const editing = ref('')
const budget = ref('')
const useModel = ref(false)
const modelAvailable = ref(false)
const error = ref('')
const busy = ref(false)
const loading = ref(false)
const scrollBox = ref<HTMLElement>()
const handoff = ref<HTMLDialogElement>()
const confirmClear = ref<HTMLDialogElement>()
const clearError = ref('')
const summary = ref('')
const transferError = ref('')
const suggestions = ['100 元以内的商品', '推荐咖啡', '检查购物车', '我的订单', '退换货条件', '怎么开发票']
let pending: { body: string, key: string } | undefined
let transfer: { text: string, key: string } | undefined
let generation = 0
let pinned = true

function trackScroll() {
  const box = scrollBox.value
  if (box) pinned = box.scrollHeight - box.clientHeight - box.scrollTop < 12
}
useResizeObserver(scrollBox, () => {
  if (pinned && scrollBox.value) scrollBox.value.scrollTop = scrollBox.value.scrollHeight
})

function link(card: Card) {
  if (card.kind === 'order-detail') return { name: card.kind, params: { receiptId: card.id } }
  if (card.kind === 'product-detail') return { name: card.kind, params: { id: card.id }, query: { sku: card.skuId } }
  return { name: 'cart' }
}

watch(() => session.account?.id, id => {
  generation++
  history.value = []
  remaining.value = undefined
  before.value = undefined
  pending = transfer = undefined
  question.value = summary.value = error.value = editing.value = budget.value = ''
  useModel.value = modelAvailable.value = busy.value = loading.value = false
  handoff.value?.close()
  confirmClear.value?.close()
  clearError.value = ''
  if (id) void load()
}, { immediate: true })

async function load() {
  if (busy.value || loading.value) return
  const owner = generation
  loading.value = true
  error.value = ''
  const older = !!before.value
  try {
    const { data } = await http.get<History>('/assistant/history', { params: { before: before.value } })
    if (owner !== generation) return
    const oldHeight = scrollBox.value?.scrollHeight ?? 0
    history.value = older ? [...data.items, ...history.value] : data.items
    remaining.value = data.remaining
    before.value = data.before
    modelAvailable.value = data.modelAvailable
    await nextTick()
    const box = scrollBox.value
    if (owner === generation && box) box.scrollTop = older ? box.scrollTop + box.scrollHeight - oldHeight : box.scrollHeight
  } catch (e) {
    if (owner === generation) error.value = errorText(e)
  } finally {
    if (owner === generation) loading.value = false
  }
}

function adjust(turn: Turn) {
  const cents = turn.answer.search?.nextBudgetCents ?? turn.answer.search?.budgetCents
  editing.value = turn.id
  budget.value = cents == null ? '' : (cents / 100).toFixed(2)
}

async function ask(refineAnswerId?: string) {
  if (refineAnswerId && !/^\d{1,8}(\.\d{1,2})?$/.test(budget.value)) return
  const text = refineAnswerId ? '预算' + budget.value + '元' : question.value.trim()
  if (!text || busy.value || loading.value || !remaining.value) return
  const owner = generation
  busy.value = true
  error.value = ''
  const body = { question: text, useModel: !refineAnswerId && useModel.value, refineAnswerId }
  const fingerprint = JSON.stringify(body)
  if (pending?.body !== fingerprint) pending = { body: fingerprint, key: crypto.randomUUID() }
  try {
    const { data } = await http.post<{ turn: Turn, remaining: number }>('/assistant/questions', body,
      { headers: { 'Idempotency-Key': pending.key } })
    if (owner !== generation) return
    if (!history.value.some(item => item.id === data.turn.id)) history.value.push(data.turn)
    remaining.value = data.remaining
    if (!refineAnswerId) {
      question.value = ''
      useModel.value = false
    }
    editing.value = ''
    pending = undefined
    await nextTick()
    if (owner === generation && scrollBox.value) scrollBox.value.scrollTop = scrollBox.value.scrollHeight
  } catch (e) {
    if (owner === generation) error.value = errorText(e)
  } finally {
    if (owner === generation) busy.value = false
  }
}
async function clearHistory() {
  const latest = history.value.at(-1)?.id
  if (!latest || busy.value || loading.value) return
  const owner = generation
  busy.value = true
  clearError.value = ''
  try {
    await http.delete('/assistant/history', { params: { latest } })
    if (owner !== generation) return
    history.value = []
    before.value = undefined
    pending = transfer = undefined
    editing.value = budget.value = summary.value = error.value = ''
    useModel.value = false
    confirmClear.value?.close()
  } catch (e) {
    if (owner === generation) clearError.value = errorText(e)
  } finally {
    if (owner === generation) busy.value = false
  }
}
async function rate(turn: Turn, rating: number, reason: string | null = null) {
  if (busy.value || (turn.rating === rating && (turn.reason ?? null) === reason)) return
  const owner = generation
  busy.value = true
  error.value = ''
  try {
    await http.put('/assistant/answers/' + turn.id + '/rating', { rating, reason })
    if (owner === generation) {
      turn.rating = rating
      turn.reason = reason
    }
  } catch (e) {
    if (owner === generation) error.value = errorText(e)
  } finally {
    if (owner === generation) busy.value = false
  }
}
function prepare(turn: Turn) {
  summary.value = ('请帮忙处理我的问题「' + turn.question + '」\n购物助手答复「' + turn.answer.text + '」').slice(0, 500)
  transferError.value = ''
  handoff.value?.showModal()
}
async function send() {
  const text = summary.value.trim()
  const shop = demoShops[0]
  if (busy.value || !text || !shop) return
  const owner = generation
  if (transfer?.text !== text) transfer = { text, key: crypto.randomUUID() }
  busy.value = true
  try {
    await http.post('/shop-chat/' + shop.id, { text, requestId: transfer.key })
    if (owner !== generation) return
    handoff.value?.close()
    transfer = undefined
    await router.push({ name: 'shop-chat', params: { shopId: shop.id } })
  } catch (e) {
    if (owner === generation) transferError.value = errorText(e)
  } finally {
    if (owner === generation) busy.value = false
  }
}
</script>

<template>
  <section class="store-container commerce-page assistant">
    <header class="commerce-heading">
      <div>
        <h1><StoreIcon name="sparkle" />购物助手</h1>
        <p>按预算找现货，也能查订单和购物车。价格与库存以打开详情时为准。</p>
      </div>
      <div class="tools">
        <small v-if="remaining != null">今天还可提问 {{ remaining }} 次</small>
        <button v-if="history.length" :disabled="busy || loading" @click="clearError = ''; confirmClear?.showModal()">清空记录</button>
      </div>
    </header>
    <div class="conversation commerce-panel">
      <div ref="scrollBox" class="history" aria-label="购物助手记录" tabindex="0" @scroll="trackScroll">
        <button v-if="before" :disabled="loading || busy" class="earlier" @click="load">查看更早的记录</button>
        <div v-if="!history.length && !loading && !error" class="welcome">
          <StoreIcon name="sparkle" />
          <h2>想找什么？</h2>
          <p>试试「60 元以内的咖啡」，我会从有货的规格里按价格筛选。</p>
        </div>
        <article v-for="turn in history" :key="turn.id">
          <p class="question">{{ turn.question }}</p>
          <small>{{ turn.answer.source }} · {{ dayjs(turn.createdAt).format('MM-DD HH:mm') }}</small>
          <p class="answer">{{ turn.answer.text }}</p>
          <p v-if="turn.answer.citation" class="citation">
            引自《{{ turn.answer.citation.title }}》 · 第 {{ turn.answer.citation.version }} 版 ·
            {{ dayjs(turn.answer.citation.updatedAt).format('YYYY-MM-DD HH:mm') }} 发布
          </p>
          <div v-if="turn.answer.cards.length" class="cards">
            <RouterLink v-for="card in turn.answer.cards" :key="card.skuId ?? card.id ?? card.kind" :to="link(card)">
              <strong>{{ card.title }}</strong>
              <span>{{ card.detail }}</span>
            </RouterLink>
          </div>
          <div class="tools">
            <button v-if="turn.answer.search" :disabled="busy || !remaining" @click="adjust(turn)">调整预算</button>
            <button :aria-pressed="turn.rating === 1" :disabled="busy" @click="rate(turn, 1)">有帮助</button>
            <button :aria-pressed="turn.rating === 2" :disabled="busy" @click="rate(turn, 2, turn.reason)">没解决</button>
            <button v-if="demoShops[0]" :disabled="busy" @click="prepare(turn)">转人工客服</button>
          </div>
          <div v-if="turn.rating === 2" class="tools reasons" role="group" aria-label="未解决原因">
            <span>原因（可选）</span>
            <button v-for="(label, reason) in feedbackReasons" :key="reason" :disabled="busy"
              :aria-pressed="turn.reason === reason" @click="rate(turn, 2, turn.reason === reason ? null : reason)">{{ label }}</button>
          </div>
          <form v-if="editing === turn.id && turn.answer.search" class="adjust" @submit.prevent="ask(turn.id)">
            <label>
              {{ turn.answer.search.keyword || '全部商品' }} · 新预算（元）
              <input v-model.trim="budget" required inputmode="decimal" maxlength="11"
                pattern="[0-9]{1,8}(\.[0-9]{1,2})?" title="请输入最多两位小数的金额" :disabled="busy" />
            </label>
            <button class="demo-btn demo-btn--primary" :disabled="busy || loading || !remaining">按新预算查找</button>
            <button type="button" :disabled="busy" @click="editing = ''">取消</button>
            <small>重新查价和库存，使用 1 次提问。</small>
          </form>
        </article>
      </div>
      <form class="composer" @submit.prevent="ask()">
        <p v-if="error" role="alert">{{ error }} <button v-if="remaining == null" type="button" @click="load">重新加载</button></p>
        <p v-if="busy || loading" role="status">{{ loading ? '正在加载对话…' : '正在处理…' }}</p>
        <p v-if="remaining === 0">今天的次数已用完，北京时间早上 8 点恢复。仍可查看记录或联系人工客服。</p>
        <div class="tools">
          <button v-for="item in suggestions" :key="item" type="button" :disabled="busy" @click="question = item">{{ item }}</button>
        </div>
        <div class="ask">
          <input v-model="question" aria-label="向购物助手提问" :disabled="busy" maxlength="300" placeholder="商品名、预算或订单问题" />
          <button class="demo-btn demo-btn--primary" :disabled="busy || loading || !remaining || !question.trim()">提问</button>
        </div>
        <label v-if="modelAvailable"><input v-model="useModel" type="checkbox" :disabled="busy" />本次允许发送选购问题给 OpenAI 辅助提取商品关键词</label>
        <small>请勿填写密码、电话或地址。订单与购物车仅在商城内查询。</small>
      </form>
    </div>
    <dialog ref="confirmClear" aria-labelledby="clear-title" @cancel="busy && $event.preventDefault()">
      <form @submit.prevent="clearHistory">
        <h2 id="clear-title">清空全部助手记录？</h2>
        <p>将删除本账号全部购物助手问答内容和评价，包括尚未加载的记录。此操作无法撤销。</p>
        <p>已发送的客服消息、调用计量与今日剩余次数保持不变。</p>
        <p v-if="clearError" role="alert">{{ clearError }}</p>
        <div class="tools">
          <button class="demo-btn" type="button" autofocus :disabled="busy" @click="confirmClear?.close()">取消</button>
          <button class="demo-btn demo-btn--primary" :disabled="busy">确认清空</button>
        </div>
      </form>
    </dialog>
    <dialog ref="handoff" aria-labelledby="handoff-title" @cancel="busy && $event.preventDefault()">
      <form @submit.prevent="send">
        <h2 id="handoff-title">转给{{ demoShops[0]?.name }}客服</h2>
        <p>只发送下方文字。你可以补充问题或删除敏感信息。</p>
        <textarea v-model="summary" aria-label="客服摘要" :disabled="busy" maxlength="500" rows="6"></textarea>
        <p v-if="transferError" role="alert">{{ transferError }}</p>
        <div class="tools">
          <button class="demo-btn" :disabled="busy" type="button" @click="handoff?.close()">取消</button>
          <button class="demo-btn demo-btn--primary" :disabled="busy || !summary.trim()">确认发送</button>
        </div>
      </form>
    </dialog>
  </section>
</template>

<style scoped>
.assistant { max-width: 940px; }
h1, .tools, .ask { display: flex; align-items: center; gap: 10px; }
h1 svg, .welcome svg { width: 28px; height: 28px; color: var(--mall-accent); }
.conversation { padding: 0; overflow: hidden; }
.history { padding: 20px 26px; height: clamp(280px, calc(100dvh - 435px), 620px); overflow: auto; overscroll-behavior: contain; overflow-anchor: none; }
.welcome { display: grid; gap: 12px; height: 100%; align-content: center; justify-items: center; text-align: center; }
.earlier { display: block; margin: auto; color: var(--mall-accent); }
small, .tools, .welcome p, label { color: var(--mall-muted); font-size: 13px; }
article { overflow-wrap: anywhere; }
article + article { margin-top: 28px; }
.question { width: fit-content; max-width: 88%; margin: 0 0 14px auto; padding: 10px 15px; border-radius: 14px 14px 3px 14px; background: var(--mall-action); color: var(--mall-on-action); }
.answer { margin: 6px 0 10px; line-height: 1.7; white-space: pre-line; }
.citation { margin: 0 0 9px; padding: 8px 10px; font-size: 13px; border-left: 3px solid var(--mall-accent); color: var(--mall-muted); background: var(--mall-canvas); }
.reasons { padding: 7px 12px; background: var(--mall-canvas); border-radius: 8px; }
.cards { display: grid; gap: 8px; grid-template-columns: repeat(auto-fit, minmax(min(150px, 100%), 1fr)); margin-bottom: 10px; }
.cards a { display: grid; align-content: start; gap: 5px; font-size: 14px; border: 1px solid var(--mall-border); border-radius: 10px; padding: 13px; }
.cards a:hover { border-color: var(--mall-accent); }
.cards span, .tools button[aria-pressed=true], article button:hover { color: var(--mall-accent); }
.tools { flex-wrap: wrap; gap: 6px 12px; }
.tools button { min-height: 30px; }
.tools button[aria-pressed=true] { font-weight: 700; text-decoration: underline; text-underline-offset: 4px; }
.composer { border-top: 1px solid var(--mall-border); padding: 15px 24px; display: grid; gap: 9px; }
.composer .tools button { background: var(--mall-tint); color: var(--mall-accent); border-radius: 16px; padding: 4px 10px; }
.ask input, textarea { min-width: 0; width: 100%; flex: 1; padding: 12px; border: 1px solid var(--mall-border); background: var(--mall-canvas); color: var(--mall-ink); border-radius: 9px; font: inherit; }
.adjust { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; margin-top: 10px; }
.adjust input { padding: 7px; width: 105px; border-radius: 8px; background: var(--mall-canvas); color: var(--mall-ink); border: 1px solid var(--mall-border); }
dialog { margin: auto; width: min(460px, 92%); border: 1px solid var(--mall-border); background: var(--mall-surface); color: var(--mall-ink); border-radius: 14px; padding: 22px; }
dialog::backdrop { background: #0f172a66; }
dialog form { display: grid; gap: 14px; }
dialog .tools { justify-content: end; }
button:disabled { opacity: .6; cursor: default; }
@media (max-width: 600px) {
  .history { padding: 12px; height: clamp(240px, calc(100dvh - 382px), 500px); }
  .composer { padding: 12px; }
  .tools { gap: 4px 7px; }
}
</style>
