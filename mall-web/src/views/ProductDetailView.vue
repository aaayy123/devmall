<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { errorText, http } from '@/api/http'
import { priceLabel, productView, type DemoProduct } from '@/data/storefront'
import ProductActions from '@/components/storefront/ProductActions.vue'
import ProductIllustration from '@/components/storefront/ProductIllustration.vue'
import ShopTag from '@/components/storefront/ShopTag.vue'
import CompareDrawer from '@/components/storefront/CompareDrawer.vue'
import ProductReviews from '@/components/storefront/ProductReviews.vue'
import RecentViews from '@/components/storefront/RecentViews.vue'
import CompareToggle from '@/components/storefront/CompareToggle.vue'
import StockArrivalSubscription from '@/components/storefront/StockArrivalSubscription.vue'
const route=useRoute()
const router=useRouter()
const refresh=ref(0)
const rows=ref<DemoProduct[]>([])
const sku=ref('')
const selected=computed(()=>rows.value.find((p)=>p.skuId===sku.value))
const error=ref('')
const loading=ref(false)
function choose(value: unknown) {
  sku.value=typeof value === 'string' ? value : rows.value[0]?.skuId ?? ''
  error.value=selected.value ? '' : '该规格已不可用，请返回商品列表重新选择。'
}
function changeSku(){
  void router.replace({ query: { ...route.query, sku: sku.value } })
}
watch([()=>route.params.id,()=>route.query.sku,refresh],async([id,requested,version],old,cleanup)=>{
  if(old[0]===id && old[2]===version && rows.value.length){
    choose(requested)
    return
  }
  let current=true
  cleanup(()=>{current=false})
  rows.value=[];error.value='';loading.value=true
  try{const res=await http.get<Parameters<typeof productView>[0][]>('/catalog/products/'+encodeURIComponent(String(id)))
    if(current){
      rows.value=res.data.map(productView)
      choose(requested)
    }
  }catch(e:unknown){if(current)error.value=errorText(e)}
  finally{if(current)loading.value=false}
},{immediate:true})
</script>

<template>
  <section class="store-container commerce-page">
    <header class="commerce-heading"><div><h1>{{ selected?.name ?? '商品详情' }}</h1><p>查看规格、价格及可售状态。</p></div><RouterLink :to="{name:'home',hash:'#catalog'}" class="demo-btn">继续购物</RouterLink></header>
    <p v-if="loading" role="status">正在读取商品…</p><p v-else-if="error" role="alert">{{ error }}</p>
    <article v-else-if="selected" class="commerce-panel product-view">
      <div class="product-visual"><img v-if="selected.imagePath?.startsWith('/demo/')" :src="selected.imagePath" :alt="selected.name"/><ProductIllustration v-else :art="selected.art"/></div>
      <div>
        <ShopTag :shop-id="selected.shopId"/><p>{{ selected.description }}</p>
        <label>规格 <select v-model="sku" @change="changeSku"><option v-for="p in rows" :key="p.skuId" :value="p.skuId">{{ p.spec }}{{ p.available ? '' : '（缺货）' }}</option></select></label>
        <h2>{{ priceLabel(selected.price) }}</h2><ProductActions :product="selected"/>
        <CompareToggle :product="selected" />
        <StockArrivalSubscription :product-id="selected.id" :sku-id="selected.skuId"
          :available="selected.available" @available="refresh++" />
      </div>
    </article>
    <ProductReviews v-if="selected" :product-id="selected.id" :sku-id="selected.skuId" :spec="selected.spec" />
    <RecentViews :product="selected" />
    <CompareDrawer />
  </section>
</template>

<style scoped>
.product-view{display:grid;grid-template-columns:minmax(260px,1fr) minmax(280px,1fr);align-items:center;gap:30px;padding:20px}
.product-visual img,.product-visual svg{display:block;width:100%;border-radius:12px}
.product-view > div { min-width: 0; overflow-wrap: anywhere; }
.product-view select { max-width: 100%; }
@media (max-width: 680px) {
  .product-view { grid-template-columns:minmax(0,1fr); padding:14px; gap:15px; }
  .product-visual { max-width: 320px; margin: auto; }
}
</style>
