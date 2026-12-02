import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { http, login, logout, refreshSession, register, watchAccount, type AccountResponse, type RegistrationChannel } from '@/api/http'

export type DemoRole = 'customer' | 'merchant' | 'admin' | 'operator' | 'support'
export interface DemoAccount {
  id: string
  username: string | null
  maskedEmail?: string | null
  maskedPhone?: string | null
  loginDisplay: string
  role: DemoRole
  label: string
  name: string
  shopId?: string
  registeredAt: number
  status: number
}

export const demoRoleHome = {
  customer: 'home',
  merchant: 'merchant-home',
  admin: 'platform-home',
  operator: 'operations-home',
  support: 'support-home',
} as const satisfies Record<DemoRole, string>

export const merchantMenu = [
  { key: 'overview', name: 'merchant-home', path: '/merchant', label: '经营概览', icon: 'shop' },
  {
    key: 'products',
    name: 'merchant-products',
    path: '/merchant/products',
    label: '店铺商品',
    icon: 'bag',
  },
  {
    key: 'orders',
    name: 'merchant-orders',
    path: '/merchant/orders',
    label: '店铺订单',
    icon: 'cart',
  },
  { key: 'chat', name: 'merchant-chat', path: '/merchant/chat', label: '顾客咨询', icon: 'chat' },
  {
    key: 'profile',
    name: 'merchant-profile',
    path: '/merchant/profile',
    label: '个人信息',
    icon: 'bag',
  },
] as const
export type MerchantSection = (typeof merchantMenu)[number]['key']

export const platformMenu = [
  { key: 'overview', path: '', name: 'platform-home', label: '平台概览', icon: 'shop' },
  { key: 'users', path: 'users', name: 'platform-users', label: '用户管理', icon: 'bag' },
  { key: 'shops', path: 'shops', name: 'platform-shops', label: '店铺管理', icon: 'shop' },
  { key: 'orders', path: 'orders', name: 'platform-orders', label: '全站订单', icon: 'cart' },
] as const
export type PlatformSection = (typeof platformMenu)[number]['key']

const roleMap = { CUSTOMER: 'customer', MERCHANT: 'merchant', SUPER_ADMIN: 'admin',
  OPERATOR:'operator', SUPPORT:'support' } as const
const labels = { customer: '顾客', merchant: '历史商家', admin: '超级管理员', operator:'运营', support:'客服' } as const
function mapAccount(user: AccountResponse): DemoAccount {
  const role = roleMap[user.role]
  return { ...user, loginDisplay: user.maskedEmail ?? user.maskedPhone ?? user.username ?? user.id, role, label: labels[role] }
}

export const useDemoSession = defineStore('session', () => {
  const account = ref<DemoAccount | null>(null)
  const platformAccounts = ref<DemoAccount[]>([])
  const merchantShopId = computed(() => account.value?.role === 'merchant' ? account.value.shopId : undefined)
  let startup: Promise<unknown> | undefined
  watchAccount((value) => {
    account.value = value ? mapAccount(value) : null
    if (!value || value.role !== 'SUPER_ADMIN') platformAccounts.value = []
  })
  function restore() {
    startup ??= refreshSession().catch(() => null)
    return startup
  }
  async function refreshAdmin() {
    if (account.value?.role !== 'admin') return
    platformAccounts.value = (await http.get<AccountResponse[]>('/admin/users')).data.map(mapAccount)
  }
  async function setAccountStatus(id: string, enabled: boolean) {
    await http.patch('/admin/users/'+id+'/status', { enabled })
    await refreshAdmin()
  }
  async function setStaffRole(id:string,role:'CUSTOMER'|'OPERATOR'|'SUPPORT'){
    await http.patch('/admin/users/'+id+'/staff-role',{role})
    await refreshAdmin()
  }
  function customerName(id: string) {
    return platformAccounts.value.find((u) => u.id === id)?.name ?? '顾客'
  }
  async function signIn(username: string, password: string) {
    await login(username, password)
    return account.value
  }
  async function registerCustomer(name: string, channel: RegistrationChannel, identifier: string, password: string) {
    await register(name, channel, identifier, password)
  }
  async function saveNickname(nickname: string) {
    account.value = mapAccount((await http.patch<AccountResponse>('/account', { nickname })).data)
    return true
  }
  async function signOut() { await logout() }
  return { account, merchantShopId, platformAccounts, customerName, signIn, registerCustomer,
    saveNickname, signOut, restore, refreshAdmin, setAccountStatus, setStaffRole }
})
