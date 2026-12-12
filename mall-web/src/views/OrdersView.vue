<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import dayjs from 'dayjs'

import ShopTag from '@/components/storefront/ShopTag.vue'
import OrderPager from '@/components/storefront/OrderPager.vue'
import ReorderDialog from '@/components/storefront/ReorderDialog.vue'
import { priceLabel } from '@/data/storefront'
import { useDemoCommerce } from '@/stores/demoCommerce'
import { useDemoSession } from '@/stores/demoSession'

const commerce = useDemoCommerce()
const session = useDemoSession()
const reorderId = ref('')
watch(() => session.account?.id, () => { reorderId.value = '' })
onMounted(() => void commerce.refreshOrders())
</script>

<template>
  <section class="store-container commerce-page order-history">
    <header class="commerce-heading">
      <div>
        <h1>我的订单</h1>
        <p v-if="commerce.receipts.length">
          已展示 {{ commerce.receipts.length }} 笔订单。
        </p>
        <p v-else>提交订单后，可以在这里查看记录。</p>
      </div>
      <RouterLink :to="{ name: 'home', hash: '#catalog' }" class="demo-btn">继续购物</RouterLink>
    </header>
    <OrderPager scope="customer" />

    <p v-if="commerce.error" role="alert">{{ commerce.error }}</p>
    <div v-if="commerce.receipts.length" class="commerce-stack">
      <article
        v-for="receipt in commerce.receipts"
        :key="receipt.id"
        class="commerce-panel history-card"
      >
        <header class="history-meta">
          <div>
            <h2>订单 {{ receipt.id }}</h2>
            <span>{{
              receipt.createdAt
                ? dayjs(receipt.createdAt).format('YYYY-MM-DD HH:mm')
                : '下单时间未记录'
            }}</span>
          </div>
          <span class="demo-badge">{{ receipt.orders[0]?.statusLabel }}</span>
        </header>
        <ul class="history-shops">
          <li v-for="order in receipt.orders" :key="order.id">
            <div>
              <ShopTag :shop-id="order.shopId" />
              <p>{{ order.items.map((item) => `${item.name} × ${item.quantity}`).join('、') }}</p>
            </div>
            <strong>{{ priceLabel(order.total) }}</strong>
          </li>
        </ul>
        <footer class="history-meta history-footer">
          <div>
            <span>合计 </span><strong>{{ priceLabel(receipt.total) }}</strong>
          </div>
          <div class="history-actions">
            <button v-if="receipt.orders[0]?.items.length" type="button" class="demo-btn"
              :aria-label="`再买一单：订单 ${receipt.id}`" @click="reorderId = receipt.id">再买一单</button>
            <RouterLink
              :to="{ name: 'order-detail', params: { receiptId: receipt.id } }"
              class="demo-btn"
              :aria-label="`查看详情：订单 ${receipt.id}`"
              >查看详情</RouterLink
            >
          </div>
        </footer>
      </article>
    </div>
    <div v-else-if="!commerce.pages.customer.loading && !commerce.error" class="commerce-panel commerce-empty">
      <p>没有符合当前筛选的订单。</p>
      <RouterLink :to="{ name: 'home', hash: '#catalog' }" class="demo-btn demo-btn--primary"
        >去逛商品</RouterLink
      >
    </div>
    <OrderPager scope="customer" placement="more" />
    <ReorderDialog v-if="reorderId" :key="reorderId" :order-id="reorderId" @close="reorderId = ''" />
  </section>
</template>

<style scoped lang="less">
.history-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 12px 16px;
}
.history-meta h2 {
  margin: 0 0 3px;
  font-size: 15px;
}
.history-meta div > span {
  color: var(--mall-muted);
  font-size: 13px;
}
.history-actions { display: flex; flex-wrap: wrap; gap: 8px; }
.history-shops {
  margin: 0;
  padding: 0 16px;
  border-top: 1px solid var(--mall-border-muted);
  list-style: none;
}
.history-shops li {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 9px;
  padding: 12px 0;
}
.history-shops li + li,
.history-footer {
  border-top: 1px solid var(--mall-border-muted);
}
.history-shops p {
  margin: 6px 0 0;
  font-size: 14px;
  overflow-wrap: anywhere;
}
.history-shops strong,
.history-footer strong {
  white-space: nowrap;
}
.order-processed {
  margin-left: 7px;
}
</style>
