import { createRouter, createWebHistory } from 'vue-router'
import StorefrontLayout from '@/layouts/StorefrontLayout.vue'
import {
  demoRoleHome,
  merchantMenu,
  platformMenu,
  useDemoSession,
  type DemoRole,
} from '@/stores/demoSession'

declare module 'vue-router' {
  interface RouteMeta {
    role?: DemoRole
    guest?: boolean
  }
}

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    { path:'/operations',name:'operations-home',component:()=>import('@/views/StaffView.vue'),
      props:{mode:'operator'},meta:{role:'operator'} },
    { path:'/support',name:'support-home',component:()=>import('@/views/StaffView.vue'),
      props:{mode:'support'},meta:{role:'support'} },
    { path:'/operations/profile',name:'operations-profile',component:()=>import('@/views/ProfileView.vue'),
      props:{backTo:'operations-home'},meta:{role:'operator'} },
    { path:'/support/profile',name:'support-profile',component:()=>import('@/views/ProfileView.vue'),
      props:{backTo:'support-home'},meta:{role:'support'} },
    ...merchantMenu.map(({ key, name, path }) => ({
      path,
      name,
      component: () => import('@/views/MerchantWorkspaceView.vue'),
      props: { section: key },
      meta: { role: 'merchant' as const },
    })),
    {
      path: '/admin',
      component: () => import('@/layouts/AdminLayout.vue'),
      meta: { role: 'admin' },
      children: [
        ...platformMenu.map(({ key, name, path }) => ({
          path,
          name,
          component: () => import('@/views/PlatformEntryView.vue'),
          props: { section: key },
        })),
        {
          path: 'profile',
          name: 'platform-profile',
          component: () => import('@/views/ProfileView.vue'),
        },
      ],
    },
    {
      path: '/login',
      name: 'login',
      component: () => import('@/views/AuthEntryView.vue'),
      props: { mode: 'login' },
    },
    {
      path: '/register',
      name: 'register',
      component: () => import('@/views/AuthEntryView.vue'),
      props: { mode: 'register' },
    },
    {
      path: '/',
      component: StorefrontLayout,
      children: [
        { path: '', name: 'home', component: () => import('@/views/HomeView.vue') },
        { path: 'assistant', name: 'assistant', component: () => import('@/views/AssistantView.vue'),
          meta: { role: 'customer', commercePage: true } },
        { path: 'products/:id', name: 'product-detail', component: () => import('@/views/ProductDetailView.vue') },
        { path: 'flash-sales', name: 'flash-sales', component: () => import('@/views/FlashDealsView.vue') },
        { path: 'notifications', name: 'notifications', component: () => import('@/views/NotificationsView.vue'), meta: { role: 'customer' } },
        {
          path: 'account/profile',
          name: 'customer-profile',
          component: () => import('@/views/ProfileView.vue'),
          props: { storefront: true },
          meta: { role: 'customer', commercePage: true },
        },
        {
          path: 'chat/:shopId',
          name: 'shop-chat',
          component: () => import('@/views/ShopChatView.vue'),
          meta: { role: 'customer' },
        },
        {
          path: 'favorites', name: 'favorites', component: () => import('@/views/FavoritesView.vue'),
          meta: { role: 'customer' },
        },
        {
          path: 'cart',
          name: 'cart',
          component: () => import('@/views/CartView.vue'),
          meta: { role: 'customer', commercePage: true, guest:true },
        },
        { path:'account/addresses',name:'customer-addresses',component:()=>import('@/views/AddressesView.vue'),
          meta:{role:'customer',commercePage:true} },
        {
          path: 'checkout',
          name: 'checkout',
          component: () => import('@/views/CheckoutView.vue'),
          meta: { role: 'customer', commercePage: true },
        },
        {
          path: 'orders',
          name: 'orders',
          component: () => import('@/views/OrdersView.vue'),
          meta: { role: 'customer', commercePage: true },
        },
        {
          path: 'orders/:receiptId',
          name: 'order-detail',
          component: () => import('@/views/CheckoutView.vue'),
          meta: { role: 'customer', commercePage: true },
        },
      ],
    },
  ],
  scrollBehavior(to, _from, savedPosition) {
    if (savedPosition) return savedPosition
    if (to.hash === '#catalog') return { el: '#catalog', top: 78 }
    return { top: 0 }
  },
})

router.beforeEach(async (to) => {
  const session = useDemoSession()
  await session.restore()
  const account = session.account
  const required = to.meta.role
  if (required && !account && !to.meta.guest) {
    return { name: 'login', query: { redirect: to.fullPath, action: String(to.name ?? '') } }
  }
  if (account && required && required !== account.role &&
      !(account.role==='admin' && (required==='operator'||required==='support'))) {
    return { name: demoRoleHome[account.role] }
  }
  if (account && to.name === 'home' && account.role !== 'customer') {
    return { name: demoRoleHome[account.role] }
  }
})
export default router
