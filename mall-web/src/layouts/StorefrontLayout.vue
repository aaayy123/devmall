<script setup lang="ts">
import { RouterView, useRoute } from 'vue-router'
import AppNavbar from '@/components/storefront/AppNavbar.vue'

const route = useRoute()
</script>

<template>
  <div class="storefront" :class="{ 'storefront--commerce': route.meta.commercePage }">
    <a href="#main-content" class="skip-link">跳到主要内容</a>
    <AppNavbar :commerce-page="Boolean(route.meta.commercePage)" />
    <main id="main-content" tabindex="-1">
      <RouterView />
    </main>
    <footer class="store-footer">
      <div class="store-container footer-inner">
        <strong>DevMall</strong>
        <span>商城前端预览 · 商品信息仅供演示</span>
      </div>
    </footer>
  </div>
</template>

<style scoped lang="less">
.storefront {
  display: flex;
  min-width: 960px;
  min-height: 100vh;
  flex-direction: column;
}
main {
  flex: 1;
}
.store-footer {
  margin-top: 58px;
  border-top: 1px solid var(--mall-border);
  background: var(--mall-surface);
}
.footer-inner {
  display: flex;
  min-height: 75px;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  color: var(--mall-muted);
  font-size: 14px;
}
.footer-inner strong {
  color: var(--mall-ink);
  font-size: 18px;
  font-weight: 780;
  letter-spacing: -0.5px;
}
.skip-link {
  position: fixed;
  z-index: 50;
  top: 12px;
  left: 12px;
  transform: translateY(-200%);
  padding: 8px 12px;
  border-radius: 8px;
  background: var(--mall-surface);
  color: var(--mall-accent);
}
.skip-link:focus {
  transform: translateY(0);
}
@media (max-width: 959px) {
  .storefront--commerce {
    min-width: 0;
  }
  .storefront--commerce :deep(.store-container) {
    width: min(1280px, calc(100% - 28px));
  }
  .storefront--commerce :deep(.commerce-page) {
    padding-top: 18px;
  }
  .storefront--commerce :deep(.commerce-heading) {
    flex-wrap: wrap;
    align-items: flex-start;
    gap: 10px;
  }
  .storefront--commerce :deep(.commerce-grid) {
    grid-template-columns: minmax(0, 1fr);
    gap: 12px;
  }
  .storefront--commerce .footer-inner {
    min-height: 64px;
    flex-wrap: wrap;
    justify-content: flex-start;
  }
}
</style>
