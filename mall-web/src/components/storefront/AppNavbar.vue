<script setup lang="ts">
import { computed, onBeforeUnmount, ref, useTemplateRef, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useEventListener, useWindowScroll } from '@vueuse/core'
import dayjs from 'dayjs'

import { errorText, http } from '@/api/http'
import { browseProducts, categories, demoShops } from '@/data/storefront'
import { useDemoCommerce } from '@/stores/demoCommerce'
import { useDemoSession } from '@/stores/demoSession'
import StoreIcon from './StoreIcon.vue'

defineProps<{ commercePage?: boolean }>()

const route = useRoute()
const router = useRouter()
const commerce = useDemoCommerce()
const session = useDemoSession()
const { y } = useWindowScroll()
const compact = computed(() => y.value > 80)
const announcementKey = 'devmall:welcome-announcement-dismissed'
const today = () => dayjs().format('YYYY-MM-DD')
const noticeDismissed = ref(localStorage.getItem(announcementKey) === today())
const menuOpen = ref(false)
const categoryButton = useTemplateRef<HTMLButtonElement>('categoryButton')
const searchInput = useTemplateRef<HTMLInputElement>('searchInput')
const keyword = ref('')
const hotWords=ref<string[]>([])
const suggestions=ref<string[]>([])
const savedHistory=ref<string[]>([])
try { const parsed:unknown=JSON.parse(localStorage.getItem('devmall:search-history')??'[]');
  if(Array.isArray(parsed)) savedHistory.value=parsed.filter((item):item is string=>typeof item==='string').slice(0,10) } catch { /* damaged preference */ }
void http.get<string[]>('/search/hot').then(({data})=>{ hotWords.value=data },()=>{})
const suggestionsList=computed(()=>keyword.value.trim()?suggestions.value:[...new Set([...savedHistory.value,...hotWords.value])])
watch(keyword,(value,_,cleanup)=>{
  let valid=true
  const timer=setTimeout(()=>{
    const q=value.trim()
    if(!q){suggestions.value=[];return}
    void browseProducts({q,limit:8}).then(({items})=>{
      if(valid)suggestions.value=items.map((p)=>p.name)
    },()=>{if(valid)suggestions.value=[]})
  },300)
  cleanup(()=>{valid=false;clearTimeout(timer)})
})
const dark=ref(localStorage.getItem('devmall:theme')==='dark' ||
  (localStorage.getItem('devmall:theme')===null && matchMedia('(prefers-color-scheme: dark)').matches))
watch(dark,(value)=>{document.documentElement.dataset.theme=value?'dark':'light'},{immediate:true})
function toggleTheme(){dark.value=!dark.value;localStorage.setItem('devmall:theme',dark.value?'dark':'light')}
let menuTimer: ReturnType<typeof setTimeout> | undefined

const inCatalog = computed(() => route.name === 'home' && route.hash === '#catalog')
const activeCategory = computed(() => inCatalog.value && typeof route.query.category === 'string')
const activeNew = computed(() => inCatalog.value && route.query.collection === 'new')
const activeCatalog = computed(() => inCatalog.value && !activeCategory.value && !activeNew.value)

const home = { name: 'home' } as const
const catalog = { name: 'home', hash: '#catalog' } as const
const newArrivals = { ...catalog, query: { collection: 'new' } } as const

watch(
  () => route.query.keyword,
  (value) => {
    keyword.value = typeof value === 'string' ? value : ''
  },
  { immediate: true },
)
watch(() => route.fullPath, closeCategory)

useEventListener('keydown', (event: KeyboardEvent) => {
  if ((event.ctrlKey || event.metaKey) && !event.altKey && event.key.toLowerCase() === 'k') {
    event.preventDefault()
    closeCategory()
    searchInput.value?.focus()
    searchInput.value?.select()
  }
})

onBeforeUnmount(() => clearTimeout(menuTimer))

function dismissNotice() {
  noticeDismissed.value = true
  localStorage.setItem(announcementKey, today())
}

function scheduleMenu(open: boolean) {
  clearTimeout(menuTimer)
  menuTimer = setTimeout(() => (menuOpen.value = open), open ? 150 : 200)
}

function closeCategory() {
  clearTimeout(menuTimer)
  menuOpen.value = false
}

function toggleCategory(event: MouseEvent) {
  clearTimeout(menuTimer)
  menuOpen.value = event.detail > 0 ? true : !menuOpen.value
}

function escapeCategory() {
  if (!menuOpen.value) return
  closeCategory()
  categoryButton.value?.focus()
}

function onCategoryBlur(event: FocusEvent) {
  const wrapper = event.currentTarget
  if (wrapper instanceof HTMLElement && !wrapper.contains(event.relatedTarget as Node | null)) {
    closeCategory()
  }
}

function search() {
  const value = keyword.value.trim()
  if(value){
    savedHistory.value=[value,...savedHistory.value.filter((item)=>item!==value)].slice(0,10)
    localStorage.setItem('devmall:search-history',JSON.stringify(savedHistory.value))
  }
  void router.push({ ...catalog, query: value ? { keyword: value } : {} })
}

const logoutError=ref('')
async function signOut() {
  try { await session.signOut(); await router.replace(home) } catch(e:unknown) { logoutError.value=errorText(e) }
}
</script>

<template>
  <header
    class="site-header"
    :class="{ 'notice-dismissed': noticeDismissed, 'commerce-nav': commercePage }"
  >
    <div class="header-inner">
      <div v-if="!noticeDismissed && !compact" class="announcement">
        <div class="store-container announcement-inner">
          <div class="announcement-copy">
            <StoreIcon name="sparkle" />
            <span>欢迎来到 DevMall</span>
            <span class="notice-divider" aria-hidden="true"></span>
            <RouterLink :to="newArrivals">看看本期新品</RouterLink>
          </div>
          <button type="button" class="dismiss-notice" aria-label="关闭公告" @click="dismissNotice">
            <StoreIcon name="close" />
          </button>
        </div>
      </div>

      <p v-if="logoutError" class="store-container" role="alert">{{ logoutError }}</p>
      <div class="navbar" :class="{ compact }">
        <div class="store-container nav-inner">
          <RouterLink :to="home" class="store-brand" aria-label="DevMall 首页">
            <span class="brand-icon"><StoreIcon name="bag" /></span>
            <span>Dev<span class="brand-accent">Mall</span></span>
          </RouterLink>

          <nav class="main-nav" aria-label="商城主导航">
            <RouterLink
              :to="home"
              class="nav-item"
              :class="{ active: route.name === 'home' && !inCatalog }"
              :aria-current="route.name === 'home' && !inCatalog ? 'page' : undefined"
              aria-current-value="false"
              >首页</RouterLink
            >
            <RouterLink
              :to="catalog"
              class="nav-item"
              :class="{ active: activeCatalog }"
              :aria-current="activeCatalog ? 'location' : undefined"
              aria-current-value="false"
              >全部商品</RouterLink
            >
            <div
              class="category-trigger"
              @mouseenter="scheduleMenu(true)"
              @mouseleave="scheduleMenu(false)"
              @focusout="onCategoryBlur"
              @keydown.esc.stop="escapeCategory"
            >
              <button
                ref="categoryButton"
                class="nav-item category-button"
                :class="{ active: activeCategory || menuOpen }"
                type="button"
                aria-controls="mall-categories"
                :aria-expanded="menuOpen"
                @click="toggleCategory"
              >
                分类 <StoreIcon name="chevron" />
              </button>
              <div v-show="menuOpen" id="mall-categories" class="category-panel">
                <p>按分类浏览</p>
                <div class="category-links">
                  <RouterLink
                    v-for="category in categories"
                    :key="category.id"
                    :to="{ ...catalog, query: { category: category.id } }"
                    @click="closeCategory"
                  >
                    <span class="category-icon"><StoreIcon :name="category.icon" /></span>
                    <span
                      ><strong>{{ category.label }}</strong
                      ><small>{{ category.description }}</small></span
                    >
                  </RouterLink>
                </div>
              </div>
            </div>
            <RouterLink
              :to="newArrivals"
              class="nav-item"
              :class="{ active: activeNew }"
              :aria-current="activeNew ? 'location' : undefined"
              aria-current-value="false"
              >新品</RouterLink
            >
            <RouterLink :to="{name:'flash-sales'}" class="nav-item">秒杀</RouterLink>
          </nav>

          <form class="nav-search" role="search" aria-label="商品搜索" @submit.prevent="search">
            <button type="submit" aria-label="搜索"><StoreIcon name="search" /></button>
            <input
              ref="searchInput"
              v-model="keyword"
              type="search"
              list="nav-suggestions"
              maxlength="80"
              aria-label="搜索商品"
              placeholder="搜索商品..."
            />
            <datalist id="nav-suggestions"><option v-for="value in suggestionsList" :key="value" :value="value" /></datalist>
            <kbd aria-hidden="true">Ctrl K</kbd>
          </form>

          <div class="nav-actions">
            <RouterLink :to="{ name: 'assistant' }" class="assistant-link" aria-label="购物助手" title="购物助手">
              <StoreIcon name="sparkle" /><span>购物助手</span>
            </RouterLink>
            <RouterLink
              v-if="demoShops[0]"
              :to="{ name: 'shop-chat', params: { shopId: demoShops[0].id } }"
              class="icon-link"
              aria-label="在线客服"
              title="在线客服"
            >
              <StoreIcon name="chat" />
            </RouterLink>
            <RouterLink
              :to="{ name: 'favorites' }"
              class="icon-link"
              aria-label="我的收藏"
              title="我的收藏"
            >
              <StoreIcon name="heart" />
            </RouterLink>
            <RouterLink :to="{name:'notifications'}" class="icon-link" aria-label="消息通知" title="消息通知"><StoreIcon name="bell"/><span v-if="commerce.signedIn && commerce.notifications.some((n)=>!n.read)" class="cart-count">•</span></RouterLink>
            <RouterLink
              :to="{ name: 'cart' }"
              class="icon-link cart-link"
              aria-label="购物车"
              title="购物车"
            >
              <StoreIcon name="cart" />
              <span
                v-if="commerce.cartCount"
                class="cart-count"
                aria-hidden="true"
              >
                {{ commerce.cartCount > 99 ? '99+' : commerce.cartCount }}
              </span>
            </RouterLink>
            <RouterLink
              :to="{ name: 'orders' }"
              class="order-link"
              :class="{
                'order-link--active': route.name === 'orders' || route.name === 'order-detail',
              }"
              >我的订单</RouterLink
            >
            <button class="icon-link" type="button" aria-label="切换主题" title="切换主题" @click="toggleTheme"><StoreIcon :name="dark?'sparkle':'moon'"/></button>
            <span class="action-divider" aria-hidden="true"></span>
            <template v-if="commerce.signedIn">
              <RouterLink :to="{ name: 'customer-profile' }" class="demo-customer" title="个人信息"
                >个人信息</RouterLink
              >
              <button type="button" class="login-link" @click="signOut">退出</button>
            </template>
            <template v-else>
              <RouterLink :to="{ name: 'login' }" class="login-link">登录</RouterLink>
              <RouterLink :to="{ name: 'register' }" class="register-link">注册</RouterLink>
            </template>
          </div>
        </div>
      </div>
    </div>
  </header>
</template>

<style scoped lang="less">
.site-header {
  position: sticky;
  z-index: 10;
  top: 0;
  height: 100px;
  pointer-events: none;

  &.notice-dismissed {
    height: 64px;
  }
}

.header-inner {
  pointer-events: auto;
}
.announcement {
  height: 36px;
  border-bottom: 1px solid var(--mall-border-muted);
  color: var(--mall-muted);
  background: var(--mall-canvas);
  font-size: 13px;
}
.announcement-inner {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  height: 100%;
}
.announcement-copy {
  display: flex;
  align-items: center;
  gap: 10px;
}
.announcement-copy svg {
  width: 14px;
  height: 14px;
  color: var(--mall-success-text);
}
.announcement-copy a {
  color: var(--mall-accent);
  font-weight: 650;
  text-decoration: underline;
  text-underline-offset: 4px;
}
.notice-divider {
  width: 1px;
  height: 12px;
  background: var(--mall-border);
}
.dismiss-notice {
  position: absolute;
  right: 0;
  display: grid;
  width: 28px;
  height: 28px;
  place-items: center;
  color: var(--mall-muted);
}
.dismiss-notice svg {
  width: 16px;
  height: 16px;
}
.dismiss-notice:hover {
  color: var(--mall-ink);
}

.navbar {
  border-bottom: 1px solid var(--mall-border-muted);
  background: var(--mall-surface);
  transition:
    background-color 0.2s,
    box-shadow 0.2s;
}
.navbar.compact {
  background: #ffffffeb;
  backdrop-filter: blur(16px);
  box-shadow: var(--mall-shadow-small);
}
.nav-inner {
  display: flex;
  align-items: center;
  gap: clamp(18px, 2.1vw, 34px);
  height: 63px;
}
.compact .nav-inner {
  height: 51px;
}
.store-brand {
  display: inline-flex;
  align-items: center;
  flex: none;
  gap: 10px;
  font-size: 25px;
  font-weight: 820;
  letter-spacing: -1.2px;
  line-height: 1;
}
.brand-icon {
  display: grid;
  place-items: center;
  width: 35px;
  height: 35px;
  color: var(--mall-surface);
  background: var(--mall-ink);
  border-radius: 10px;
}
.brand-icon svg {
  width: 20px;
  height: 20px;
}
.main-nav {
  display: flex;
  flex: none;
  align-items: stretch;
  gap: clamp(14px, 1.7vw, 27px);
  height: 100%;
}
.nav-item {
  display: flex;
  align-items: center;
  position: relative;
  flex: none;
  height: 100%;
  color: var(--mall-muted);
  font-size: 14px;
  font-weight: 640;
  white-space: nowrap;
}
.nav-item:hover,
.nav-item.active {
  color: var(--mall-accent);
}
.nav-item.active::after {
  position: absolute;
  right: 0;
  bottom: 0;
  left: 0;
  height: 2px;
  border-radius: 2px 2px 0 0;
  background: var(--mall-accent);
  content: '';
}
.category-trigger {
  position: relative;
}
.category-button {
  gap: 4px;
}
.category-button svg {
  width: 14px;
  height: 14px;
}
.category-panel {
  position: absolute;
  top: 100%;
  left: -22px;
  width: 460px;
  padding: 15px;
  border: 1px solid var(--mall-border);
  border-radius: 0 0 15px 15px;
  background: var(--mall-surface);
  box-shadow: var(--mall-shadow-floating);
}
.category-panel p {
  margin: 4px 8px 10px;
  color: var(--mall-muted);
  font-size: 13px;
  font-weight: 600;
}
.category-links {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 4px;
}
.category-links a {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 8px;
  border-radius: 8px;
}
.category-links a:hover,
.category-links a:focus-visible {
  background: var(--mall-tint);
}
.category-icon {
  display: grid;
  flex: none;
  width: 36px;
  height: 36px;
  place-items: center;
  border-radius: 8px;
  background: var(--mall-tint);
  color: var(--mall-accent);
}
.category-icon svg {
  width: 20px;
  height: 20px;
}
.category-links strong,
.category-links small {
  display: block;
}
.category-links strong {
  font-size: 14px;
}
.category-links small {
  margin-top: 2px;
  color: var(--mall-muted);
  font-size: 12px;
}

.nav-search {
  display: flex;
  flex: 1;
  align-items: center;
  gap: 8px;
  min-width: 145px;
  max-width: 380px;
  height: 38px;
  margin-left: auto;
  padding: 0 10px;
  border: 1px solid var(--mall-border);
  border-radius: 9px;
  background: var(--mall-canvas);
}
.nav-search:focus-within {
  border-color: var(--mall-accent);
  background: var(--mall-surface);
}
.nav-search button {
  display: grid;
  place-items: center;
  width: 21px;
  height: 26px;
  color: var(--mall-muted);
}
.nav-search button:hover {
  color: var(--mall-accent);
}
.nav-search svg {
  width: 17px;
  height: 17px;
}
.nav-search input {
  min-width: 0;
  flex: 1;
  border: 0;
  outline: none;
  background: transparent;
  color: var(--mall-ink);
  font: inherit;
  font-size: 14px;
}
.nav-search input::placeholder {
  color: var(--mall-muted);
}
.nav-search kbd {
  flex: none;
  padding: 1px 5px;
  border: 1px solid var(--mall-border-muted);
  border-radius: 4px;
  background: var(--mall-surface);
  color: var(--mall-muted);
  font:
    12px ui-monospace,
    monospace;
}

.nav-actions {
  display: flex;
  flex: none;
  align-items: center;
  gap: 9px;
}
.assistant-link {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  min-width: 34px;
  height: 34px;
  border-radius: 8px;
  font-size: 14px;
  font-weight: 650;
  color: var(--mall-accent);
}
.assistant-link svg { width: 19px; height: 19px; }
.assistant-link:hover, .assistant-link.router-link-active { background: var(--mall-tint); }
@media (max-width: 1280px) {
  .assistant-link span { display: none; }
  .nav-inner, .main-nav { gap: 12px; }
  .nav-actions { gap: 4px; }
}
@media (max-width: 1090px) {
  .nav-search kbd, .action-divider { display: none; }
  .nav-search { min-width: 105px; }
  .icon-link { width: 30px; }
}
@media (max-width: 399px) {
  .commerce-nav .order-link { padding: 0 3px; font-size: 12px; }
  .commerce-nav .nav-actions { gap: 0; }
}
.icon-link {
  position: relative;
  display: grid;
  width: 36px;
  height: 36px;
  place-items: center;
  border-radius: 8px;
  color: var(--mall-ink);
}
.icon-link svg {
  width: 20px;
  height: 20px;
}
.icon-link:hover {
  background: var(--mall-tint);
  color: var(--mall-accent);
}
.action-divider {
  width: 1px;
  height: 20px;
  margin: 0 4px;
  background: var(--mall-border);
}
.login-link,
.register-link {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 35px;
  padding: 0 13px;
  border-radius: 8px;
  font-size: 14px;
  font-weight: 650;
  white-space: nowrap;
}
.login-link:hover {
  color: var(--mall-accent);
  background: var(--mall-tint);
}
.register-link {
  border: 1px solid var(--mall-action-border);
  background: var(--mall-action);
  color: var(--mall-on-action);
}
.register-link:hover {
  background: var(--mall-action-hover);
}
.cart-count {
  position: absolute;
  top: 0;
  right: -1px;
  min-width: 16px;
  padding: 1px 3px;
  border-radius: 9px;
  background: var(--mall-action);
  color: var(--mall-on-action);
  font-size: 10px;
  font-weight: 700;
  text-align: center;
}
.demo-customer {
  padding: 5px 6px;
  border-radius: 6px;
  background: var(--mall-success-tint);
  color: var(--mall-success-text);
  font-size: 12px;
  white-space: nowrap;
}
.order-link {
  display: inline-flex;
  align-items: center;
  min-height: 34px;
  padding: 0 10px;
  border: 1px solid var(--mall-border-muted);
  border-radius: 7px;
  color: var(--mall-ink);
  font-size: 14px;
  font-weight: 650;
  white-space: nowrap;
}
.order-link:hover,
.order-link--active {
  border-color: var(--mall-accent-border);
  background: var(--mall-tint);
  color: var(--mall-accent);
}

@media (max-width: 1110px) {
  .nav-inner {
    gap: 13px;
  }
  .main-nav {
    gap: 13px;
  }
  .nav-actions {
    gap: 5px;
  }
  .order-link {
    padding-inline: 7px;
  }
}

@media (min-width: 960px) and (max-width: 1039px) {
  .nav-inner, .main-nav { gap: 8px; }
  .store-brand { font-size: 21px; gap: 6px; }
  .nav-actions { gap: 2px; }
  .icon-link, .assistant-link { width: 30px; min-width: 30px; }
  .register-link, .login-link { padding-inline: 8px; }
  .nav-search { min-width: 90px; }
}
@media (max-width: 959px) {
  .site-header.commerce-nav {
    height: 54px;
  }
  .commerce-nav .announcement,
  .commerce-nav .main-nav,
  .commerce-nav .nav-search,
  .commerce-nav .icon-link:not(.cart-link),
  .commerce-nav .action-divider,
  .commerce-nav .login-link,
  .commerce-nav .register-link {
    display: none;
  }
  .commerce-nav .nav-inner {
    justify-content: space-between;
    gap: 8px;
    height: 53px;
  }
  .commerce-nav .store-brand {
    gap: 7px;
    font-size: 20px;
  }
  .commerce-nav .brand-icon {
    width: 28px;
    height: 28px;
  }
  .commerce-nav .demo-customer {
    padding-inline: 4px;
  }
  .commerce-nav .brand-icon svg {
    width: 17px;
    height: 17px;
  }
}
@media (max-width: 349px) {
  .commerce-nav .store-brand { font-size: 17px; gap: 3px; }
  .commerce-nav .icon-link, .commerce-nav .assistant-link { min-width: 28px; width: 28px; }
  .commerce-nav .demo-customer { padding-inline: 1px; }
}
</style>
