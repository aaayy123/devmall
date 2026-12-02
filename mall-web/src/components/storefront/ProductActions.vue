<script setup lang="ts">
import { ref, watch } from 'vue'

import type { DemoProduct } from '@/data/storefront'
import { useDemoCommerce } from '@/stores/demoCommerce'

const props = withDefaults(defineProps<{ product: DemoProduct; showChat?: boolean }>(), {
  showChat: true,
})
const commerce = useDemoCommerce()
const feedback = ref('')
watch(
  () => props.product.id,
  () => {
    feedback.value = ''
  },
)

const busy = ref(false)
async function add() {
  if (busy.value || !props.product.available) return
  busy.value = true
  try { feedback.value = (await commerce.addToCart(props.product)) ? '已加入购物车' : commerce.error }
  finally { busy.value = false }
}
</script>

<template>
  <div class="product-actions">
    <div class="product-buttons">
      <button type="button" class="demo-btn" :disabled="busy || !product.available" @click="add">加入购物车</button>
      <RouterLink
        v-if="product.available"
        :to="{ name: 'checkout', query: { product: product.id, sku: product.skuId } }"
        class="demo-btn demo-btn--primary"
        >立即下单</RouterLink
      >
      <span v-else class="demo-badge">暂时缺货</span>
      <button v-if="commerce.signedIn" type="button" class="demo-btn" @click="commerce.toggleFavorite(product.id)">{{ commerce.favorites.includes(product.id) ? '取消收藏' : '收藏' }}</button>
    </div>
    <div v-if="showChat || feedback" class="product-action-foot">
      <RouterLink
        v-if="showChat"
        :to="{
          name: 'shop-chat',
          params: { shopId: product.shopId },
          query: { product: product.id },
        }"
        class="demo-link"
        >咨询店铺</RouterLink
      >
      <span v-if="feedback" role="status">{{ feedback }}</span>
    </div>
  </div>
</template>

<style scoped lang="less">
.product-actions {
  display: grid;
  gap: 8px;
}
.product-buttons {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.product-buttons .demo-btn {
  min-height: 32px;
  padding-inline: 8px;
  font-size: 13px;
}
.product-action-foot {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 6px;
  min-height: 17px;
  font-size: 12px;
}
.product-action-foot span {
  color: var(--mall-success-text);
}
</style>
