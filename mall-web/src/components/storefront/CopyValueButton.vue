<script setup lang="ts">
import { ref, watch } from 'vue'

const props = defineProps<{ value: string; label: string }>()
const status = ref<'copied' | 'manual'>()
let request = 0

watch(() => props.value, () => {
  request++
  status.value = undefined
})

async function copy() {
  const current = ++request
  status.value = undefined
  try {
    await navigator.clipboard.writeText(props.value)
    if (current === request) status.value = 'copied'
  } catch {
    if (current === request) status.value = 'manual'
  }
}
</script>

<template>
  <span class="copy-value">
    <button class="demo-btn copy-value-button" type="button" @click="copy">{{ label }}</button>
    <span v-if="status === 'copied'" role="status">已复制</span>
    <span v-if="status === 'manual'" role="status">{{ value.includes('\n') ? '请手动复制下方清单' : '请选中编号手动复制' }}</span>
    <textarea v-if="status === 'manual' && value.includes('\n')" readonly :value="value"
      aria-label="手动复制清单" @focus="($event.target as HTMLTextAreaElement).select()" />
  </span>
</template>

<style scoped>
.copy-value { display: inline-flex; align-items: center; flex-wrap: wrap; gap: 6px; }
.copy-value-button { padding: 3px 8px; font-size: 0.875rem; }
.copy-value textarea { flex-basis: 100%; min-height: 5em; }
</style>
