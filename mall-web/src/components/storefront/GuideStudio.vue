<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import dayjs from 'dayjs'
import { errorText, http } from '@/api/http'
import {
  feedbackSummary, guideTopics, type Topic, type Action, type Feedback, type Revision, type Editor,
} from '@/data/storeGuides'

const props = defineProps<{ refreshToken: number }>()
const root = '/operations/assistant/'
const topic = ref<Topic>('RETURN')
const editor = ref<Editor>()
const latest = computed(() => editor.value?.history[0])
const pending = ref<Action>()
const actionLabels = { DRAFT: '保存草稿', PUBLISH: '发布说明', WITHDRAW: '撤下说明' }
const statusLabels = { DRAFT: '草稿', PUBLISH: '已发布', WITHDRAW: '已撤下' }
const title = ref('')
const body = ref('')
const dirty = computed(() => title.value !== (latest.value?.title ?? '') || body.value !== (latest.value?.body ?? ''))
const busy = ref(false)
const failure = ref('')
const notice = ref('')
const days = ref(7)
const feedback = ref<Feedback[]>([])
const loadingStats = ref(false)
const statsError = ref('')
const totals = computed(() => feedbackSummary(feedback.value))
const endpoint = computed(() => root + 'guides/' + topic.value)

function apply(value: Editor) {
  editor.value = value
  title.value = latest.value?.title ?? ''
  body.value = latest.value?.body ?? ''
  pending.value = undefined
}

function replaceDraft(revision: Revision) {
  if (dirty.value && !window.confirm('用这份历史内容替换未保存的编辑？')) return
  title.value = revision.title
  body.value = revision.body
  notice.value = '已载入第 ' + revision.version + ' 版，仅替换编辑框。'
  pending.value = undefined
}

async function open(next: Topic) {
  if (busy.value) return
  if (dirty.value && !window.confirm('放弃未保存的编辑并重新载入？')) return
  busy.value = true
  notice.value = failure.value = ''
  pending.value = undefined
  try {
    const { data } = await http.get<Editor>(root + 'guides/' + next)
    topic.value = next
    apply(data)
  } catch (e) {
    failure.value = errorText(e)
  } finally {
    busy.value = false
  }
}

async function save(action: Action) {
  if (!editor.value || busy.value || (action !== 'DRAFT' && (dirty.value || action !== pending.value))) return
  const payload = { action, version: latest.value?.version ?? 0,
    ...(action === 'DRAFT' ? { title: title.value, body: body.value } : {}) }
  busy.value = true
  notice.value = failure.value = ''
  try {
    const { data } = await http.put<Editor>(endpoint.value, payload)
    apply(data)
    notice.value = action === 'DRAFT' ? '草稿已保存，公开说明未变更。'
      : action === 'PUBLISH' ? '已发布，顾客和客服现在可引用该版本。' : '已撤下，助手将停止引用这份说明。'
  } catch (e) {
    failure.value = errorText(e)
    pending.value = undefined
  } finally {
    busy.value = false
  }
}

watch(() => props.refreshToken, () => void open(topic.value), { immediate: true })
watch([days, () => props.refreshToken], async ([range], _old, cleanup) => {
  const cancel = new AbortController()
  cleanup(() => cancel.abort())
  statsError.value = ''
  loadingStats.value = true
  try {
    const { data } = await http.get<Feedback[]>(root + 'feedback', { params: { days: range }, signal: cancel.signal })
    if (!cancel.signal.aborted) feedback.value = data
  } catch (e) {
    if (!cancel.signal.aborted) statsError.value = errorText(e)
  } finally {
    if (!cancel.signal.aborted) loadingStats.value = false
  }
}, { immediate: true })
</script>

<template>
  <section class="studio">
    <section class="commerce-panel editor">
      <header>
        <h2>店铺说明</h2>
        <button class="demo-link" :disabled="busy" @click="open(topic)">重新载入</button>
      </header>
      <p>仅已发布的正文供购物助手和客服引用。不要填写个人信息或内部操作说明。</p>
      <div class="topics" role="group" aria-label="说明主题">
        <button v-for="(label, id) in guideTopics" :key="id" class="demo-btn"
          :aria-pressed="topic === id" :disabled="busy" @click="open(id)">{{ label }}</button>
      </div>
      <p v-if="failure" role="alert">{{ failure }}</p>
      <p v-if="notice" class="notice" role="status">{{ notice }}</p>
      <template v-if="editor">
        <div class="public">
          <template v-if="editor.published">
            <small>当前公开 · 第 {{ editor.published.version }} 版 · {{ dayjs(editor.published.updatedAt).format('YYYY-MM-DD HH:mm') }}</small>
            <h3>{{ editor.published.title }}</h3>
            <p>{{ editor.published.body }}</p>
          </template>
          <p v-else>未公开。顾客询问此主题时，助手会建议联系人工客服。</p>
        </div>
        <form @submit.prevent="save('DRAFT')">
          <label>标题<input v-model="title" maxlength="64" :disabled="busy || !!pending" required /></label>
          <label>说明正文<textarea v-model="body" rows="6" :disabled="busy || !!pending" maxlength="480" required /></label>
          <small>{{ body.length }}/480 · {{ dirty ? '尚未保存' : latest ? statusLabels[latest.action] + ' · 第 ' + latest.version + ' 版' : '新草稿' }}</small>
          <div v-if="!pending" class="actions">
            <button class="demo-btn" :disabled="busy || !title.trim() || !body.trim() || (!dirty && latest?.action === 'DRAFT')">保存草稿</button>
            <button type="button" class="demo-btn demo-btn--primary"
              :disabled="busy || dirty || latest?.action !== 'DRAFT'" @click="pending = 'PUBLISH'">发布说明</button>
            <button v-if="editor.published" class="demo-link" :disabled="busy || dirty" type="button"
              @click="pending = 'WITHDRAW'">撤下说明</button>
          </div>
          <div v-else role="group" :aria-label="actionLabels[pending]" class="confirm">
            <p v-if="pending === 'PUBLISH'">确认将上方草稿公开给顾客？旧版答复将显示为已失效。</p>
            <p v-else>确定撤下当前公开版本？历史修订仍保留在工作台。</p>
            <div class="actions">
              <button type="button" class="demo-btn" :disabled="busy" @click="pending = undefined">取消</button>
              <button type="button" class="demo-btn demo-btn--primary" :disabled="busy" @click="save(pending)">确认{{ actionLabels[pending] }}</button>
            </div>
          </div>
        </form>
      </template>
      <p v-else-if="busy" role="status">正在加载说明…</p>
    </section>
    <aside>
      <section class="commerce-panel stats">
        <header>
          <h2>助手反馈</h2>
          <select v-model.number="days" aria-label="反馈统计周期">
            <option :value="7">近 7 天</option><option :value="30">近 30 天</option>
          </select>
        </header>
        <p v-if="loadingStats" role="status">统计中…</p>
        <p v-else-if="statsError" role="alert">{{ statsError }}</p>
        <p v-else-if="!totals.total">暂无评价。</p>
        <template v-else>
          <strong class="percent">{{ totals.percent }}%</strong>
          <p>有帮助 {{ totals.helpful }} 条 · 没解决 {{ totals.unresolved }} 条</p>
          <div v-for="reason in totals.reasons" :key="reason.label" class="reason">
            <span>{{ reason.label }}</span>
            <meter min="0" :max="totals.unresolved" :value="reason.count">{{ reason.count }}</meter>
            <strong>{{ reason.count }}</strong>
          </div>
        </template>
        <small>每条回答只计最后一次评价，不展示顾客信息和聊天原文。</small>
      </section>
      <section v-if="editor?.history.length" class="commerce-panel revisions">
        <h2>最近修订</h2>
        <details v-for="item in editor.history" :key="item.version">
          <summary>第 {{ item.version }} 版 · {{ statusLabels[item.action] }} · {{ dayjs(item.updatedAt).format('MM-DD HH:mm') }}</summary>
          <small>操作人 {{ item.actorId }}</small>
          <h3>{{ item.title }}</h3><p>{{ item.body }}</p>
          <button class="demo-link" :disabled="busy || !!pending" @click="replaceDraft(item)">载入编辑框</button>
        </details>
      </section>
    </aside>
  </section>
</template>

<style scoped>
.studio { display: grid; grid-template-columns: minmax(0, 1.8fr) minmax(270px, 1fr); gap: 20px; align-items: start; overflow-wrap: anywhere; }
.commerce-panel { padding: 21px; min-width: 0; }
.studio :is(h2, h3, p) { margin: 0; }
.notice { padding: 8px 12px; border-radius: 8px; }
aside, .editor, .stats, .revisions, form, label, .public, .confirm { display: grid; gap: 13px; min-width: 0; }
h2 { font-size: 18px; }
h3 { font-size: 16px; }
header, .actions, .topics { display: flex; align-items: center; gap: 9px; flex-wrap: wrap; }
header { justify-content: space-between; }
small, p, summary { color: var(--mall-muted); font-size: 14px; line-height: 1.7; }
.public, .confirm { background: var(--mall-canvas); padding: 15px; border-radius: 12px; }
.public p, details p { white-space: pre-wrap; color: var(--mall-ink); }
button[aria-pressed=true], .notice { background: var(--mall-tint); color: var(--mall-accent); }
label { gap: 6px; }
input, textarea, select { padding: 10px; border: 1px solid var(--mall-border); border-radius: 9px; background: var(--mall-surface); color: inherit; font: inherit; min-width: 0; }
textarea { resize: vertical; }
.percent { font-size: 30px; color: var(--mall-accent); }
.reason { display: grid; align-items: center; grid-template-columns: 6em 1fr 2em; gap: 8px; }
meter { width: 100%; }
summary { cursor: pointer; }
details { border-top: 1px solid var(--mall-border); padding-top: 9px; }
.studio details > * + * { display: block; margin-top: 8px; }
@media (max-width: 820px) { .studio { grid-template-columns: minmax(0, 1fr); } .commerce-panel { padding: 14px; } }
</style>
