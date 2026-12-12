<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { errorText, http } from '@/api/http'
import { priceLabel, productView, type DemoProduct } from '@/data/storefront'
import ProductActions from '@/components/storefront/ProductActions.vue'
import ProductIllustration from '@/components/storefront/ProductIllustration.vue'
import ShopTag from '@/components/storefront/ShopTag.vue'
const route=useRoute()
const rows=ref<DemoProduct[]>([])
const sku=ref('')
const selected=computed(()=>rows.value.find((p)=>p.skuId===sku.value))
const error=ref('')
const loading=ref(false)
watch([()=>route.params.id,()=>route.query.sku],async([id,requested],_old,cleanup)=>{
  let current=true
  cleanup(()=>{current=false})
  rows.value=[];error.value='';loading.value=true
  try{const res=await http.get<Parameters<typeof productView>[0][]>('/catalog/products/'+encodeURIComponent(String(id)))
    if(current){
      rows.value=res.data.map(productView)
      sku.value=typeof requested==='string'? requested : rows.value[0]?.skuId??''
      if(!selected.value) error.value='该规格已不可用，请返回商品列表重新选择。'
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
        <label>规格 <select v-model="sku"><option v-for="p in rows" :key="p.skuId" :value="p.skuId">{{ p.spec }}{{ p.available ? '' : '（缺货）' }}</option></select></label>
        <h2>{{ priceLabel(selected.price) }}</h2><ProductActions :product="selected"/>
      </div>
    </article>
  </section>
</template>

<style scoped>
.product-view{display:grid;grid-template-columns:minmax(260px,1fr) minmax(280px,1fr);align-items:center;gap:30px;padding:20px}
.product-visual img,.product-visual svg{display:block;width:100%;border-radius:12px}
</style>
