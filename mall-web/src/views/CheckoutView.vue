<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import dayjs from 'dayjs'
import { errorText, http } from '@/api/http'
import ShopTag from '@/components/storefront/ShopTag.vue'
import CopyValueButton from '@/components/storefront/CopyValueButton.vue'
import OrderAfterSalePanel from '@/components/storefront/OrderAfterSalePanel.vue'
import OrderReviewPanel from '@/components/storefront/OrderReviewPanel.vue'
import { afterSaleEligible } from '@/data/afterSales'
import { findProduct, lookupProduct, priceLabel, type DemoProduct, sandboxPayments, shopName } from '@/data/storefront'
import { groupByShop, orderLabel, useDemoCommerce, type Address, type ProductLine } from '@/stores/demoCommerce'
import { useDemoSession } from '@/stores/demoSession'

const route=useRoute()
const router=useRouter()
const commerce=useDemoCommerce()
const session=useDemoSession()
const detail=computed(()=>route.name==='order-detail')
const orderId=computed(()=>typeof route.params.receiptId==='string'?route.params.receiptId:'')
const linkedCase = computed(() => {
  const id = route.query.afterSale
  return typeof id === 'string' && /^[1-9][0-9]{0,18}$/.test(id) ? id : undefined
})
const linkedStep = computed(() => {
  const step = route.query.step
  return step === 'APPROVED' || step === 'REJECTED' || step === 'COMPLETED' ? step : undefined
})
const order=computed(()=>commerce.orderDetail(orderId.value))
const alternate=ref<DemoProduct>()
watch([()=>route.query.product,()=>route.query.sku],async([p,s],_,cleanup)=>{
  let current=true
  cleanup(()=>{current=false})
  alternate.value=undefined
  if(typeof p!=='string' || (findProduct(p) && (s==null || findProduct(p)?.skuId===s)))return
  try {
    const match=await lookupProduct(p,typeof s==='string'?s:undefined)
    if(current&&match)alternate.value=match
  }catch(e:unknown){if(current)commerce.error=errorText(e)}
},{immediate:true})
const directProduct=computed(()=>alternate.value??(route.query.sku==null||findProduct(route.query.product)?.skuId===route.query.sku?findProduct(route.query.product):undefined))
const lines=computed<ProductLine[]>(()=>route.query.product===undefined
  ?commerce.checkedLines
  :directProduct.value?.available?[{product:directProduct.value,quantity:1}]:[])
const groups=computed(()=>groupByShop(lines.value))
const selectedShop=ref('')
const group=computed(()=>groups.value.find((g)=>g.shopId===selectedShop.value) ?? groups.value[0])
const addressId=ref('')
const creatingAddress=ref(false)
const addressDraft=reactive({recipient:'',phone:'',address:''})
const submitting=ref(false)
const loading=ref(false)
const history=ref<{address:Address|null; timeline:{status:number;time:number}[];
  shipment?:{carrier:string; trackingNumber:string; shippedAt:number}|null}>()
watch(orderId, async (id)=>{
  if(!id)return
  loading.value=true
  await commerce.loadOrder(id)
  loading.value=false
},{immediate:true})
watch([orderId,()=>order.value?.status],async([id],_old,cleanup)=>{
  let current=true
  cleanup(()=>{current=false})
  history.value=undefined
  if(!id) return
  try{
    const res=await http.get<NonNullable<typeof history.value>>('/orders/'+id+'/history')
    if(current) history.value=res.data
  }catch{ /* order load already reports authorization or connectivity failure */ }
},{immediate:true})
watch(()=>commerce.addresses, (rows)=>{ if(!rows.some((a)=>a.id===addressId.value))
  addressId.value=(rows.find(a=>a.isDefault)??rows[0])?.id??'' },{immediate:true})
onMounted(()=>{ if(!detail.value) void commerce.refreshAddresses() })
async function saveAddress() {
  if(submitting.value)return
  submitting.value=true
  try{
    const saved=await commerce.addAddress(addressDraft)
    if(saved){addressId.value=saved;creatingAddress.value=false;Object.assign(addressDraft,{recipient:'',phone:'',address:''})}
  }finally{submitting.value=false}
}
async function confirmOrder() {
  if(!group.value || !addressId.value || submitting.value)return
  const keyName='devmall:checkout:'+session.account?.id+':'+addressId.value+':'+group.value.items
    .map((l)=>l.product.skuId+':'+l.quantity+':'+(l.cartVersion??'')).sort().join(',')+':'+String(!directProduct.value)
  const key=sessionStorage.getItem(keyName)??crypto.randomUUID()
  sessionStorage.setItem(keyName,key)
  submitting.value=true
  try{
    const result=await commerce.placeOrder(group.value.items,addressId.value,!directProduct.value,key)
    if(result){sessionStorage.removeItem(keyName);await router.replace({name:'order-detail',params:{receiptId:result.id}})}
  }finally{submitting.value=false}
}
async function change(action:'pay'|'cancel'|'receive') {
  if(!order.value || submitting.value)return
  submitting.value=true
  try{await commerce.orderAction(order.value.id,action)}finally{submitting.value=false}
}
async function simulateFailure(){
  if(!order.value||submitting.value) return
  submitting.value=true
  try{await http.post('/orders/'+order.value.id+'/pay?outcome=failure')}
  catch(e:unknown){commerce.error=errorText(e)}
  finally{submitting.value=false}
}
</script>

<template>
  <section class="store-container commerce-page">
    <header class="commerce-heading">
      <div><h1>{{ detail?'订单详情':'确认订单' }}</h1><p>{{ detail?'查看订单状态与商品快照。':'按店铺结算，价格以服务端生成订单为准。' }}</p></div>
      <RouterLink :to="{name:detail?'orders':'cart'}" class="demo-btn">{{ detail?'查看订单记录':'返回购物车' }}</RouterLink>
    </header>
    <p v-if="commerce.error" class="checkout-error" role="alert">{{ commerce.error }}</p>
    <div v-if="detail && order" class="commerce-grid">
      <div class="commerce-stack">
        <section class="commerce-panel order-group">
          <header>
            <ShopTag :shop-id="order.shopId"/>
            <span class="copyable-order-number">
              <span>订单号 {{ order.id }}</span>
              <CopyValueButton :value="order.id" label="复制订单号" />
            </span>
          </header>
          <ul><li v-for="item in order.items" :key="item.skuId"><span>{{ item.name }} · {{ item.spec }} × {{ item.quantity }}</span><strong>{{ priceLabel(item.price * item.quantity) }}</strong></li></ul>
        </section>
        <section v-if="history" class="commerce-panel address-panel">
          <h2>收货地址快照</h2>
          <p v-if="history.address">{{ history.address.recipient }} · {{ history.address.phone }} · {{ history.address.address }}</p>
          <p v-else>没有可展示的地址快照。</p>
          <template v-if="history.shipment">
            <h2>物流信息</h2>
            <p class="copyable-order-number">
              <span>{{ history.shipment.carrier }} · 运单号 {{ history.shipment.trackingNumber }}</span>
              <CopyValueButton :value="history.shipment.trackingNumber" label="复制运单号" />
            </p>
            <p>发货时间 {{ dayjs(history.shipment.shippedAt).format('YYYY-MM-DD HH:mm') }}</p>
          </template>
          <h2>状态时间线</h2>
          <ol><li v-for="step in history.timeline" :key="step.status+':'+step.time">{{ orderLabel(step.status,1) }} · {{ dayjs(step.time).format('YYYY-MM-DD HH:mm:ss') }}</li></ol>
        </section>
        <OrderAfterSalePanel v-if="afterSaleEligible(order.status)" :key="order.id + ':' + (linkedCase ?? '')"
          :order-id="order.id" :linked-case="linkedCase" :linked-step="linkedStep" />
        <OrderReviewPanel v-if="order.status === 50 && order.phase === 4" :key="session.account?.id + ':' + order.id"
          :order-id="order.id" :items="order.items" />
      </div>
      <aside class="commerce-panel commerce-summary">
        <h2>{{ order.statusLabel }}</h2><strong class="commerce-total">{{ priceLabel(order.total) }}</strong>
        <p v-if="order.failure==='ORDER_EXPIRED'">订单已超过支付期限，系统将释放剩余库存预留。</p>
        <p v-else-if="order.failure==='INSUFFICIENT_STOCK'">库存不足，本单未扣款。</p>
        <p v-if="order.phase===1">支付截止：{{ dayjs(order.expiresAt).format('YYYY-MM-DD HH:mm') }}</p>
        <button v-if="order.phase===1 && sandboxPayments" type="button" class="demo-btn demo-btn--primary" :disabled="submitting" @click="change('pay')">沙箱支付（不扣款）</button>
        <button v-if="order.phase===1 && sandboxPayments" type="button" class="demo-btn" :disabled="submitting" @click="simulateFailure">模拟支付失败</button>
        <p v-if="order.phase===1 && !sandboxPayments">当前环境未启用在线支付。</p>
        <button v-if="order.phase===0 || order.phase===1" type="button" class="demo-btn" :disabled="submitting" @click="change('cancel')">取消订单</button>
        <button v-if="order.status===30" type="button" class="demo-btn demo-btn--primary" :disabled="submitting" @click="change('receive')">确认收货</button>
        <button v-if="[0,2,3].includes(order.phase)" type="button" class="demo-btn" @click="commerce.loadOrder(order.id)">刷新状态</button>
      </aside>
    </div>
    <div v-else-if="!detail && group" class="commerce-grid">
      <div class="commerce-stack">
        <section class="commerce-panel order-group">
          <header><ShopTag :shop-id="group.shopId"/></header>
          <ul><li v-for="{product,quantity} in group.items" :key="product.skuId"><span>{{ product.name }} · {{ product.spec }} × {{ quantity }}</span><strong>{{ priceLabel(product.price * quantity) }}</strong></li></ul>
        </section>
        <section class="commerce-panel address-panel">
          <h2>收货地址</h2>
          <RouterLink :to="{name:'customer-addresses'}" class="demo-link">管理地址</RouterLink>
          <label v-if="commerce.addresses.length">选择地址
            <select v-model="addressId"><option v-for="a in commerce.addresses" :key="a.id" :value="a.id">{{ a.recipient }} {{ a.phone }} {{ a.address }}</option></select>
          </label>
          <p v-else>尚未添加地址。</p>
          <button type="button" class="demo-btn" @click="creatingAddress=!creatingAddress">{{ creatingAddress?'收起':'添加地址' }}</button>
          <form v-if="creatingAddress" class="address-form" @submit.prevent="saveAddress">
            <label>收件人 <input v-model="addressDraft.recipient" required maxlength="60" autocomplete="name"/></label>
            <label>电话 <input v-model="addressDraft.phone" required maxlength="18" autocomplete="tel"/></label>
            <label>详细地址 <input v-model="addressDraft.address" required maxlength="200" autocomplete="street-address"/></label>
            <button type="submit" class="demo-btn" :disabled="submitting">保存地址</button>
          </form>
        </section>
      </div>
      <aside class="commerce-panel commerce-summary">
        <button v-if="!directProduct && commerce.error" type="button" class="demo-btn" @click="commerce.refreshCart()">刷新购物车</button>
        <label v-if="groups.length>1">选择本次下单店铺
          <select v-model="selectedShop" aria-label="选择本次下单店铺"><option value="">默认：{{ shopName(groups[0]?.shopId??'') }}</option><option v-for="g in groups" :key="g.shopId" :value="g.shopId">{{ shopName(g.shopId) }}</option></select>
        </label>
        <h2>商品合计</h2><strong class="commerce-total">{{ priceLabel(group.total) }}</strong>
        <button type="button" class="demo-btn demo-btn--primary" :disabled="submitting || !addressId" @click="confirmOrder">提交订单</button>
      </aside>
    </div>
    <div v-else class="commerce-panel commerce-empty"><p>{{ loading?'正在读取订单…':detail?'没有找到该订单。':'没有可下单商品。' }}</p></div>
  </section>
</template>

<style scoped lang="less">
.order-group header,.order-group li { display:flex; justify-content:space-between; gap:12px; padding:14px 16px; border-bottom:1px solid var(--mall-border-muted); }
.order-group ul { list-style:none; margin:0; padding:0; }
.copyable-order-number { display:flex; align-items:center; flex-wrap:wrap; gap:8px; overflow-wrap:anywhere; }
.checkout-error { color: var(--mall-danger, #d1242f); padding:10px 0; }
.address-panel { padding:16px; }
.address-form { margin-top:12px; display:grid; gap:10px; max-width:420px; }
.address-form label, .address-panel select, aside select { display:block; }
.address-form input, select { border:1px solid var(--mall-border-muted); background:var(--mall-surface); color:inherit; padding:7px; border-radius:6px; max-width:100%; }
</style>
