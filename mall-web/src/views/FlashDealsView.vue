<script setup lang="ts">
import { onMounted, ref } from 'vue'
import dayjs from 'dayjs'
import { errorText, http } from '@/api/http'
import { findProduct, priceLabel } from '@/data/storefront'
interface Deal {id:string;productId:string;title:string;startsAt:number;endsAt:number;priceCents:number;available:number;ready:boolean}
const rows=ref<Deal[]>([])
const error=ref('')
onMounted(async()=>{try{rows.value=(await http.get<Deal[]>('/flash-sales')).data}catch(e:unknown){error.value=errorText(e)}})
</script>

<template>
  <section class="store-container commerce-page">
    <header class="commerce-heading"><div><h1>秒杀场次</h1><p>活动预览。当前运行版只展示场次，不接受秒杀下单。</p></div></header>
    <p v-if="error" role="alert">{{ error }}</p>
    <div v-if="rows.length" class="commerce-stack">
      <article v-for="deal in rows" :key="deal.id" class="commerce-panel deal-row">
        <div><h2>{{ deal.title }} · {{ findProduct(deal.productId)?.name }}</h2><p>{{ dayjs(deal.startsAt).format('MM-DD HH:mm') }} — {{ dayjs(deal.endsAt).format('MM-DD HH:mm') }}</p></div>
        <strong>{{ priceLabel(deal.priceCents/100) }}</strong>
      </article>
    </div>
    <p v-else class="commerce-panel commerce-empty">暂无可展示的活动。</p>
  </section>
</template>

<style scoped>.deal-row{padding:16px;display:flex;justify-content:space-between;align-items:center}</style>
