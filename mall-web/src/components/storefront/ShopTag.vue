<script setup lang="ts">
import { shopName, type ShopId } from '@/data/storefront'
import StoreIcon from './StoreIcon.vue'

defineProps<{ shopId: ShopId }>()
</script>

<template>
  <RouterLink :to="{ name: 'home', query: { shop: shopId }, hash: '#catalog' }" class="shop-tag">
    <StoreIcon name="shop" />
    {{ shopName(shopId) }}
  </RouterLink>
</template>

<style scoped lang="less">
.shop-tag {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 3px 7px;
  border: 1px solid var(--mall-border-muted);
  border-radius: 6px;
  background: var(--mall-canvas);
  color: var(--mall-muted);
  font-size: 12px;
  line-height: 1.35;
}
.shop-tag:hover {
  border-color: var(--mall-accent-border);
  background: var(--mall-tint);
  color: var(--mall-accent);
}
.shop-tag svg {
  width: 13px;
  height: 13px;
  flex: none;
}
</style>
