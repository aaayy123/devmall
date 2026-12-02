<script setup lang="ts">
import { computed } from 'vue'
import { useDemoCommerce, type OrderScope } from '@/stores/demoCommerce'
const props=withDefaults(defineProps<{scope: OrderScope; placement?: 'filter'|'more'}>(),{placement:'filter'})
const commerce=useDemoCommerce()
const page=computed(()=>commerce.pages[props.scope])
const common=[{code:20,label:'待发货'},{code:30,label:'已发货'},{code:40,label:'已送达'},{code:50,label:'已完成'}]
const statuses=computed(()=>props.scope==='merchant'?common:
  [{code:10,label:'待支付'},...common,{code:60,label:'已关闭'},{code:70,label:'退款处理中'},{code:80,label:'已退款'}])
function filter(event: Event){
  const value=(event.target as HTMLSelectElement).value
  void commerce.filterOrders(props.scope,value?Number(value):undefined)
}
</script>

<template>
  <label v-if="placement==='filter'" class="order-filter">
    订单状态
    <select :value="page.status ?? ''" @change="filter">
      <option value="">全部状态</option>
      <option v-for="status in statuses" :key="status.code" :value="status.code">{{ status.label }}</option>
    </select>
  </label>
  <div v-else-if="page.loading || page.next" class="order-more">
    <button v-if="page.next" type="button" class="demo-btn" :disabled="page.loading" @click="commerce.orderPage(scope,true)">
      {{ page.loading ? '正在加载…' : '加载更多订单' }}
    </button>
    <p v-else role="status">正在加载订单…</p>
  </div>
</template>

<style scoped>
.order-filter { display:inline-flex; align-items:center; gap:8px; color:var(--mall-muted); font-size:14px; }
.order-filter select { border:1px solid var(--mall-border); background:var(--mall-surface); color:var(--mall-ink); padding:6px; border-radius:6px; }
.order-more { text-align:center; padding:14px; }
</style>
