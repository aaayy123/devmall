<script setup lang="ts">
import { onMounted, ref } from 'vue'
import dayjs from 'dayjs'
import { useDemoCommerce, type Notice } from '@/stores/demoCommerce'
import StockArrivalList from '@/components/storefront/StockArrivalList.vue'

const commerce = useDemoCommerce()
const loading = ref(false)
const refreshVersion = ref(0)
const reading = ref(new Set<string>())

async function refresh() {
  loading.value = true
  commerce.error = ''
  try {
    await commerce.refreshNotices()
    refreshVersion.value++
  }
  finally { loading.value = false }
}

async function read(notice: Notice) {
  if (notice.read || reading.value.has(notice.id)) return
  reading.value.add(notice.id)
  commerce.error = ''
  try { await commerce.readNotice(notice.id) }
  finally { reading.value.delete(notice.id) }
}

onMounted(refresh)
</script>

<template>
  <section class="store-container commerce-page">
    <header class="commerce-heading">
      <h1>消息通知</h1>
      <button class="demo-btn" :disabled="loading" @click="refresh">{{ loading ? '正在刷新…' : '刷新通知' }}</button>
    </header>
    <StockArrivalList :refresh-version="refreshVersion" />
    <p v-if="commerce.error" role="alert">{{ commerce.error }}</p>
    <div v-if="commerce.notifications.length" class="commerce-stack">
      <article v-for="n in commerce.notifications" :key="n.id" class="commerce-panel notice-row">
        <div>
          <h2>{{ n.title }}</h2>
          <p>{{ n.content }}</p>
          <small>{{ dayjs(n.createdAt).format('YYYY-MM-DD HH:mm') }}</small>
        </div>
        <div class="notice-actions">
          <RouterLink v-if="n.afterSale" class="demo-btn" @click="read(n)"
            :to="{ name: 'order-detail', params: { receiptId: n.afterSale.orderId },
              query: { afterSale: n.afterSale.caseId, step: n.afterSale.status } }">查看售后申请</RouterLink>
          <RouterLink v-else-if="n.arrival" class="demo-btn" @click="read(n)"
            :to="{ name: 'product-detail', params: { id: n.arrival.productId },
              query: { sku: n.arrival.skuId } }">查看到货规格</RouterLink>
          <button v-if="!n.read" class="demo-btn" :disabled="reading.has(n.id)" @click="read(n)">标为已读</button>
          <span v-else>已读</span>
        </div>
      </article>
    </div>
    <p v-else-if="!loading && !commerce.error" class="commerce-panel commerce-empty">暂无通知。</p>
  </section>
</template>

<style scoped>
.notice-row, .notice-actions { display: flex; flex-wrap: wrap; gap: 12px; align-items: center; }
.notice-row { padding: 16px; justify-content: space-between; overflow-wrap: anywhere; }
.notice-row h2 { margin: 0; font-size: 17px; }
.notice-row p { margin: 6px 0; }
.notice-row small, .notice-actions span { color: var(--mall-muted); }
</style>
