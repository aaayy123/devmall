<script setup lang="ts">
import { computed, onMounted } from 'vue'

import ProductIllustration from '@/components/storefront/ProductIllustration.vue'
import ShopTag from '@/components/storefront/ShopTag.vue'
import { priceLabel } from '@/data/storefront'
import { CART_LIMIT, groupByShop, totalPrice, useDemoCommerce } from '@/stores/demoCommerce'

const commerce = useDemoCommerce()
onMounted(() => void commerce.refreshCart())
const groups = computed(() => groupByShop(commerce.cartLines))
const total = computed(() => totalPrice(commerce.checkedLines))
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
    <div v-if="groups.length" class="commerce-grid">
      <div class="commerce-stack">
        <section v-for="group in groups" :key="group.shopId" class="commerce-panel cart-group">
          <header><ShopTag :shop-id="group.shopId" /></header>
          <ul>
            <li v-for="{ product, quantity, checked, unavailableReason } in group.items" :key="product.skuId"
                class="cart-row" :class="{ 'cart-disabled': !product.available }">
              <div class="cart-art"><ProductIllustration :art="product.art" /></div>
              <div class="cart-item">
                <h2>{{ product.name }}</h2>
                <p>{{ product.description }}</p>
                <p v-if="!product.available">{{ unavailableReason ?? '暂不可购买' }}</p>
                <label>
                  <input type="checkbox" :checked="checked!==false && product.available" :disabled="!product.available"
                    @change="commerce.selectLine(product.skuId,($event.target as HTMLInputElement).checked)" /> 选中商品
                </label>
                <button
                  type="button"
                  class="demo-link"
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
                  :disabled="quantity <= 1"
                  @click="commerce.setQuantity(product.skuId, quantity - 1)"
                >
                  −
                </button>
                <output :aria-label="`${product.name} 数量`">{{ quantity }}</output>
                <button
                  type="button"
                  :aria-label="`增加 ${product.name} 数量`"
                  :disabled="quantity >= CART_LIMIT || (!product.available && unavailableReason!=='库存不足')"
                  @click="commerce.setQuantity(product.skuId, quantity + 1)"
                >
                  +
                </button>
              </div>
              <strong class="cart-subtotal">{{ priceLabel(product.price * quantity) }}</strong>
            </li>
          </ul>
        </section>
      </div>
      <aside class="commerce-panel commerce-summary">
        <h2>商品合计</h2>
        <strong class="commerce-total">{{ priceLabel(total) }}</strong>
        <RouterLink v-if="commerce.checkedLines.length" :to="{ name: 'checkout' }" class="demo-btn demo-btn--primary"
          >去结算</RouterLink
        >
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
  </section>
</template>

<style scoped lang="less">
.cart-disabled .cart-art { opacity:.5; filter:grayscale(1); }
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
