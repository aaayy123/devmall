<script setup lang="ts">
import { ref, watch } from 'vue'

const props = defineProps<{ value: string; label: string }>()
const status = ref('')
let request = 0

watch(() => props.value, () => {
  request++
  status.value = ''
})

async function copy() {
  const current = ++request
  status.value = ''
  try {
    await navigator.clipboard.writeText(props.value)
    if (current === request) status.value = '已复制'
  } catch {
    if (current === request) status.value = '请选中编号手动复制'
  }
}
</script>

<template>
  <span class="copy-value">
    <button class="demo-btn copy-value-button" type="button" @click="copy">{{ label }}</button>
    <span v-if="status" role="status">{{ status }}</span>
  </span>
</template>

<style scoped>
.copy-value { display: inline-flex; align-items: center; flex-wrap: wrap; gap: 6px; }
.copy-value-button { padding: 3px 8px; font-size: 0.875rem; }
</style>
