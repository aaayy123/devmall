<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { errorText, http } from '@/api/http'
import { priceLabel } from '@/data/storefront'
import { useDemoCommerce } from '@/stores/demoCommerce'
import { useDemoSession } from '@/stores/demoSession'
import OrderPager from '@/components/storefront/OrderPager.vue'
const props=defineProps<{mode:'operator'|'support'}>()
const router=useRouter()
const commerce=useDemoCommerce()
const session=useDemoSession()
const isOps=computed(()=>props.mode==='operator')
const current=computed(()=>isOps.value?commerce.operationOrders:commerce.supportOrders)
const tab=ref<'products'|'chat'|'orders'>(isOps.value?'products':'chat')
interface Product {id:string; name:string; priceCents:number; status:number}
interface Thread {id:string;name:string;messages:{id:string;text:string;sender:string}[]}
const products=ref<Product[]>([])
const threads=ref<Thread[]>([])
const active=ref('')
const draft=ref('')
const error=ref('')
const busy=ref(false)
const thread=computed(()=>threads.value.find(t=>t.id===active.value)??threads.value[0])
function setTab(next:'products'|'chat'|'orders'){tab.value=next;void refresh()}
async function refresh(){
  error.value=''
  try{
    if(tab.value==='orders') await commerce.filterOrders(props.mode)
    if(tab.value==='products') products.value=(await http.get<Product[]>('/operations/products')).data
    if(tab.value==='chat') threads.value=(await http.get<Thread[]>('/support/chat')).data
  }catch(e:unknown){error.value=errorText(e)}
}
onMounted(()=>void refresh())
async function act(work:()=>Promise<unknown>){
  if(busy.value)return
  busy.value=true;error.value=''
  try{await work()}catch(e:unknown){error.value=errorText(e)}
  finally{busy.value=false}
}
function shopStatus(row:Product){
  void act(async()=>{await http.patch('/operations/products/'+row.id+'/visibility',{visible:row.status!==1});await refresh()})
}
function ship(id:string){
  void act(async()=>{await http.post('/operations/orders/'+id+'/ship');await refresh()})
}
function reply(){
  const row=thread.value, text=draft.value.trim()
  if(!row||!text)return
  void act(async()=>{threads.value=(await http.post<Thread[]>('/support/chat/'+row.id,{text,requestId:crypto.randomUUID()})).data;draft.value=''})
}
function exit(){
  void act(async()=>{await session.signOut();await router.replace({name:'home'})})
}
</script>

<template>
  <main class="store-container commerce-page">
    <header class="commerce-heading">
      <div><h1>{{ isOps?'自营运营工作台':'平台客服工作台' }}</h1><p>操作范围仅限自营店。</p></div>
      <div class="staff-nav">
        <RouterLink :to="{ name: session.account?.role==='admin' ? 'platform-profile' : isOps ? 'operations-profile' : 'support-profile' }"
          class="demo-btn">个人信息</RouterLink>
        <button class="demo-btn" @click="exit">退出登录</button>
      </div>
    </header>
    <div class="staff-nav">
      <button class="demo-btn" @click="setTab(isOps?'products':'chat')">{{ isOps?'自营商品':'客服会话' }}</button>
      <button class="demo-btn" @click="setTab('orders')">订单查询</button>
      <button class="demo-btn" @click="refresh">刷新</button>
    </div>
    <p v-if="error||commerce.error" role="alert">{{ error||commerce.error }}</p>
    <div v-if="tab==='products'" class="commerce-stack">
      <article v-for="p in products" :key="p.id" class="commerce-panel staff-row">
        <span>{{ p.name }} · {{ priceLabel(p.priceCents/100) }}</span>
        <button class="demo-btn" :disabled="busy" @click="shopStatus(p)">{{ p.status===1?'下架':'上架' }}</button>
      </article>
    </div>
    <div v-if="tab==='orders'" class="commerce-stack">
      <OrderPager :scope="mode" />
      <article v-for="order in current" :key="order.id" class="commerce-panel staff-row">
        <span>订单 {{ order.id }} · {{ order.statusLabel }} · {{ priceLabel(order.total) }}</span>
        <button v-if="isOps&&order.status===20" class="demo-btn" :disabled="busy" @click="ship(order.id)">确认发货</button>
      </article>
      <OrderPager :scope="mode" placement="more" />
    </div>
    <div v-if="tab==='chat'" class="commerce-panel staff-chat">
      <label>会话 <select v-model="active"><option value="">最近会话</option><option v-for="t in threads" :key="t.id" :value="t.id">{{ t.name }}</option></select></label>
      <p v-if="!thread">还没有顾客咨询。</p>
      <div v-else>
        <p v-for="m in thread.messages" :key="m.id">{{ m.sender==='customer'?'顾客':'客服' }}：{{ m.text }}</p>
        <form @submit.prevent="reply"><input v-model="draft" maxlength="500" aria-label="回复内容"/><button class="demo-btn" :disabled="busy||!draft.trim()">发送回复</button></form>
      </div>
    </div>
  </main>
</template>

<style scoped>
.staff-nav{display:flex;gap:8px;margin-bottom:16px}
.staff-row,.staff-chat{padding:14px}
.staff-row{display:flex;justify-content:space-between;align-items:center}
.staff-chat form{display:flex;gap:8px}
</style>
