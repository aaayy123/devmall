<script setup lang="ts">
import { computed } from 'vue'
import { comparisonLimit } from '@/data/comparison'
import { useComparison } from '@/data/useComparison'
import type { DemoProduct } from '@/data/storefront'

const props = defineProps<{ product: DemoProduct }>()
const comparison = useComparison()
const checked = computed(() => comparison.has(props.product))
const full = computed(() => !checked.value && comparison.entries.length >= comparisonLimit)
</script>

<template>
  <label :class="{ full }">
    <input type="checkbox" :checked="checked" :disabled="full" @change="comparison.toggle(product)" />
    <span>{{ full ? '对比已满' : checked ? '已加入对比' : '加入对比' }} · {{ product.spec }}</span>
  </label>
</template>

<style scoped>
label { display: flex; align-items: center; gap: 6px; min-height: 32px; margin-top: 6px; color: var(--mall-accent); font-size: 13px; overflow-wrap: anywhere; cursor: pointer; }
input { margin: 0; width: 16px; height: 16px; flex: none; accent-color: var(--mall-accent); }
.full { color: var(--mall-muted); cursor: default; }
</style>
