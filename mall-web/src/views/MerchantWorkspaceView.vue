<script setup lang="ts">
import { computed, onUnmounted, ref, useTemplateRef, watch } from 'vue'
import { useRouter } from 'vue-router'
import dayjs from 'dayjs'

import ProfileView from './ProfileView.vue'

import ProductIllustration from '@/components/storefront/ProductIllustration.vue'
import StoreIcon from '@/components/storefront/StoreIcon.vue'
import OrderPager from '@/components/storefront/OrderPager.vue'
import { errorText, http } from '@/api/http'
import { findProduct, findShop, loadCatalog, priceLabel } from '@/data/storefront'
import { useDemoCommerce } from '@/stores/demoCommerce'
import { merchantMenu, useDemoSession, type MerchantSection } from '@/stores/demoSession'

const props = defineProps<{ section: MerchantSection }>()
const router = useRouter()
const session = useDemoSession()
const commerce = useDemoCommerce()
const shop = computed(() => findShop(session.merchantShopId))
const selection = computed(
  () => merchantMenu.find((item) => item.key === props.section) ?? merchantMenu[0],
)
const labels = {
  overview: '查看已授权店铺的商品、订单和顾客咨询。',
  products: '查看所属店铺的商品，管理上下架。',
  orders: '顾客下单后，本店的订单会出现在这里。',
  chat: '来自顾客端的咨询会显示在这里，回复也会出现在顾客的会话中。',
  profile: '查看并编辑当前商家账号的个人信息。',
}
interface Managed {id:string; name:string; category:string; shopId:string; priceCents:number; status:number}
const products=ref<Managed[]>([])
const localError=ref('')
async function loadProducts(){
  try { products.value=(await http.get<Managed[]>('/merchant/products')).data }
  catch(e:unknown){localError.value=errorText(e)}
}
async function toggle(product:Managed){
  localError.value=''
  try{ await http.patch('/merchant/products/'+product.id+'/visibility',{visible:product.status!==1}); await loadProducts(); await loadCatalog() }
  catch(e:unknown){localError.value=errorText(e)}
}
watch(()=>props.section,(section)=>{
  if(section==='products'||section==='overview') void loadProducts()
  if(section==='orders'||section==='overview') void commerce.refreshMerchant()
  if(section==='chat'||section==='overview') void commerce.refreshThreads()
},{immediate:true})
const timer=setInterval(()=>{if(props.section==='chat'&&!document.hidden) void commerce.refreshThreads()},3000)
onUnmounted(()=>clearInterval(timer))
const pending = computed(() => commerce.merchantOrders.filter((order) => order.status===20).length)
const incoming = computed(
  () => commerce.merchantMessages.filter((item) => item.sender === 'customer').length,
)
const latest = computed(() =>
  props.section === 'overview' ? commerce.merchantOrders.slice(0, 3) : commerce.merchantOrders,
)
const selectedThread = ref('')
const thread = computed(
  () =>
    commerce.merchantThreads.find((item) => item.id === selectedThread.value) ??
    commerce.merchantThreads[0],
)
const canReply = computed(
  () => thread.value?.messages.some((message) => message.sender === 'customer') ?? false,
)
const draft = ref('')
watch(
  () => thread.value?.id,
  () => {
    draft.value = ''
  },
)
const log = useTemplateRef<HTMLElement>('log')

watch(
  [() => props.section, () => thread.value?.id, () => thread.value?.messages.length],
  () => {
    if (log.value) log.value.scrollTop = log.value.scrollHeight
  },
  { flush: 'post' },
)

async function send() {
  if (thread.value && await commerce.replyAsMerchant(thread.value.id, draft.value)) draft.value = ''
}

async function signOut() {
  try{await session.signOut();await router.replace({name:'home'})}catch(e:unknown){localError.value=errorText(e)}
}
</script>

<template>
  <div class="merchant-shell">
    <aside class="merchant-sidebar">
      <RouterLink :to="{ name: 'merchant-home' }" class="merchant-brand">
        <span><StoreIcon name="bag" /></span>
        <div><strong>DevMall</strong><small>商家工作台</small></div>
      </RouterLink>
      <div class="merchant-shop">
        <span class="shop-avatar">{{ shop?.initial }}</span>
        <div>
          <strong>{{ shop?.name }}</strong
          ><small>当前绑定店铺</small>
        </div>
      </div>
      <nav aria-label="商家工作台">
        <RouterLink v-for="item in merchantMenu" :key="item.key" :to="{ name: item.name }">
          <StoreIcon :name="item.icon" />{{ item.label }}
        </RouterLink>
      </nav>
    </aside>

    <main class="merchant-main">
      <div class="merchant-top">
        <span>店铺管理 / {{ selection.label }}</span>
        <div>
          <span class="demo-badge">商家演示</span
          ><button class="demo-btn" type="button" @click="signOut">退出登录</button>
        </div>
      </div>
      <div class="merchant-content">
        <header class="workspace-heading">
          <h1>{{ selection.label }}</h1>
          <p>{{ labels[section] }}</p>
        </header>

        <div v-if="section === 'overview'" class="workspace-metrics" aria-label="经营数据">
          <RouterLink class="commerce-panel metric" :to="{ name: 'merchant-products' }">
            <span>本店商品</span><strong>{{ products.length }}</strong
            ><small>查看在售商品</small>
          </RouterLink>
          <RouterLink class="commerce-panel metric" :to="{ name: 'merchant-orders' }">
            <span>待处理订单</span><strong>{{ pending }}</strong
            ><small>查看店铺订单</small>
          </RouterLink>
          <RouterLink class="commerce-panel metric" :to="{ name: 'merchant-chat' }">
            <span>顾客留言</span><strong>{{ incoming }}</strong
            ><small>查看顾客咨询</small>
          </RouterLink>
        </div>

        <p v-if="localError || commerce.error" role="alert">{{ localError || commerce.error }}</p>
        <section v-if="section === 'products'" class="commerce-panel workspace-panel">
          <div class="workspace-bar">
            <h2>我的商品</h2>
            <span>{{ products.length }} 件</span>
          </div>
          <ul class="workspace-list">
            <li v-for="product in products" :key="product.id" class="inventory-row">
              <div class="inventory-art"><ProductIllustration :art="findProduct(product.id)?.art ?? 'speaker'" /></div>
              <div>
                <strong>{{ product.name }}</strong>
                <p>{{ findShop(product.shopId)?.name }} · {{ product.status === 1 ? '在售' : '已下架' }}</p>
              </div>
              <div><strong>{{ priceLabel(product.priceCents / 100) }}</strong> <button class="demo-btn" @click="toggle(product)">{{ product.status===1 ? '下架' : '上架' }}</button></div>
            </li>
          </ul>
        </section>

        <section
          v-if="section === 'orders' || section === 'overview'"
          class="commerce-panel workspace-panel"
        >
          <div class="workspace-bar">
            <h2>{{ section === 'overview' ? '最近订单' : '本店订单' }}</h2>
            <RouterLink
              v-if="section === 'overview'"
              :to="{ name: 'merchant-orders' }"
              class="demo-link"
              >查看全部</RouterLink
            >
            <OrderPager v-else scope="merchant" />
          </div>
          <p v-if="!latest.length && !commerce.pages.merchant.loading" class="workspace-empty">
            暂无待发货或已履约订单。顾客完成沙箱支付后，订单会显示在这里。
          </p>
          <ul v-else class="workspace-list">
            <li v-for="order in latest" :key="order.id" class="workspace-order">
              <div>
                <strong>单号 {{ order.id }}</strong>
                <p>{{ order.items.map((item) => `${item.name} × ${item.quantity}`).join('、') }}</p>
                <small>{{
                  order.createdAt
                    ? dayjs(order.createdAt).format('YYYY-MM-DD HH:mm')
                    : '旧记录，时间未记录'
                }}</small>
              </div>
              <div class="order-meta">
                <strong>{{ priceLabel(order.total) }}</strong>
                <span class="demo-badge">{{
                  order.statusLabel
                }}</span>
                <button
                  v-if="section === 'orders' && order.status===20"
                  class="demo-btn"
                  type="button"
                  @click="commerce.processShopOrder(order.id)"
                >
                  确认发货
                </button>
              </div>
            </li>
          </ul>
          <OrderPager v-if="section==='orders'" scope="merchant" placement="more" />
        </section>

        <ProfileView v-if="section === 'profile'" embedded />

        <section v-if="section === 'chat'" class="commerce-panel workspace-panel inbox">
          <div class="workspace-bar">
            <h2>顾客会话</h2>
            <label v-if="commerce.merchantThreads.length" class="inbox-customer">
              顾客
              <select
                :value="thread?.id"
                @change="selectedThread = ($event.target as HTMLSelectElement).value"
              >
                <option v-for="item in commerce.merchantThreads" :key="item.id" :value="item.id">
                  {{ item.name }}
                </option>
              </select>
            </label>
            <span v-else>仅当前店铺</span>
          </div>
          <div ref="log" class="inbox-log" role="log" aria-label="店铺咨询记录" aria-live="polite">
            <p v-if="!incoming" class="workspace-empty">
              暂无咨询。顾客可在商品卡点击「咨询店铺」发消息。
            </p>
            <div
              v-for="message in thread?.messages ?? []"
              :key="message.id"
              class="inbox-message"
              :class="{ own: message.sender === 'merchant' }"
            >
              <small
                >{{
                  message.sender === 'customer'
                    ? '顾客'
                    : message.sender === 'merchant'
                      ? '我'
                      : '历史模拟客服'
                }}
                · {{ dayjs(message.sentAt).format('HH:mm') }}</small
              >
              <span v-if="message.productId" class="inbox-product">{{
                findProduct(message.productId)?.name
              }}</span>
              <p>{{ message.text }}</p>
            </div>
          </div>
          <form class="inbox-form" @submit.prevent="send">
            <input
              v-model="draft"
              aria-label="回复顾客"
              placeholder="输入店铺回复…"
              maxlength="500"
              :disabled="!canReply"
            />
            <button
              class="demo-btn demo-btn--primary"
              type="submit"
              :disabled="!canReply || !draft.trim()"
            >
              发送回复
            </button>
          </form>
        </section>
      </div>
    </main>
  </div>
</template>

<style scoped lang="less">
.merchant-shell {
  display: grid;
  min-height: 100dvh;
  grid-template-columns: 230px minmax(0, 1fr);
}
.merchant-sidebar {
  padding: 23px 15px;
  border-right: 1px solid var(--mall-border);
  background: var(--mall-surface);
}
.merchant-brand,
.merchant-shop {
  display: flex;
  align-items: center;
  gap: 10px;
}
.merchant-brand {
  padding: 0 5px 19px;
}
.merchant-brand > span,
.shop-avatar {
  display: grid;
  flex: none;
  width: 37px;
  height: 37px;
  place-items: center;
  border-radius: 9px;
}
.merchant-brand > span {
  background: var(--mall-ink);
  color: var(--mall-surface);
}
.merchant-brand svg,
.merchant-sidebar nav svg {
  width: 18px;
  height: 18px;
}
.merchant-brand strong {
  font-size: 20px;
  letter-spacing: -0.04em;
}
.merchant-brand small,
.merchant-shop small {
  display: block;
  margin-top: 2px;
  color: var(--mall-muted);
  font-size: 12px;
}
.merchant-shop {
  padding: 10px;
  border: 1px solid var(--mall-border-muted);
  border-radius: 9px;
  background: var(--mall-canvas);
  font-size: 14px;
}
.shop-avatar {
  background: var(--mall-success-tint);
  color: var(--mall-success-text);
  font-weight: 750;
}
.merchant-sidebar nav {
  display: grid;
  gap: 4px;
  margin-top: 18px;
}
.merchant-sidebar nav a {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 10px 9px;
  border: 1px solid transparent;
  border-radius: 7px;
  color: var(--mall-muted);
  font-size: 14px;
  font-weight: 650;
}
.merchant-sidebar nav a:hover,
.merchant-sidebar nav .router-link-exact-active {
  border-color: var(--mall-accent-border);
  background: var(--mall-tint);
  color: var(--mall-accent);
}
.merchant-main {
  min-width: 0;
}
.merchant-top {
  display: flex;
  min-height: 61px;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 8px clamp(13px, 3vw, 34px);
  border-bottom: 1px solid var(--mall-border);
  background: var(--mall-surface);
  color: var(--mall-muted);
  font-size: 14px;
}
.merchant-top > div {
  display: flex;
  align-items: center;
  gap: 8px;
}
.merchant-content {
  width: min(100%, 1200px);
  margin-inline: auto;
  padding: clamp(15px, 3vw, 34px);
}
.workspace-heading h1 {
  margin: 0;
  font-size: clamp(25px, 3vw, 34px);
  letter-spacing: -0.03em;
}
.workspace-heading p {
  margin: 6px 0 19px;
  color: var(--mall-muted);
  font-size: 14px;
  line-height: 1.55;
}
.workspace-metrics {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 17px;
}
.metric {
  display: grid;
  gap: 5px;
  padding: 14px;
  color: var(--mall-muted);
  font-size: 14px;
}
.metric:hover {
  border-color: var(--mall-accent-border);
}
.metric strong {
  color: var(--mall-ink);
  font-size: 29px;
}
.metric small {
  color: var(--mall-accent);
  font-size: 12px;
}
.workspace-panel {
  overflow: hidden;
}
.workspace-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 13px 16px;
  border-bottom: 1px solid var(--mall-border-muted);
}
.workspace-bar h2 {
  margin: 0;
  font-size: 16px;
}
.workspace-bar span,
.workspace-bar a {
  color: var(--mall-muted);
  font-size: 13px;
}
.workspace-bar a {
  color: var(--mall-accent);
}
.workspace-empty {
  margin: 0;
  padding: 20px 15px;
  color: var(--mall-muted);
  font-size: 14px;
  line-height: 1.55;
}
.workspace-list {
  margin: 0;
  padding: 0;
  list-style: none;
}
.workspace-list li + li {
  border-top: 1px solid var(--mall-border-muted);
}
.inventory-row,
.workspace-order {
  display: grid;
  align-items: center;
  gap: 12px;
  padding: 12px 16px;
  font-size: 14px;
}
.inventory-row {
  grid-template-columns: 62px minmax(0, 1fr) auto;
}
.workspace-order {
  grid-template-columns: minmax(0, 1fr) auto;
}
.inventory-art {
  display: grid;
  height: 47px;
  place-items: center;
  border-radius: 7px;
  background: var(--mall-canvas);
}
.inventory-art svg {
  width: 100%;
  height: 100%;
}
.inventory-row p,
.workspace-order p {
  margin: 4px 0;
  color: var(--mall-muted);
  overflow-wrap: anywhere;
}
.workspace-order small {
  color: var(--mall-muted);
}
.order-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
}
.inbox-log {
  display: flex;
  max-height: 415px;
  min-height: 260px;
  flex-direction: column;
  align-items: start;
  gap: 12px;
  overflow: auto;
  padding: 13px 16px;
}
.inbox-message {
  max-width: min(88%, 560px);
  padding: 8px 12px;
  border: 1px solid var(--mall-border-muted);
  border-radius: 8px;
  background: var(--mall-canvas);
}
.inbox-message.own {
  align-self: end;
  border-color: var(--mall-accent-border);
  background: var(--mall-tint);
}
.inbox-message small {
  color: var(--mall-muted);
}
.inbox-message p {
  margin: 4px 0 0;
  font-size: 14px;
  overflow-wrap: anywhere;
  white-space: pre-wrap;
}
.inbox-product {
  display: block;
  margin-top: 4px;
  color: var(--mall-accent);
  font-size: 12px;
}
.inbox-form {
  display: flex;
  gap: 8px;
  padding: 12px 15px;
  border-top: 1px solid var(--mall-border-muted);
}
.inbox-form input {
  min-width: 0;
  flex: 1;
  padding: 6px 9px;
  border: 1px solid var(--mall-border);
  border-radius: 7px;
  color: var(--mall-ink);
  font: inherit;
}

@media (max-width: 690px) {
  .merchant-shell {
    grid-template-columns: minmax(0, 1fr);
  }
  .merchant-sidebar {
    padding: 11px;
    border-right: 0;
  }
  .merchant-brand {
    padding-bottom: 9px;
  }
  .merchant-sidebar nav {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    margin-top: 8px;
  }
  .merchant-top {
    min-height: 49px;
  }
  .workspace-order {
    grid-template-columns: minmax(0, 1fr);
  }
  .order-meta {
    justify-content: flex-start;
  }
  .workspace-metrics {
    gap: 6px;
  }
  .metric {
    padding: 9px;
  }
}
.inbox-customer {
  display: flex;
  align-items: center;
  gap: 7px;
  color: var(--mall-muted);
  font-size: 13px;
}
.inbox-customer select {
  max-width: 160px;
  min-width: 0;
  padding: 5px 8px;
  border: 1px solid var(--mall-border);
  border-radius: 7px;
  background: var(--mall-surface);
  color: var(--mall-ink);
  font: inherit;
}
</style>
