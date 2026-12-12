<script setup lang="ts">
import { computed, onUnmounted, ref } from 'vue'
import type { LocationQuery } from 'vue-router'
import { http } from '@/api/http'
import { alternativeSearches, checkAlternative, type SearchExample } from '@/data/catalogSearch'
import { priceLabel } from '@/data/storefront'

const props = defineProps<{ query: LocationQuery }>()
const abort = new AbortController()
const choices = ref(alternativeSearches(props.query))
const loading = computed(() => choices.value.some(choice => choice.state === 'loading'))
const failed = computed(() => choices.value.some(choice => choice.state === 'failed'))
const suggestions = computed(() => choices.value.filter(choice => choice.example))

function checkSuggestions() {
  for (const choice of choices.value) {
    void checkAlternative(choice, abort.signal, async (params, signal) => {
      // Fetch the link's first page without populating the shared product cache.
      const { data } = await http.get<{ items: SearchExample[] }>('/catalog/products', { params, signal })
      return data.items
    })
  }
}

checkSuggestions()
onUnmounted(() => abort.abort())
</script>

<template>
  <div aria-live="polite">
    <p>当前筛选条件下没有匹配的商品。</p>
    <ul v-if="suggestions.length" aria-label="放宽一项筛选查看有货商品">
      <li v-for="choice in suggestions" :key="choice.filter">
        <RouterLink :to="{ name: 'home', hash: '#catalog', query: choice.query }">
          <strong>{{ choice.label }}</strong>
          <span v-if="choice.example">{{ choice.example.name }} · {{ priceLabel(choice.example.priceCents / 100) }} 有货</span>
        </RouterLink>
      </li>
    </ul>
    <p v-if="loading">正在查找放宽一项筛选就能买到的商品…</p>
    <p v-if="failed">
      部分筛选建议暂时无法加载。
      <button type="button" class="demo-btn" @click="checkSuggestions">重试建议</button>
    </p>
    <p v-else-if="!loading && !suggestions.length">试试其他关键词，或调整筛选条件。</p>
  </div>
</template>

<style scoped>
p { margin: 0; }
p + p, ul + p { margin-top: 8px; }
ul { display: flex; flex-wrap: wrap; justify-content: center; gap: 12px; margin: 14px 0 0; padding: 0; list-style: none; }
li { min-width: 0; }
a { display: grid; gap: 4px; padding: 10px 14px; border: 1px solid var(--mall-border); border-radius: 8px; text-align: left; overflow-wrap: anywhere; }
a:hover { background: var(--mall-tint); border-color: var(--mall-accent-border); }
strong { color: var(--mall-accent); }
span { font-size: 14px; }
</style>
