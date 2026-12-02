<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import dayjs from 'dayjs'
import { errorText, http } from '@/api/http'

import { priceLabel, shopName } from '@/data/storefront'
import OrderPager from '@/components/storefront/OrderPager.vue'
import { useDemoCommerce } from '@/stores/demoCommerce'
import { platformMenu, useDemoSession, type PlatformSection } from '@/stores/demoSession'

const props = defineProps<{ section: PlatformSection }>()
const session = useDemoSession()
const commerce = useDemoCommerce()
const sectionLabel = computed(() => platformMenu.find((item) => item.key === props.section)?.label)
interface Shop {id:string; name:string; ownerId:string; status:number; productCount:number; orderCount:number}
interface Overview {userCount:number; shopCount:number; productCount:number; orderCount:number}
const shopRows=ref<Shop[]>([])
const overview=ref<Overview>()
const error=ref('')
const feedback=ref('')
const roleBusy=ref('')
const roleOptions = { CUSTOMER: '顾客', OPERATOR: '运营', SUPPORT: '客服' } as const
onMounted(async()=>{
  const results=await Promise.allSettled([session.refreshAdmin(), commerce.refreshPlatform(),
    http.get<Shop[]>('/admin/shops').then(r=>{shopRows.value=r.data}),
    http.get<Overview>('/admin/overview').then(r=>{overview.value=r.data})])
  const failure=results.find(r=>r.status==='rejected')
  if(failure?.status==='rejected') error.value=errorText(failure.reason)
})
const shops=computed(()=>shopRows.value.map(s=>({
  ...s, intro:s.status===1?'营业中':'停业',
  owner:session.platformAccounts.find(a=>a.id===s.ownerId)?.name,
})))
async function changeStatus(id:string, enabled:boolean){
  if(!confirm(enabled?'确认恢复该账号？':'确认封禁此账号并撤销其会话？')) return
  try{await session.setAccountStatus(id,enabled)}catch(e:unknown){error.value=errorText(e)}
}
async function assignStaff(id:string,event:Event) {
  const select=event.target as HTMLSelectElement
  const value=select.value
  select.value=''
  if(roleBusy.value || (value!=='CUSTOMER'&&value!=='OPERATOR'&&value!=='SUPPORT')) return
  const target=session.platformAccounts.find(a=>a.id===id)
  if(!target || !confirm(`确认将「${target.name}」分配为${roleOptions[value]}？对方需要重新登录。`)) return
  roleBusy.value=id
  error.value=''
  feedback.value=''
  try {
    await session.setStaffRole(id,value)
    feedback.value=`已将「${target.name}」分配为${roleOptions[value]}。`
  } catch(e:unknown) { error.value=errorText(e) }
  finally { roleBusy.value='' }
}
const listedOrders = computed(() =>
  props.section === 'overview' ? commerce.platformOrders.slice(0, 5) : commerce.platformOrders,
)
const formatTime = (value?: number) => (value ? dayjs(value).format('YYYY-MM-DD HH:mm') : '未记录')
</script>

<template>
  <section class="platform-page">
    <p v-if="error || commerce.error" role="alert">{{ error || commerce.error }}</p>
    <p v-if="feedback" role="status">{{ feedback }}</p>
    <header class="commerce-heading">
      <div>
        <h1>{{ sectionLabel }}</h1>
        <p>
          {{
            section === 'overview'
              ? '查看平台用户、店铺与订单。'
              : section === 'users' ? '公开注册的账号默认为顾客。超级管理员可分配运营、客服或恢复为顾客。' : '当前账号仅在授权范围内操作。'
          }}
        </p>
      </div>
    </header>

    <div v-if="section === 'overview'" class="platform-stats">
      <RouterLink :to="{ name: 'platform-users' }" class="commerce-panel"
        ><span>平台用户</span><strong>{{ overview?.userCount ?? '—' }}</strong
        ><small>查看用户管理</small></RouterLink
      >
      <RouterLink :to="{ name: 'platform-shops' }" class="commerce-panel"
        ><span>店铺总数</span><strong>{{ overview?.shopCount ?? '—' }}</strong
        ><small>全站商品 {{ overview?.productCount ?? '—' }} 件</small></RouterLink
      >
      <RouterLink :to="{ name: 'platform-orders' }" class="commerce-panel"
        ><span>全站订单</span><strong>{{ overview?.orderCount ?? '—' }}</strong
        ><small>查看全站订单</small></RouterLink
      >
    </div>

    <section v-if="section === 'users'" class="commerce-panel platform-panel">
      <header>
        <h2>用户列表</h2>
        <span>已展示 {{ session.platformAccounts.length }} 个账号</span>
      </header>
      <div class="table-wrap">
        <table>
          <thead>
            <tr>
              <th>昵称</th>
              <th>登录账号</th>
              <th>角色</th>
              <th>绑定店铺</th>
              <th>注册时间</th><th>状态 / 操作</th><th>角色分配</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="account in session.platformAccounts" :key="account.id">
              <td>{{ account.name }}</td>
              <td>{{ account.loginDisplay }}</td>
              <td>{{ account.label }}</td>
              <td>{{ account.shopId ? shopName(account.shopId) : '—' }}</td>
              <td>{{ account.registeredAt ? formatTime(account.registeredAt) : '预置账号' }}</td><td>{{ account.status===1 ? '正常' : '已封禁' }} <button v-if="account.id!==session.account?.id" class="demo-btn" @click="changeStatus(account.id, account.status!==1)">{{ account.status===1 ? '封禁' : '恢复' }}</button></td>
              <td><select v-if="account.role!=='admin'" :disabled="!!roleBusy" aria-label="分配角色" value="" @change="assignStaff(account.id,$event)">
                <option value="">选择角色</option><option value="CUSTOMER">顾客</option><option value="OPERATOR">运营</option><option value="SUPPORT">客服</option>
              </select><span v-else>受保护</span></td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>

    <section v-if="section === 'shops'" class="commerce-panel platform-panel">
      <header>
        <h2>店铺列表</h2>
        <span>已展示 {{ shops.length }} 家</span>
      </header>
      <div class="table-wrap">
        <table>
          <thead>
            <tr>
              <th>店铺名称</th>
              <th>主营方向</th>
              <th>绑定账号</th>
              <th>商品数</th>
              <th>订单数</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="shop in shops" :key="shop.id">
              <td>{{ shop.name }}</td>
              <td>{{ shop.intro }}</td>
              <td>{{ shop.owner ?? '用户未在当前列表' }}</td>
              <td>{{ shop.productCount }}</td>
              <td>{{ shop.orderCount }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>

    <section
      v-if="section === 'orders' || section === 'overview'"
      class="commerce-panel platform-panel"
    >
      <header>
        <h2>{{ section === 'overview' ? '近期订单' : '订单列表' }}</h2>
        <RouterLink
          v-if="section === 'overview'"
          :to="{ name: 'platform-orders' }"
          class="demo-link"
          >查看全部</RouterLink
        >
        <OrderPager v-else scope="admin" />
      </header>
      <p v-if="!listedOrders.length && !commerce.pages.admin.loading" class="commerce-empty">
        没有符合当前筛选的订单。
      </p>
      <div v-else class="table-wrap">
        <table>
          <thead>
            <tr>
              <th>单号</th>
              <th>店铺</th>
              <th>顾客</th>
              <th>金额</th>
              <th>状态</th>
              <th>下单时间</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="order in listedOrders" :key="order.id">
              <td>{{ order.id }}</td>
              <td>{{ shopName(order.shopId) }}</td>
              <td>{{ order.customerName }}</td>
              <td>{{ priceLabel(order.total) }}</td>
              <td>{{ order.statusLabel }}</td>
              <td>{{ formatTime(order.createdAt) }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <OrderPager v-if="section==='orders'" scope="admin" placement="more" />
    </section>
  </section>
</template>

<style scoped lang="less">
.platform-stats {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 16px;
}
.platform-stats a {
  display: grid;
  gap: 6px;
  padding: 15px;
  color: var(--mall-muted);
  font-size: 14px;
}
.platform-stats a:hover {
  border-color: var(--mall-accent-border);
}
.platform-stats strong {
  color: var(--mall-ink);
  font-size: 30px;
}
.platform-stats small {
  color: var(--mall-accent);
}
.platform-panel {
  overflow: hidden;
}
.platform-panel header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 7px;
  padding: 12px 14px;
  border-bottom: 1px solid var(--mall-border-muted);
  font-size: 13px;
}
.platform-panel h2 {
  margin: 0;
  font-size: 16px;
}
.platform-panel header span {
  color: var(--mall-muted);
}
.table-wrap {
  overflow-x: auto;
}
table {
  width: 100%;
  border-collapse: collapse;
  text-align: left;
  font-size: 14px;
}
td,
th {
  padding: 11px 13px;
  white-space: nowrap;
}
th {
  background: var(--mall-canvas);
  color: var(--mall-muted);
  font-weight: 650;
}
tbody tr + tr {
  border-top: 1px solid var(--mall-border-muted);
}
@media (max-width: 520px) {
  .platform-stats {
    grid-template-columns: minmax(0, 1fr);
    gap: 7px;
  }
}
</style>
