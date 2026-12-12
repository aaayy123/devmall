import { computed, reactive, ref, watch } from 'vue'
import { defineStore } from 'pinia'
import { useLocalStorage } from '@vueuse/core'
import { errorText, http } from '@/api/http'
import { findProduct, type DemoProduct, type ShopId } from '@/data/storefront'
import { useDemoSession } from './demoSession'

interface Shortage { keepQuantity: number; saveQuantity: number; token: string }
export interface ProductLine {
  product: DemoProduct; quantity: number; cartVersion?: string; checked?: boolean; unavailableReason?: string
  shortage?: Shortage | null
}
interface SavedLine {
  skuId: string; productId: string; shopId: string; quantity: number; cartVersion: string
  available: boolean; name: string; priceCents: number; spec: string; checked: boolean; unavailableReason?: string
  shortage?: Shortage | null
}
interface GuestCart { key: string; items: ProductLine[] }
interface Item { productId: string; skuId: string; name: string; spec: string; priceCents: number; quantity: number }
export interface OrderResponse {
  id: string; shopId: ShopId; customerId: string; createdAt: number; expiresAt: number
  status: number; phase: number; failure?: string; totalCents: number; items: Item[]
}
interface ChatEntry {
  id: string; customerId: string; shopId: ShopId; sender: 'customer' | 'merchant'
  text: string; productId?: string; sentAt: number
}
interface Thread { id: string; name: string; messages: ChatEntry[] }
export interface Address { id: string; recipient: string; phone: string; address: string; isDefault: boolean }
export type AddressInput = Omit<Address, 'id'|'isDefault'>
export interface Notice {
  id: string; title: string; content: string; read: boolean; createdAt: number
  afterSale?: { orderId: string; caseId: string; status: 'APPROVED' | 'REJECTED' | 'COMPLETED' }
  arrival?: { productId: string; skuId: string }
}
export type OrderScope = 'customer' | 'merchant' | 'admin' | 'operator' | 'support'
interface OrderPage { status?: number; next: string | null; loading: boolean; request: number }

export const CART_LIMIT = 99
export function totalPrice(lines: ProductLine[]) {
  return lines.reduce((sum, line) => sum + Math.round(line.product.price * 100) * line.quantity, 0) / 100
}
export function groupByShop(lines: ProductLine[]) {
  const groups = new Map<ShopId, ProductLine[]>()
  for (const line of lines) {
    const group = groups.get(line.product.shopId) ?? []
    group.push(line)
    groups.set(line.product.shopId, group)
  }
  return [...groups].map(([shopId, items]) => ({ shopId, items, total: totalPrice(items) }))
}
export function orderLabel(status: number, phase: number) {
  if (phase === 0) return '库存确认中'
  if (phase === 2) return '支付处理中'
  if (phase === 3) return '取消处理中'
  return ({10:'待支付',20:'待发货',30:'已发货',40:'已送达',50:'已完成',60:'已关闭',70:'退款处理中',80:'已退款'} as Record<number,string>)[status] ?? '订单状态更新中'
}
function shape(order: OrderResponse) {
  return { ...order, total: order.totalCents / 100, statusLabel: orderLabel(order.status, order.phase),
    items: order.items.map((item) => ({ ...item, price: item.priceCents / 100 })) }
}
export const useDemoCommerce = defineStore('commerce', () => {
  const session = useDemoSession()
  const signedIn = computed(() => session.account?.role === 'customer')
  const guest=useLocalStorage<GuestCart>('devmall:guest-cart:v1',{key:'',items:[]})
  const mergeNotice=ref('')
  const raw = ref<SavedLine[]>([])
  const orders = ref<OrderResponse[]>([])
  const merchant = ref<OrderResponse[]>([])
  const platform = ref<OrderResponse[]>([])
  const operator = ref<OrderResponse[]>([])
  const support = ref<OrderResponse[]>([])
  const details = ref<Record<string, OrderResponse>>({})
  const emptyPage = (): OrderPage => ({next:null,loading:false,request:0})
  const pages = reactive<Record<OrderScope,OrderPage>>({
    customer:emptyPage(), merchant:emptyPage(), admin:emptyPage(), operator:emptyPage(), support:emptyPage(),
  })
  const lists = { customer:orders, merchant, admin:platform, operator, support }
  const endpoints = { customer:'/orders', merchant:'/merchant/orders', admin:'/admin/orders',
    operator:'/operations/orders', support:'/support/orders' }
  const conversations = ref<ChatEntry[]>([])
  const merchantThreads = ref<Thread[]>([])
  const addresses = ref<Address[]>([])
  const notifications = ref<Notice[]>([])
  let noticeRequest = 0
  const favorites = ref<string[]>([])
  const error = ref('')
  let version = 0
  const cartLines = computed<ProductLine[]>(() => !session.account ? guest.value.items : raw.value.map((row) => {
    const p = findProduct(row.productId)
    return { quantity: row.quantity, cartVersion: row.cartVersion, checked:row.checked, unavailableReason:row.unavailableReason,
      shortage: row.shortage, product: {
      ...(p ?? { id: row.productId, shopId: row.shopId, art: 'speaker' as const, category: '', description: '', isNew: false }),
      skuId: row.skuId, name: row.name, price: row.priceCents / 100, available: row.available, spec: row.spec,
    } }
  }))
  const cartCount = computed(() => cartLines.value.reduce((n, line) => n + line.quantity, 0))
  const checkedLines=computed(()=>cartLines.value.filter(l=>l.checked!==false && l.product.available))
  const receipts = computed(() => orders.value.map((o) => ({
    id:o.id, createdAt:o.createdAt, total:o.totalCents/100, orders:[shape(o)],
  })))
  const merchantOrders = computed(() => merchant.value.map(shape))
  const operationOrders = computed(() => operator.value.map(shape))
  const supportOrders = computed(() => support.value.map(shape))
  const merchantMessages = computed(() => merchantThreads.value.flatMap((t) => t.messages))
  const platformOrders = computed(() => platform.value.map((o) => ({
    ...shape(o), receiptId:o.id, customerName:session.customerName(o.customerId),
  })))
  async function run<T>(work: () => Promise<T>) {
    const own = version
    try {
      const value = await work()
      return own === version ? value : undefined
    } catch (e: unknown) {
      if (own === version) error.value = errorText(e)
      return undefined
    }
  }
  async function refreshCart() {
    if(!signedIn.value) return false
    const res = await run(() => http.get<SavedLine[]>('/cart'))
    if (res) raw.value = res.data
    return !!res
  }
  async function mergeGuestCart(){
    if(!signedIn.value) return
    const request=guest.value
    if(!request.items.length){await refreshCart();return}
    const res=await run(()=>http.post<{items:SavedLine[];unavailable:string[]}>('/cart/merge',{
      key:request.key, lines:request.items.map(l=>({skuId:l.product.skuId,quantity:l.quantity})),
    }))
    if(!res){await refreshCart();return}
    raw.value=res.data.items
    if(guest.value.key===request.key) guest.value={key:'',items:[]}
    mergeNotice.value=res.data.unavailable.length
      ? `购物车已合并，另有 ${res.data.unavailable.length} 个失效规格未合并。`
      : '游客购物车已合并到当前账号。'
  }
  async function orderPage(scope: OrderScope, more=false) {
    const page=pages[scope]
    if(more && (!page.next || page.loading)) return
    const req=++page.request, own=version
    const before=more?page.next:undefined
    page.loading=true
    error.value=''
    try{
      const res=await http.get<OrderResponse[]>(endpoints[scope],{params:{before, limit:20, status:page.status}})
      if(own!==version || req!==page.request) return
      const list=lists[scope]
      const known=new Map((more?list.value:[]).map((row)=>[row.id,row]))
      for(const row of res.data) known.set(row.id,row)
      list.value=[...known.values()]
      const next=res.headers['x-next-cursor']
      page.next=typeof next==='string' && next ? next : null
    }catch(e:unknown){
      if(own===version && req===page.request) error.value=errorText(e)
    }finally{
      if(own===version && req===page.request) page.loading=false
    }
  }
  function filterOrders(scope: OrderScope,status?: number) {
    pages[scope].status=status
    pages[scope].next=null
    lists[scope].value=[]
    return orderPage(scope)
  }
  async function refreshOrders() { await filterOrders('customer') }
  async function refreshAddresses() { const res = await run(() => http.get<Address[]>('/addresses')); if(res) addresses.value=res.data }
  async function refreshMerchant() { await filterOrders('merchant') }
  async function refreshThreads() { const res=await run(() => http.get<Thread[]>('/merchant/chat')); if(res) merchantThreads.value=res.data }
  async function refreshPlatform() { await filterOrders('admin') }
  async function refreshNotices() {
    const request = ++noticeRequest
    const res = await run(() => http.get<Notice[]>('/notifications'))
    if (res && request === noticeRequest) notifications.value = res.data
  }
  async function refreshFavorites() { const res=await run(() => http.get<string[]>('/favorites')); if(res) favorites.value=res.data }
  watch(() => session.account?.id, () => {
    version++; error.value=''; mergeNotice.value=''
    raw.value=[]; orders.value=[]; merchant.value=[]; platform.value=[]; operator.value=[]; support.value=[]; conversations.value=[]
    details.value={}
    for(const scope of Object.keys(pages) as OrderScope[]) {
      Object.assign(pages[scope],emptyPage(),{status:undefined})
    }
    merchantThreads.value=[]; addresses.value=[]; notifications.value=[]; favorites.value=[]
    if (signedIn.value) void Promise.all([mergeGuestCart(), refreshOrders(), refreshFavorites(), refreshNotices()])
  }, { immediate: true, flush: 'sync' })
  async function addToCart(product: DemoProduct) {
    error.value=''
    if(!session.account){
      const items=guest.value.items
      const existing=items.find((l)=>l.product.skuId===product.skuId)
      if(!product.available || (existing ? existing.quantity>=99 : items.length>=50)){
        error.value='商品已达加购上限或暂不可购买。';return false
      }
      guest.value={key:crypto.randomUUID(),items:existing
        ? items.map(l=>l===existing?{...l,product,quantity:l.quantity+1,checked:true}:l)
        : [...items,{product,quantity:1,checked:true}]}
      return true
    }
    const res=await run(() => http.post<SavedLine[]>('/cart/items/'+product.skuId))
    if (res) raw.value=res.data
    return !!res
  }
  async function setQuantity(sku: string, quantity: number) {
    error.value=''
    if(!session.account){
      if(!Number.isInteger(quantity)||quantity<0||quantity>99) return false
      guest.value={key:crypto.randomUUID(),items:guest.value.items.flatMap(l=>l.product.skuId!==sku?[l]:quantity?[{...l,quantity}]:[])}
      return true
    }
    const res=await run(() => quantity === 0
      ? http.delete<SavedLine[]>('/cart/items/'+sku)
      : http.put<SavedLine[]>('/cart/items/'+sku, { quantity }))
    if(res) raw.value=res.data
    return !!res
  }
  async function selectLine(sku:string,checked:boolean){
    if(!session.account){
      guest.value={key:crypto.randomUUID(),items:guest.value.items.map(l=>l.product.skuId===sku?{...l,checked}:l)}
      return
    }
    const res=await run(()=>http.patch<SavedLine[]>('/cart/items/'+sku+'/selection',{checked}))
    if(res)raw.value=res.data
  }
  async function addAddress(value: AddressInput) {
    error.value=''
    const res=await run(() => http.post<Address>('/addresses',value))
    if(res) { await refreshAddresses(); return res.data.id }
  }
  async function deleteAddress(id: string) {
    error.value=''
    if(await run(() => http.delete('/addresses/'+id))) await refreshAddresses()
  }
  async function editAddress(id:string,value:AddressInput){
    error.value=''
    const res=await run(()=>http.put<Address>('/addresses/'+id,value))
    if(res) await refreshAddresses()
    return !!res
  }
  async function switchDefault(id:string){
    error.value=''
    if(await run(()=>http.put('/addresses/'+id+'/default'))) await refreshAddresses()
  }
  async function placeOrder(lines: ProductLine[], addressId: string, removeFromCart: boolean, key: string) {
    error.value=''
    const res=await run(() => http.post<OrderResponse>('/orders', {
      addressId, removeFromCart, items:lines.map((line)=>({skuId:line.product.skuId,quantity:line.quantity,
        ...(removeFromCart?{cartVersion:line.cartVersion}:{})})),
    }, { headers:{ 'Idempotency-Key':key, 'X-Request-Nonce':key, 'X-Request-Time':Date.now() } }))
    if(res) { storeOrder(res.data); await refreshCart(); return res.data }
  }
  function storeOrder(order: OrderResponse) {
    details.value[order.id]=order
    const index=orders.value.findIndex((o)=>o.id===order.id)
    if(index>=0){
      if(pages.customer.status==null || pages.customer.status===order.status) orders.value[index]=order
      else orders.value.splice(index,1)
    }
  }
  function orderDetail(id: string) {
    const row=details.value[id] ?? orders.value.find(o=>o.id===id)
    return row ? shape(row) : undefined
  }
  async function loadOrder(id: string) {
    const res=await run(() => http.get<OrderResponse>('/orders/'+id))
    if(res) storeOrder(res.data)
  }
  async function orderAction(id: string, action: 'pay' | 'cancel' | 'receive') {
    error.value=''
    const res=await run(() => http.post<OrderResponse>('/orders/'+id+'/'+action))
    if(res) storeOrder(res.data)
    else await loadOrder(id)
  }
  async function processShopOrder(id: string) {
    error.value=''
    const res=await run(() => http.post<OrderResponse>('/merchant/orders/'+id+'/ship'))
    if(res) merchant.value=merchant.value.flatMap((row)=>row.id!==id?[row]:
      pages.merchant.status==null || pages.merchant.status===res.data.status ? [res.data] : [])
  }
  async function loadConversation(id: ShopId) {
    const res=await run(() => http.get<ChatEntry[]>('/shop-chat/'+id))
    if(res) conversations.value=[...conversations.value.filter((c)=>c.shopId!==id),...res.data]
  }
  async function sendMessage(id: ShopId, text: string, product?: DemoProduct) {
    error.value=''
    const res=await run(() => http.post<ChatEntry[]>('/shop-chat/'+id, {
      text, productId:product?.id, requestId:crypto.randomUUID(),
    }))
    if(res) conversations.value=[...conversations.value.filter((c)=>c.shopId!==id),...res.data]
    return !!res
  }
  async function replyAsMerchant(id: string, text: string) {
    error.value=''
    const res=await run(() => http.post<Thread[]>('/merchant/chat/'+id,{text,requestId:crypto.randomUUID()}))
    if(res) merchantThreads.value=res.data
    return !!res
  }
  async function readNotice(id: string) {
    if (await run(() => http.put('/notifications/' + encodeURIComponent(id) + '/read'))) await refreshNotices()
  }
  async function toggleFavorite(id: string) {
    error.value=''
    if(await run(() => favorites.value.includes(id) ? http.delete('/favorites/'+id) : http.put('/favorites/'+id)))
      await refreshFavorites()
  }
  return { signedIn, cartLines, cartCount, receipts, merchantOrders, merchantMessages, merchantThreads, platformOrders,
    conversations, addresses, notifications, favorites, error, refreshCart, refreshOrders, refreshAddresses, refreshMerchant,
    refreshThreads, refreshPlatform, refreshNotices, addToCart, setQuantity, addAddress, deleteAddress, placeOrder,
    loadOrder, orderAction, processShopOrder, loadConversation, sendMessage, replyAsMerchant, readNotice, toggleFavorite,
    pages, orderPage, filterOrders, orderDetail, checkedLines, mergeNotice, mergeGuestCart, selectLine, editAddress,
    switchDefault, operationOrders, supportOrders }
})
