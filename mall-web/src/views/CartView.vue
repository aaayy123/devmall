<script setup lang="ts">
import { isAxiosError } from 'axios'
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'

import { errorText, http } from '@/api/http'
import ProductIllustration from '@/components/storefront/ProductIllustration.vue'
import SavedCartPanel from '@/components/storefront/SavedCartPanel.vue'
import ShopTag from '@/components/storefront/ShopTag.vue'
import { priceLabel } from '@/data/storefront'
import { CART_LIMIT, groupByShop, totalPrice, useDemoCommerce } from '@/stores/demoCommerce'
import { useDemoSession } from '@/stores/demoSession'

const commerce = useDemoCommerce()
const session = useDemoSession()
onMounted(() => void commerce.refreshCart())
const groups = computed(() => groupByShop(commerce.cartLines))
const total = computed(() => totalPrice(commerce.checkedLines))

type Change = { action: 'SPLIT' | 'RESTORE' | 'DISCARD'; skuId: string; token: string; quantity: number }
const pending = ref<Change>()
const working = ref(false)
const stale = ref(false)
const notice = ref('')
const failure = ref('')
const blocked = computed(() => working.value || stale.value || !!pending.value)
let abort = new AbortController()
onUnmounted(() => abort.abort())
watch(() => session.account?.id, () => {
  abort.abort()
  abort = new AbortController()
  pending.value = undefined
  working.value = stale.value = false
  notice.value = failure.value = ''
}, { flush: 'sync' })

async function reload() {
  if (working.value || !commerce.signedIn) return
  const { signal } = abort
  working.value = true
  commerce.error = ''
  const refreshed = await commerce.refreshCart()
  if (signal.aborted) return
  working.value = false
  stale.value = !refreshed
  if (refreshed) {
    pending.value = undefined
    failure.value = notice.value = ''
  }
}

async function apply(change: Change) {
  if (working.value || stale.value || !commerce.signedIn) return
  const { action, token, skuId, quantity } = change
  const { signal } = abort
  working.value = true
  pending.value = change
  notice.value = failure.value = commerce.error = ''
  try {
    // Every preview binds the owner, SKU, action, quantity and version. Reuse its key on retry.
    await http.post('/cart/saved/' + encodeURIComponent(skuId), { action, token }, {
      signal, headers: { 'Idempotency-Key': token, 'X-Request-Nonce': crypto.randomUUID(), 'X-Request-Time': Date.now() },
    })
    if (signal.aborted) return
    notice.value = {
      SPLIT: `已将 ${quantity} 件商品存入「稍后再买」。`,
      RESTORE: `已将 ${quantity} 件商品放回购物车，请核对勾选状态。`,
      DISCARD: `已从「稍后再买」移除 ${quantity} 件商品。`,
    }[action]
  } catch (e: unknown) {
    if (signal.aborted) return
    const status = isAxiosError(e) ? e.response?.status : undefined
    if (!status || status >= 500) {
      failure.value = '请求结果待确认。重试同一操作不会重复转移商品。'
      working.value = false
      return
    }
    failure.value = status === 409 ? '库存、商品或购物车有变化，请重新核对数量。' : errorText(e)
  }
  pending.value = undefined
  const refreshed = await commerce.refreshCart()
  if (signal.aborted) return
  stale.value = !refreshed
  working.value = false
}
</script>

<template>
  <section class="store-container commerce-page">
    <header class="commerce-heading">
      <div>
        <h1>购物车</h1>
        <p>共 {{ commerce.cartCount }} 件商品。</p>
        <p v-if="!commerce.signedIn">游客购物车已暂存在此浏览器，登录后自动合并。</p>
      </div>
      <RouterLink :to="{ name: 'orders' }" class="demo-btn">查看订单记录</RouterLink>
    </header>

    <p v-if="commerce.error" role="alert">{{ commerce.error }}</p>
    <p v-if="commerce.mergeNotice" role="status">{{ commerce.mergeNotice }}</p>
    <p v-if="notice" role="status">{{ notice }}</p>
    <p v-if="failure" role="alert">{{ failure }}</p>
    <div v-if="!working && (pending || stale)" class="cart-retry">
      <button v-if="pending && !stale" type="button" class="demo-btn" @click="apply(pending)">重试原操作</button>
      <button type="button" class="demo-btn" @click="reload">刷新购物车</button>
    </div>
    <div v-if="groups.length" class="commerce-grid">
      <div class="commerce-stack">
        <section v-for="group in groups" :key="group.shopId" class="commerce-panel cart-group">
          <header><ShopTag :shop-id="group.shopId" /></header>
          <ul>
            <li v-for="{ product, quantity, checked, unavailableReason, shortage } in group.items" :key="product.skuId"
                class="cart-row" :class="{ 'cart-disabled': !product.available }">
              <div class="cart-art"><ProductIllustration :art="product.art" /></div>
              <div class="cart-item">
                <h2>{{ product.name }}</h2>
                <p>{{ product.spec || product.description }}</p>
                <p v-if="!product.available">{{ unavailableReason ?? '暂不可购买' }}</p>
                <label>
                  <input type="checkbox" :checked="checked!==false && product.available" :disabled="blocked || !product.available"
                    @change="commerce.selectLine(product.skuId,($event.target as HTMLInputElement).checked)" /> 选中商品
                </label>
                <button
                  type="button"
                  class="demo-link"
                  :disabled="blocked"
                  :aria-label="`移除 ${product.name}`"
                  @click="commerce.setQuantity(product.skuId, 0)"
                >
                  移除
                </button>
              </div>
              <div class="quantity">
                <button
                  type="button"
                  :aria-label="`减少 ${product.name} 数量`"
                  :disabled="blocked || quantity <= 1"
                  @click="commerce.setQuantity(product.skuId, quantity - 1)"
                >
                  −
                </button>
                <output :aria-label="`${product.name} 数量`">{{ quantity }}</output>
                <button
                  type="button"
                  :aria-label="`增加 ${product.name} 数量`"
                  :disabled="blocked || quantity >= CART_LIMIT || (!product.available && unavailableReason!=='库存不足')"
                  @click="commerce.setQuantity(product.skuId, quantity + 1)"
                >
                  +
                </button>
              </div>
              <strong class="cart-subtotal">{{ priceLabel(product.price * quantity) }}</strong>
              <div v-if="commerce.signedIn && shortage" class="cart-split">
                <span v-if="shortage.keepQuantity">
                  本次可买 <b>{{ shortage.keepQuantity }}</b> 件，余下 <b>{{ shortage.saveQuantity }}</b> 件稍后再买。
                </span>
                <span v-else>暂时无货，全部 <b>{{ shortage.saveQuantity }}</b> 件可移至稍后再买。</span>
                <button type="button" class="demo-btn" :disabled="blocked"
                  @click="apply({ action: 'SPLIT', token: shortage.token, skuId: product.skuId, quantity: shortage.saveQuantity })">
                  {{ shortage.keepQuantity ? '确认拆分' : '全部稍后再买' }}
                </button>
              </div>
            </li>
          </ul>
        </section>
      </div>
      <aside class="commerce-panel commerce-summary">
        <h2>商品合计</h2>
        <strong class="commerce-total">{{ priceLabel(total) }}</strong>
        <RouterLink v-if="commerce.checkedLines.length && !blocked" :to="{ name: 'checkout' }" class="demo-btn demo-btn--primary"
          >去结算</RouterLink
        >
        <p v-else-if="blocked" role="status">{{ working ? '正在更新购物车…' : '请先确认购物车最新状态。' }}</p>
        <p v-else>勾选可售商品后可结算。</p>
        <p>最终金额和可售数量由服务端核算。</p>
      </aside>
    </div>
    <div v-else class="commerce-panel commerce-empty">
      <p>购物车还是空的。</p>
      <RouterLink :to="{ name: 'home', hash: '#catalog' }" class="demo-btn demo-btn--primary"
        >去逛商品</RouterLink
      >
    </div>
    <SavedCartPanel v-if="commerce.signedIn" :key="session.account?.id" :blocked="blocked"
      @apply="apply" @refresh="reload" />
  </section>
</template>

<style scoped lang="less">
.cart-disabled .cart-art { opacity:.5; filter:grayscale(1); }
.cart-retry, .cart-split {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  padding: 10px;
}
.cart-split {
  grid-column: 1 / -1;
  justify-content: space-between;
  background: var(--mall-canvas);
  border-radius: 8px;
  font-size: 14px;
}
.cart-split b { color: var(--mall-accent); }
.cart-group header {
  padding: 12px 16px;
  border-bottom: 1px solid var(--mall-border-muted);
}
.cart-group ul {
  list-style: none;
  padding: 0;
  margin: 0;
}
.cart-row {
  display: grid;
  grid-template-columns: 70px minmax(0, 1fr) 94px minmax(66px, auto);
  align-items: center;
  gap: 12px;
  padding: 13px 16px;
}
.cart-row + .cart-row {
  border-top: 1px solid var(--mall-border-muted);
}
.cart-art {
  display: grid;
  height: 56px;
  place-items: center;
  border-radius: 7px;
  background: var(--mall-canvas);
}
.cart-art svg {
  width: 100%;
  height: 100%;
}
.cart-item h2 {
  margin: 0;
  font-size: 15px;
}
.cart-item p {
  margin: 3px 0;
  color: var(--mall-muted);
  font-size: 13px;
}
.cart-item button {
  font-size: 13px;
}
.quantity {
  display: grid;
  grid-template-columns: 28px 1fr 28px;
  align-items: center;
  height: 29px;
  border: 1px solid var(--mall-border);
  border-radius: 6px;
  text-align: center;
}
.quantity button {
  height: 100%;
  font-size: 16px;
}
.quantity button:not(:disabled):hover {
  background: var(--mall-canvas);
}
.quantity button:disabled {
  cursor: default;
  opacity: 0.35;
}
.quantity output {
  font-size: 13px;
}
.cart-subtotal {
  text-align: right;
}
@media (max-width: 580px) {
  .cart-row {
    grid-template-columns: 48px minmax(0, 1fr) auto;
    gap: 9px;
    padding: 10px;
  }
  .cart-item {
    grid-column: 2 / -1;
  }
  .cart-art {
    height: 46px;
  }
  .quantity {
    grid-column: 2;
    width: min(100%, 94px);
  }
  .cart-subtotal {
    grid-column: 3;
  }
}
</style>
