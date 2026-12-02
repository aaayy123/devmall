<script setup lang="ts">
import { computed, onUnmounted, ref, useTemplateRef, watch } from 'vue'
import { useRoute } from 'vue-router'
import dayjs from 'dayjs'

import ProductActions from '@/components/storefront/ProductActions.vue'
import ProductIllustration from '@/components/storefront/ProductIllustration.vue'
import { demoShops, findProduct, findShop, priceLabel, sampleProducts } from '@/data/storefront'
import { useDemoCommerce } from '@/stores/demoCommerce'

const route = useRoute()
const commerce = useDemoCommerce()
const shop = computed(() => findShop(route.params.shopId))
const product = computed(() => {
  const candidate = findProduct(route.query.product)
  return candidate?.shopId === shop.value?.id ? candidate : undefined
})
const shopProducts = computed(() => sampleProducts.filter((item) => item.shopId === shop.value?.id))
const messages = computed(() =>
  commerce.conversations.filter((message) => message.shopId === shop.value?.id),
)
const draft = ref('')
const log = useTemplateRef<HTMLElement>('log')

watch(
  () => shop.value?.id,
  (id) => {
    draft.value = ''
    if(id) void commerce.loadConversation(id)
  },
  {immediate:true},
)
const timer=setInterval(()=>{ if(shop.value && !document.hidden) void commerce.loadConversation(shop.value.id) },3000)
onUnmounted(()=>clearInterval(timer))
watch(
  [() => shop.value?.id, () => messages.value.length],
  () => {
    if (log.value) log.value.scrollTop = log.value.scrollHeight
  },
  { immediate: true, flush: 'post' },
)

async function send() {
  if (shop.value && (await commerce.sendMessage(shop.value.id, draft.value, product.value))) {
    draft.value = ''
  }
}
</script>

<template>
  <section class="store-container commerce-page">
    <header class="commerce-heading">
      <div>
        <h1>在线客服</h1>
        <p>从商品卡片发起咨询，也可直接联系平台客服。</p>
      </div>
      <span class="demo-badge">店铺咨询</span>
    </header>

    <div class="commerce-panel chat-layout">
      <nav class="shop-list" aria-label="店铺列表">
        <h2>店铺</h2>
        <RouterLink
          v-for="item in demoShops"
          :key="item.id"
          :to="{ name: 'shop-chat', params: { shopId: item.id } }"
          :class="{ selected: item.id === shop?.id }"
        >
          <span class="shop-avatar">{{ item.initial }}</span>
          <span
            ><strong>{{ item.name }}</strong
            ><small>{{ item.intro }}</small></span
          >
        </RouterLink>
      </nav>

      <div v-if="shop" class="conversation">
        <header>
          <strong>{{ shop.name }}</strong>
          <p>平台客服可以在工作台收到并回复咨询。</p>
          <p v-if="commerce.error" role="alert">{{ commerce.error }}</p>
        </header>
        <div ref="log" class="message-log" role="log" aria-label="聊天记录" aria-live="polite">
          <p v-if="!messages.length" class="empty-message">
            {{ product ? `可以向店铺咨询「${product.name}」。` : '还没有消息，可以先发一条咨询。' }}
          </p>
          <article
            v-for="message in messages"
            :key="message.id"
            class="message-row"
            :class="{ own: message.sender === 'customer' }"
          >
            <div class="message-meta">
              {{
message.sender === 'customer' ? '你' : '客服'
              }}
              ·
              {{ dayjs(message.sentAt).format('HH:mm') }}
            </div>
            <p>{{ message.text }}</p>
          </article>
        </div>
        <form class="message-compose" @submit.prevent="send">
          <input
            v-model="draft"
            aria-label="输入消息"
            placeholder="输入咨询内容…"
            maxlength="500"
          />
          <button class="demo-btn demo-btn--primary" type="submit" :disabled="!draft.trim()">
            发送
          </button>
        </form>
      </div>

      <aside v-if="shop" class="chat-context">
        <h2>{{ product ? '正在咨询' : '店铺商品' }}</h2>
        <template v-if="product">
          <div class="context-art"><ProductIllustration :art="product.art" /></div>
          <h3>{{ product.name }}</h3>
          <p>{{ product.description }}</p>
          <strong class="context-price">{{ priceLabel(product.price) }}</strong>
          <ProductActions :product="product" :show-chat="false" />
        </template>
        <ul v-else>
          <li v-for="item in shopProducts" :key="item.id">
            <RouterLink
              :to="{ name: 'shop-chat', params: { shopId: shop.id }, query: { product: item.id } }"
              class="demo-link"
              >{{ item.name }}</RouterLink
            >
          </li>
        </ul>
      </aside>
      <div v-else class="commerce-empty">找不到该店铺，请从左侧选择。</div>
    </div>
  </section>
</template>

<style scoped lang="less">
.chat-layout {
  display: grid;
  grid-template-columns: 210px minmax(0, 1fr) 242px;
  overflow: hidden;
}
.shop-list,
.chat-context {
  padding: 18px;
  background: var(--mall-canvas);
}
.shop-list {
  border-right: 1px solid var(--mall-border-muted);
}
.chat-context {
  border-left: 1px solid var(--mall-border-muted);
}
.shop-list h2,
.chat-context h2 {
  margin: 0 0 13px;
  font-size: 16px;
}
.shop-list a {
  display: flex;
  align-items: center;
  gap: 9px;
  margin-bottom: 5px;
  padding: 9px 6px;
  border: 1px solid transparent;
  border-radius: 8px;
}
.shop-list a:hover,
.shop-list a.selected {
  border-color: var(--mall-accent-border);
  background: var(--mall-tint);
}
.shop-avatar {
  display: grid;
  flex: none;
  width: 33px;
  height: 33px;
  place-items: center;
  border-radius: 8px;
  background: var(--mall-surface);
  color: var(--mall-accent);
  font-weight: 750;
}
.shop-list strong,
.shop-list small {
  display: block;
}
.shop-list strong {
  font-size: 14px;
}
.shop-list small {
  margin-top: 2px;
  color: var(--mall-muted);
  font-size: 12px;
}
.conversation {
  display: grid;
  grid-template-rows: auto minmax(0, 1fr) auto;
  min-width: 0;
  height: 505px;
}
.conversation header {
  padding: 15px 18px;
  border-bottom: 1px solid var(--mall-border-muted);
}
.conversation header p {
  margin: 4px 0 0;
  color: var(--mall-muted);
  font-size: 13px;
}
.message-log {
  display: flex;
  align-items: flex-start;
  flex-direction: column;
  gap: 13px;
  overflow: auto;
  padding: 16px 18px;
}
.empty-message {
  align-self: center;
  margin: 20px 0;
  color: var(--mall-muted);
  font-size: 14px;
  text-align: center;
}
.message-row {
  max-width: min(86%, 460px);
}
.message-row.own {
  align-self: flex-end;
}
.message-meta {
  margin-bottom: 4px;
  color: var(--mall-muted);
  font-size: 12px;
}
.message-row.own .message-meta {
  text-align: right;
}
.message-row p {
  margin: 0;
  padding: 8px 11px;
  border: 1px solid var(--mall-border-muted);
  border-radius: 9px;
  background: var(--mall-canvas);
  font-size: 14px;
  line-height: 1.6;
  overflow-wrap: anywhere;
  white-space: pre-wrap;
}
.message-row.own p {
  border-color: var(--mall-accent-border);
  background: var(--mall-tint);
}
.message-compose {
  display: flex;
  gap: 8px;
  padding: 13px 16px;
  border-top: 1px solid var(--mall-border-muted);
}
.message-compose input {
  flex: 1;
  min-width: 0;
  padding: 7px 10px;
  border: 1px solid var(--mall-border);
  border-radius: 7px;
  background: var(--mall-surface);
  color: var(--mall-ink);
  font: inherit;
}
.context-art {
  display: grid;
  height: 128px;
  margin-bottom: 10px;
  place-items: center;
  border-radius: 8px;
  background: var(--mall-surface);
}
.context-art svg {
  width: 100%;
  height: 100%;
}
.chat-context h3 {
  margin: 0;
  font-size: 15px;
}
.chat-context p {
  margin: 5px 0;
  color: var(--mall-muted);
  font-size: 13px;
}
.context-price {
  display: block;
  margin: 6px 0 10px;
}
.chat-context ul {
  display: grid;
  gap: 9px;
  padding-left: 16px;
  font-size: 14px;
}
</style>
