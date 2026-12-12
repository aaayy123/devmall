<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { isAxiosError } from 'axios'
import { ElButton, ElDialog, ElForm, ElFormItem, ElInput, ElInputNumber, ElOption, ElPagination, ElPopconfirm, ElSelect, ElTag } from 'element-plus'
import 'element-plus/es/components/button/style/css'
import 'element-plus/es/components/dialog/style/css'
import 'element-plus/es/components/form/style/css'
import 'element-plus/es/components/form-item/style/css'
import 'element-plus/es/components/input/style/css'
import 'element-plus/es/components/input-number/style/css'
import 'element-plus/es/components/option/style/css'
import 'element-plus/es/components/pagination/style/css'
import 'element-plus/es/components/popconfirm/style/css'
import 'element-plus/es/components/select/style/css'
import 'element-plus/es/components/tag/style/css'
import { errorText, http } from '@/api/http'
import { priceLabel } from '@/data/storefront'
import { orderLabel, useDemoCommerce, type OrderResponse } from '@/stores/demoCommerce'
import { useDemoSession } from '@/stores/demoSession'
import OrderPager from '@/components/storefront/OrderPager.vue'
import OrderPicking from '@/components/storefront/OrderPicking.vue'
import OrderReviewQueue from '@/components/storefront/OrderReviewQueue.vue'
import GuideStudio from '@/components/storefront/GuideStudio.vue'
import SupportSuggestion from '@/components/storefront/SupportSuggestion.vue'
import DraftInventoryDialog from '@/components/storefront/DraftInventoryDialog.vue'
import CatalogEditDialog from '@/components/storefront/CatalogEditDialog.vue'
import CatalogTaxonomyDialog from '@/components/storefront/CatalogTaxonomyDialog.vue'
import StockRestockDialog from '@/components/storefront/StockRestockDialog.vue'
import LowStockList from '@/components/storefront/LowStockList.vue'
import OrderShipmentDialog from '@/components/storefront/OrderShipmentDialog.vue'
import AfterSaleQueue from '@/components/storefront/AfterSaleQueue.vue'
import { afterSaleEligible } from '@/data/afterSales'
const props=defineProps<{mode:'operator'|'support'}>()
const router=useRouter()
const commerce=useDemoCommerce()
const session=useDemoSession()
const isOps=computed(()=>props.mode==='operator')
const picking=ref<InstanceType<typeof OrderPicking>>()
type StaffTab = 'products'|'low-stock'|'chat'|'orders'|'after-sales'|'reviews'|'guides'
const tab=ref<StaffTab>(isOps.value?'products':'chat')
const reviewRefresh=ref(0)
const guideRefresh=ref(0)
const lowStockRefresh=ref(0)
const afterSaleOrder=ref('')
const afterSaleVersion=ref(0)
const afterSaleRefresh=ref(0)
const orderNumber=ref('')
const selectedOrderId=ref('')
const foundOrder=ref<{id:string; status:number; statusLabel:string; total:number}>()
const orderSearchError=ref('')
const searchingOrder=ref(false)
let orderSearchRequest=0
const current=computed(()=>selectedOrderId.value?(foundOrder.value?[foundOrder.value]:[])
  :isOps.value?commerce.operationOrders:commerce.supportOrders)
interface Product {id:string; name:string; priceCents:number; status:number}
interface ProductPage {list:Product[];total:number;page:number;size:number}
interface TaxonomyFilter {kind:'category'|'brand'; id:string; name:string}
interface Category {id:string; parentId:string|null; label:string}
interface Brand {id:string; name:string}
interface ProductDraft {categoryId:string;brandId:string;name:string;summary:string;spec:string;saleCents:number|undefined;listCents:number|undefined}
interface Thread {id:string;name:string;messages:{id:string;text:string;sender:string}[]}
const products=ref<Product[]>([])
const productStatus=ref<'all'|0|1|2>('all')
const productQuery=ref('')
const taxonomyFilter=ref<TaxonomyFilter>()
const appliedProductQuery=ref('')
const productPage=ref(1)
const productTotal=ref(0)
const loadingProducts=ref(false)
const loadedProducts=ref(false)
const productPageSize=24
const accessibleProductTotal=computed(()=>Math.min(productTotal.value,(Math.floor(5000/productPageSize)+1)*productPageSize))
let productFetch=0
const threads=ref<Thread[]>([])
const active=ref('')
const draft=ref('')
const error=ref('')
const busy=ref(false)
const catalogLoading=ref(false)
const fetchingDraft=ref(false)
const draftOpen=ref(false)
const taxonomyOpen=ref(false)
const inventoryProduct=ref<Product|null>(null)
const editingProduct=ref<Product|null>(null)
const restockingProduct=ref<Product|null>(null)
const shipmentOrder=ref<{ id:string; mode:'ship'|'view' }>()
const publishKeys=ref<Record<string,string>>({})
const draftError=ref('')
const draftNotice=ref('')
const categories=ref<Category[]>([])
const brands=ref<Brand[]>([])
const initialDraft=():ProductDraft=>({categoryId:'',brandId:'',name:'',summary:'',spec:'',saleCents:undefined,listCents:undefined})
const productDraft=ref(initialDraft())
const draftAttempt=ref<{key:string;body:Omit<ProductDraft,'brandId'>&{brandId:string|null}}|null>(null)
const parentNames=computed(()=>new Map(categories.value.filter(c=>!c.parentId).map(c=>[c.id,c.label])))
const leafCategories=computed(()=>categories.value.filter(c=>c.parentId&&parentNames.value.has(c.parentId)))
const thread=computed(()=>threads.value.find(t=>t.id===active.value)??threads.value[0])
const lastMessage=computed(()=>thread.value?.messages.at(-1))
watch([()=>thread.value?.id,()=>session.account?.id],()=>{draft.value=''})
function setTab(next: StaffTab){tab.value=next;void refresh()}
function showAfterSales(orderId=''){
  afterSaleOrder.value=orderId
  afterSaleVersion.value++
  tab.value='after-sales'
  error.value=''
}
async function lookupOrder(id:string){
  const request=++orderSearchRequest
  searchingOrder.value=true
  foundOrder.value=undefined
  orderSearchError.value=''
  try {
    const prefix=isOps.value?'/operations/orders/':'/support/orders/'
    const {data}=await http.get<OrderResponse>(prefix+encodeURIComponent(id))
    if(request===orderSearchRequest) foundOrder.value={id:data.id,status:data.status,
      statusLabel:orderLabel(data.status,data.phase),total:data.totalCents/100}
  }catch(e:unknown){
    if(request===orderSearchRequest) orderSearchError.value=errorText(e)
  }finally{
    if(request===orderSearchRequest) searchingOrder.value=false
  }
}
function submitOrderSearch(){
  const id=orderNumber.value.trim()
  if(!/^[1-9][0-9]{0,18}$/.test(id)){
    orderSearchError.value='请输入完整订单号。'
    return
  }
  selectedOrderId.value=id
  void lookupOrder(id)
}
function resetOrderSearch(){
  orderSearchRequest++
  orderNumber.value=''
  selectedOrderId.value=''
  foundOrder.value=undefined
  orderSearchError.value=''
  searchingOrder.value=false
}
watch(()=>session.account?.id,resetOrderSearch)
async function refresh(){
  error.value=''
  try{
    if(tab.value==='after-sales')afterSaleRefresh.value++
    if(tab.value==='low-stock')lowStockRefresh.value++
    if(tab.value==='reviews')reviewRefresh.value++
    if(tab.value==='guides')guideRefresh.value++
    if(tab.value==='orders'){
      if(selectedOrderId.value) await lookupOrder(selectedOrderId.value)
      else await commerce.filterOrders(props.mode)
    }
    if(tab.value==='products') {
      const request=++productFetch, status=productStatus.value
      loadingProducts.value=true
      try{
        const {data}=await http.get<ProductPage>('/operations/products/page',{params:{
          status:status==='all'?undefined:status,keyword:appliedProductQuery.value||undefined,page:productPage.value,size:productPageSize,
          categoryId:taxonomyFilter.value?.kind==='category'?taxonomyFilter.value.id:undefined,
          brandId:taxonomyFilter.value?.kind==='brand'?taxonomyFilter.value.id:undefined,
        }})
        if(request===productFetch && tab.value==='products'){
          products.value=data.list;productTotal.value=data.total;productPage.value=data.page;loadedProducts.value=true
        }
      }catch(e:unknown){if(request===productFetch && tab.value==='products')throw e}
      finally{if(request===productFetch)loadingProducts.value=false}
    }
    if(tab.value==='chat') threads.value=(await http.get<Thread[]>('/support/chat')).data
  }catch(e:unknown){error.value=errorText(e)}
}
function applyProductFilters(){
  appliedProductQuery.value=productQuery.value.trim();productPage.value=1;void refresh()
}
function filterByTaxonomy(filter?:TaxonomyFilter){
  taxonomyOpen.value=false
  taxonomyFilter.value=filter
  if(filter){productStatus.value='all';productQuery.value=''}
  products.value=[];productTotal.value=0;loadedProducts.value=false
  applyProductFilters()
}
function goToProductPage(page:number){
  if(page===productPage.value)return
  productPage.value=page;void refresh()
}
function showRecentProduct(status:0|1){
  taxonomyFilter.value=undefined
  productStatus.value=status;productQuery.value='';appliedProductQuery.value='';productPage.value=1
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
function productSaved(name:string){
  editingProduct.value=null
  draftNotice.value=`「${name}」已保存。`
  void refresh()
}
function publishDraft(row:Product){
  void act(async()=>{
    const key=publishKeys.value[row.id]??crypto.randomUUID()
    publishKeys.value[row.id]=key
    try{
      await http.post('/operations/products/'+encodeURIComponent(row.id)+'/publish',undefined,{headers:{
        'Idempotency-Key':key,'X-Request-Nonce':crypto.randomUUID(),'X-Request-Time':Date.now(),
      }})
      delete publishKeys.value[row.id]
      draftNotice.value=`「${row.name}」首次发布已确认。`
      showRecentProduct(1)
      await refresh()
    }catch(e:unknown){
      const status=isAxiosError(e)?e.response?.status:undefined
      if(status===400||status===403||status===404||status===409)delete publishKeys.value[row.id]
      throw e
    }
  })
}
async function openProductDraft(){
  draftOpen.value=true
  if(catalogLoading.value || draftAttempt.value)return
  catalogLoading.value=true
  draftError.value=''
  try{
    const {data}=await http.get<{categories:Category[];brands:Brand[]}>('/operations/taxonomy/options')
    categories.value=data.categories
    brands.value=data.brands
    if(!leafCategories.value.some(c=>c.id===productDraft.value.categoryId))productDraft.value.categoryId=''
    if(!brands.value.some(b=>b.id===productDraft.value.brandId))productDraft.value.brandId=''
  }catch(e:unknown){categories.value=[];brands.value=[];draftError.value=errorText(e)}
  finally{catalogLoading.value=false}
}
async function saveProductDraft(){
  if(fetchingDraft.value)return
  draftError.value=''
  if(!draftAttempt.value){
    const {name,spec,categoryId,brandId,summary,saleCents,listCents}=productDraft.value
    if(!name.trim()||!spec.trim()||!categoryId||saleCents===undefined||listCents===undefined
      ||!Number.isSafeInteger(saleCents)||!Number.isSafeInteger(listCents)||saleCents<1||listCents<saleCents||listCents>100_000_000){
      draftError.value='请填齐商品和规格，售价至少 1 分，划线价不低于售价。'
      return
    }
    draftAttempt.value={key:crypto.randomUUID(),body:{name,spec,categoryId,brandId:brandId||null,summary,saleCents,listCents}}
  }
  const {key,body}=draftAttempt.value
  fetchingDraft.value=true
  try{
    const {data}=await http.post<{productId:string;skuId:string}>('/operations/products/drafts',body,{headers:{
      'Idempotency-Key':key,'X-Request-Nonce':crypto.randomUUID(),'X-Request-Time':Date.now(),
    }})
    draftAttempt.value=null;productDraft.value=initialDraft();draftOpen.value=false
    draftNotice.value=`草稿 ${data.productId} 已保存，尚未上架。`
    showRecentProduct(0)
    await refresh()
  }catch(e:unknown){
    const status=isAxiosError(e)?e.response?.status:undefined
    if(status===400||status===403||status===409)draftAttempt.value=null
    draftError.value=errorText(e)+(draftAttempt.value?' 重试会使用原请求，不会重复创建。':'')
  }finally{fetchingDraft.value=false}
}
function shipmentSaved(){
  shipmentOrder.value=undefined
  void refresh()
}
function reply(){
  const row=thread.value, text=draft.value.trim()
  if(!row||!text)return
  void act(async()=>{
    const {data}=await http.post<Thread[]>('/support/chat/'+row.id,{text,requestId:crypto.randomUUID()})
    if(thread.value?.id===row.id && draft.value.trim()===text)draft.value=''
    threads.value=data
  })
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
      <button class="demo-btn" :aria-pressed="tab==='products'||tab==='chat'" @click="setTab(isOps?'products':'chat')">{{ isOps?'自营商品':'客服会话' }}</button>
      <button v-if="isOps" class="demo-btn" :aria-pressed="tab==='low-stock'" @click="setTab('low-stock')">低库存</button>
      <button v-if="isOps" class="demo-btn" :aria-pressed="tab==='reviews'" @click="setTab('reviews')">评价审核</button>
      <button v-if="isOps" class="demo-btn" :aria-pressed="tab==='guides'" @click="setTab('guides')">助手知识库</button>
      <button class="demo-btn" :aria-pressed="tab==='orders'" @click="setTab('orders')">订单查询</button>
      <button class="demo-btn" :aria-pressed="tab==='after-sales'" @click="showAfterSales()">订单售后</button>
      <button class="demo-btn" @click="refresh">刷新</button>
    </div>
    <p v-if="error || (tab !== 'after-sales' && tab !== 'low-stock' && commerce.error && (tab !== 'orders' || !selectedOrderId))" role="alert">{{ error || commerce.error }}</p>
    <LowStockList v-if="isOps && tab==='low-stock'" :key="session.account?.id" :refresh-token="lowStockRefresh" />
    <OrderReviewQueue v-if="isOps && tab==='reviews'" :key="session.account?.id" :refresh-token="reviewRefresh" />
    <GuideStudio v-if="isOps && tab==='guides'" :key="session.account?.id" :refresh-token="guideRefresh" />
    <div v-if="tab==='products'" class="commerce-stack">
      <div class="staff-nav">
        <el-button type="primary" @click="openProductDraft">{{ draftAttempt?'继续保存草稿':'新建商品草稿' }}</el-button>
        <el-button @click="taxonomyOpen=true">分类与品牌</el-button>
        <el-select v-model="productStatus" aria-label="商品状态" class="staff-filter" @change="applyProductFilters">
          <el-option label="全部状态" value="all" /><el-option label="草稿" :value="0" />
          <el-option label="已上架" :value="1" /><el-option label="已下架" :value="2" />
        </el-select>
        <form class="staff-product-search" @submit.prevent="applyProductFilters">
          <el-input v-model="productQuery" aria-label="商品名称筛选" placeholder="按商品名称筛选" maxlength="80" clearable @clear="applyProductFilters" />
          <el-button native-type="submit">筛选商品</el-button>
        </form>
      </div>
      <div v-if="taxonomyFilter">
        <el-tag closable @close="filterByTaxonomy()">
          {{ taxonomyFilter.kind==='category'?'分类':'品牌' }} · {{ taxonomyFilter.name }}
        </el-tag>
      </div>
      <p v-if="draftNotice" role="status">{{ draftNotice }}</p>
      <p v-if="loadingProducts" aria-live="polite">正在加载商品…</p>
      <p v-else-if="loadedProducts&&!products.length&&!error">没有符合条件的商品。</p>
      <article v-for="p in products" :key="p.id" class="commerce-panel staff-row">
        <span>{{ p.name }} · {{ priceLabel(p.priceCents/100) }}</span>
        <div class="staff-draft-actions">
          <el-button size="small" :disabled="busy" @click="editingProduct=p">编辑商品</el-button>
          <template v-if="p.status===0">
            <el-tag type="info">草稿 · 未上架</el-tag>
            <el-button size="small" @click="inventoryProduct=p">设置初始库存</el-button>
            <el-popconfirm title="确认公开商品并允许顾客下单？" :width="240" confirm-button-text="确认发布"
              cancel-button-text="取消" @confirm="publishDraft(p)">
              <template #reference><el-button type="primary" size="small" :disabled="busy">发布商品</el-button></template>
            </el-popconfirm>
          </template>
          <template v-else>
            <el-button size="small" :disabled="busy" @click="restockingProduct=p">库存管理</el-button>
            <button class="demo-btn" :disabled="busy" @click="shopStatus(p)">{{ p.status===1?'下架':'上架' }}</button>
          </template>
        </div>
      </article>
      <div v-if="loadedProducts&&productTotal" class="staff-catalog-pager" aria-label="运营商品分页">
        <span>共 {{ productTotal }} 条商品</span>
        <el-pagination :current-page="productPage" :page-size="productPageSize" :total="accessibleProductTotal"
          :disabled="loadingProducts" layout="prev, pager, next" @current-change="goToProductPage" />
        <span v-if="productTotal>accessibleProductTotal">请缩小筛选范围以查看更多。</span>
      </div>
      <el-dialog v-model="draftOpen" title="新建商品草稿" width="570px" :close-on-click-modal="false" :close-on-press-escape="!fetchingDraft" :show-close="!fetchingDraft">
        <p>先填写商品和首个规格。草稿不能下单；库存与上架将在后续步骤处理。</p>
        <p v-if="draftError" role="alert">{{ draftError }}</p>
        <el-form :model="productDraft" label-width="115px" :disabled="fetchingDraft||!!draftAttempt" @submit.prevent="saveProductDraft">
          <el-form-item label="商品名称"><el-input v-model="productDraft.name" aria-label="商品名称" maxlength="128" /></el-form-item>
          <el-form-item label="二级分类">
            <el-select v-model="productDraft.categoryId" aria-label="二级分类" :loading="catalogLoading" placeholder="请选择二级分类">
              <el-option v-for="c in leafCategories" :key="c.id" :value="c.id" :label="`${parentNames.get(c.parentId??'')} / ${c.label}`" />
            </el-select>
          </el-form-item>
          <el-form-item label="品牌">
            <el-select v-model="productDraft.brandId" aria-label="商品品牌" :loading="catalogLoading" filterable>
              <el-option label="无品牌" value="" />
              <el-option v-for="brand in brands" :key="brand.id" :value="brand.id" :label="brand.name" />
            </el-select>
          </el-form-item>
          <el-form-item label="商品简介"><el-input v-model="productDraft.summary" aria-label="商品简介" maxlength="255" /></el-form-item>
          <el-form-item label="首个规格"><el-input v-model="productDraft.spec" aria-label="首个规格" maxlength="128" /></el-form-item>
          <el-form-item label="售价（分）"><el-input-number v-model="productDraft.saleCents" aria-label="售价（分）" :min="1" :max="100_000_000" :precision="0" /></el-form-item>
          <el-form-item label="划线价（分）"><el-input-number v-model="productDraft.listCents" aria-label="划线价（分）" :min="1" :max="100_000_000" :precision="0" /></el-form-item>
        </el-form>
        <template #footer>
          <el-button :disabled="fetchingDraft||catalogLoading||!!draftAttempt" link @click="openProductDraft">刷新分类与品牌</el-button>
          <el-button :disabled="fetchingDraft" @click="draftOpen=false">关闭</el-button>
          <el-button type="primary" :loading="fetchingDraft" :disabled="(!leafCategories.length&&!draftAttempt)||catalogLoading" @click="saveProductDraft">
            {{ draftAttempt&&!fetchingDraft?'重试保存':'保存草稿' }}
          </el-button>
        </template>
      </el-dialog>
      <DraftInventoryDialog v-if="inventoryProduct" :product="inventoryProduct" @close="inventoryProduct=null" />
      <CatalogEditDialog v-if="editingProduct" :key="editingProduct.id" :product-id="editingProduct.id"
        @close="editingProduct=null" @saved="productSaved" />
      <CatalogTaxonomyDialog v-if="taxonomyOpen" @close="taxonomyOpen=false" @products="filterByTaxonomy" />
      <StockRestockDialog v-if="restockingProduct" :key="restockingProduct.id" :product-id="restockingProduct.id"
        @close="restockingProduct=null" @replenished="refresh" />
    </div>
    <div v-if="tab==='orders'" class="commerce-stack">
      <form class="staff-order-search" @submit.prevent="submitOrderSearch">
        <el-input v-model="orderNumber" aria-label="订单号" placeholder="输入完整订单号" inputmode="numeric" maxlength="19" />
        <el-button native-type="submit" :loading="searchingOrder">查找订单</el-button>
        <el-button v-if="selectedOrderId" @click="resetOrderSearch">返回订单列表</el-button>
      </form>
      <p v-if="orderSearchError" role="alert">{{ orderSearchError }}</p>
      <OrderPager v-if="!selectedOrderId" :scope="mode" />
      <OrderPicking v-if="isOps" ref="picking" :key="session.account?.id" :orders="current" />
      <article v-for="order in current" :key="order.id" class="commerce-panel staff-row">
        <div class="order-summary">
          <label v-if="isOps && order.status===20">
            <input type="checkbox" :aria-label="'选入拣货单 ' + order.id" :checked="picking?.selected.includes(order.id)"
              :disabled="picking?.disabled(order.id)" @change="picking?.toggle(order.id)" /> 拣货
          </label>
          <span>订单 {{ order.id }} · {{ order.statusLabel }} · {{ priceLabel(order.total) }}</span>
        </div>
        <div class="staff-order-actions">
          <button v-if="isOps&&order.status===20" class="demo-btn" :disabled="busy" @click="shipmentOrder={id:order.id,mode:'ship'}">录入物流并发货</button>
          <button v-else-if="isOps&&[30,50].includes(order.status)" class="demo-btn" :disabled="busy" @click="shipmentOrder={id:order.id,mode:'view'}">查看物流</button>
          <button v-if="afterSaleEligible(order.status)" class="demo-btn" :disabled="busy" @click="showAfterSales(order.id)">售后申请</button>
        </div>
      </article>
      <OrderShipmentDialog v-if="shipmentOrder" :key="shipmentOrder.id" :order-id="shipmentOrder.id" :mode="shipmentOrder.mode"
        @close="shipmentOrder=undefined" @saved="shipmentSaved" />
      <OrderPager v-if="!selectedOrderId" :scope="mode" placement="more" />
    </div>
    <AfterSaleQueue v-if="tab==='after-sales'" :key="afterSaleVersion" :mode="mode" :order-id="afterSaleOrder"
      :refresh-token="afterSaleRefresh" />
    <div v-if="tab==='chat'" class="commerce-panel staff-chat">
      <label>会话 <select v-model="active"><option value="">最近会话</option><option v-for="t in threads" :key="t.id" :value="t.id">{{ t.name }}</option></select></label>
      <p v-if="!thread">还没有顾客咨询。</p>
      <div v-else>
        <p v-for="m in thread.messages" :key="m.id">{{ m.sender==='customer'?'顾客':'客服' }}：{{ m.text }}</p>
        <SupportSuggestion v-if="lastMessage?.sender==='customer' && !busy" :key="thread.id" :conversation="thread.id"
          :message="lastMessage.id" :has-draft="!!draft.trim()" @use="draft=$event" />
        <form @submit.prevent="reply"><textarea v-model="draft" rows="3" maxlength="500" aria-label="回复内容" :disabled="busy"></textarea>
          <button class="demo-btn" :disabled="busy||!draft.trim()">发送回复</button></form>
      </div>
    </div>
  </main>
</template>

<style scoped>
.staff-nav{display:flex;flex-wrap:wrap;gap:8px;margin-bottom:16px}
.staff-nav [aria-pressed="true"]{background:var(--mall-tint);border-color:var(--mall-accent-border);color:var(--mall-accent)}
.staff-row,.staff-chat{padding:14px}
.staff-row{display:flex;justify-content:space-between;align-items:center}
.staff-draft-actions{display:flex;align-items:center;gap:10px}
.staff-filter{width:132px}
.staff-product-search,.staff-catalog-pager{display:flex;align-items:center;gap:8px}
.staff-product-search{width:310px}
.staff-order-search{display:flex;gap:8px;flex-wrap:wrap}
.order-summary { display:flex; gap:10px; align-items:center; flex-wrap:wrap; overflow-wrap:anywhere; }
.order-summary label { white-space:nowrap; cursor:pointer; color:var(--mall-accent); }
.staff-order-actions{display:flex;gap:8px;flex-wrap:wrap;justify-content:flex-end}
.staff-order-search :deep(.el-input){width:min(100%,260px)}
.staff-chat form{display:flex;gap:8px;align-items:center;flex-wrap:wrap}
.staff-chat p{white-space:pre-wrap;overflow-wrap:anywhere}
.staff-chat textarea{flex:1;min-width:min(100%,230px);padding:10px;border-radius:8px;border:1px solid var(--mall-border);background:var(--mall-surface);color:inherit;font:inherit}
@media (max-width: 560px) {
  .commerce-page { width: calc(100% - 32px); }
  .commerce-heading { align-items: flex-start; gap: 8px; flex-wrap: wrap; }
  .commerce-heading h1 { font-size: 22px; }
  .commerce-heading .staff-nav { margin-bottom: 0; }
  .staff-nav .demo-btn { padding-inline: 8px; }
}
</style>
