<script setup lang="ts">
import { onUnmounted, ref, watch } from 'vue'
import { errorText, http } from '@/api/http'
import type { Guide } from '@/data/storeGuides'

interface Suggestion { messageId: string, text: string, source: Guide | null }
const props = defineProps<{ conversation: string, message: string, hasDraft: boolean }>()
const emit = defineEmits<{ use: [text: string] }>()
const suggestion = ref<Suggestion>()
const loading = ref(false)
const error = ref('')
let request: AbortController | undefined

function reset() {
  request?.abort()
  suggestion.value = undefined
  loading.value = false
  error.value = ''
}
watch(() => [props.conversation, props.message], reset)
onUnmounted(reset)

async function suggest() {
  reset()
  request = new AbortController()
  const { signal } = request
  loading.value = true
  try {
    const { data } = await http.get<Suggestion>('/support/chat/' + props.conversation + '/suggestion', { signal })
    if (signal.aborted) return
    if (data.messageId === props.message) suggestion.value = data
    else error.value = '对话已有新消息，请刷新会话后重新生成。'
  } catch (e) {
    if (!signal.aborted) error.value = errorText(e)
  } finally {
    if (!signal.aborted) loading.value = false
  }
}
function apply() {
  if (!suggestion.value || suggestion.value.messageId !== props.message) return
  if (props.hasDraft && !window.confirm('替换当前未发送的回复？')) return
  emit('use', suggestion.value.text)
  reset()
}
</script>

<template>
  <div class="suggestion">
    <button type="button" class="demo-link" :disabled="loading" @click="suggest">{{ loading ? '正在核对说明…' : '生成回复草稿' }}</button>
    <p v-if="error" role="alert">{{ error }}</p>
    <template v-if="suggestion">
      <small v-if="suggestion.source">引自《{{ suggestion.source.title }}》第 {{ suggestion.source.version }} 版</small>
      <small v-else>没有匹配的公开说明，请先核对具体情况。</small>
      <p>{{ suggestion.text }}</p>
      <div>
        <button type="button" class="demo-btn" @click="apply">填入回复框</button>
        <button type="button" class="demo-btn" @click="reset">放弃草稿</button>
      </div>
    </template>
  </div>
</template>
<style scoped>
.suggestion { display:grid; gap:8px; margin:16px 0; padding:14px; background:var(--mall-canvas); border-radius:10px; justify-items:start; }
.suggestion p { white-space:pre-wrap; overflow-wrap:anywhere; }
small { color:var(--mall-muted); }
button + button { margin-left:10px; }
</style>
