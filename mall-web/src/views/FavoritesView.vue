<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import axios from 'axios'
import { errorText } from '@/api/http'
import ProductActions from '@/components/storefront/ProductActions.vue'
import ShopTag from '@/components/storefront/ShopTag.vue'
import { findProduct, lookupProduct, priceLabel } from '@/data/storefront'
import { useDemoCommerce } from '@/stores/demoCommerce'
const commerce=useDemoCommerce()
const entries=computed(()=>commerce.favorites.map((id)=>({id,product:findProduct(id)})))
const loading=ref(false)
const lookupError=ref('')
watch(()=>[...commerce.favorites],async(ids,_old,cleanup)=>{
  let current=true
  cleanup(()=>{current=false})
  lookupError.value=''
  const pending=ids.filter((id)=>!findProduct(id))
  loading.value=pending.length>0
  for(let i=0;i<pending.length && current;i+=6) {
    await Promise.all(pending.slice(i,i+6).map(async(id)=>{
      try{await lookupProduct(id)}catch(e:unknown){
        if(current && !(axios.isAxiosError(e)&&e.response?.status===404))lookupError.value=errorText(e)
      }
    }))
  }
  if(current)loading.value=false
},{immediate:true})
</script>

<template>
  <section class="store-container commerce-page">
    <header class="commerce-heading"><div><h1>我的收藏</h1><p>收录你喜欢的商品。</p></div></header>
    <p v-if="commerce.error" role="alert">{{ commerce.error }}</p>
    <p v-if="lookupError" role="alert">{{ lookupError }}</p>
    <div v-if="entries.length" class="commerce-stack">
      <article v-for="{id,product} in entries" :key="id" class="commerce-panel favorite-card">
        <template v-if="product">
          <ShopTag :shop-id="product.shopId"/>
          <h2><RouterLink :to="{name:'product-detail',params:{id}}">{{ product.name }}</RouterLink></h2>
          <p>{{ product.description }} · {{ priceLabel(product.price) }}</p>
          <ProductActions :product="product"/>
        </template>
        <template v-else>
          <p>{{ loading ? '查询商品中…' : lookupError ? '暂未取得商品信息。' : '此商品已不可售。' }}</p>
          <button class="demo-btn" @click="commerce.toggleFavorite(id)">取消收藏</button>
        </template>
      </article>
    </div>
    <p v-else class="commerce-panel commerce-empty">暂时没有收藏。</p>
  </section>
</template>

<style scoped>.favorite-card{padding:16px}</style>
