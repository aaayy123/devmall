<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import HomeCarousel from '@/components/storefront/HomeCarousel.vue'
import ProductIllustration from '@/components/storefront/ProductIllustration.vue'
import StoreIcon from '@/components/storefront/StoreIcon.vue'
import ProductActions from '@/components/storefront/ProductActions.vue'
import CompareToggle from '@/components/storefront/CompareToggle.vue'
import CompareDrawer from '@/components/storefront/CompareDrawer.vue'
import SearchAlternatives from '@/components/storefront/SearchAlternatives.vue'
import ShopTag from '@/components/storefront/ShopTag.vue'
import { errorText } from '@/api/http'
import { catalogParams } from '@/data/catalogSearch'
import { brands, browseProducts, categories, findShop, priceLabel, type DemoProduct } from '@/data/storefront'

const route = useRoute()
const router=useRouter()
const catalog = { name: 'home', hash: '#catalog' } as const

const selectedCategory = computed(() =>
  categories.find((category) => category.id === route.query.category),
)
const search = computed(() => catalogParams(route.query))
const keyword = computed(() => search.value.q)
const onlyNew = computed(() => search.value.recent)
const selectedShop = computed(() => findShop(route.query.shop))
const filtered = computed(() =>
  Boolean(selectedCategory.value || keyword.value || onlyNew.value || selectedShop.value ||
    route.query.brand || route.query.minCents || route.query.maxCents || route.query.sort),
)

const title = computed(() => {
  if (keyword.value) return '商品搜索'
  if (selectedShop.value) return selectedShop.value.name
  if (selectedCategory.value) return selectedCategory.value.label
  if (onlyNew.value) return '新品上架'
  if (route.hash === '#catalog') return '全部商品'
  return '精选好物'
})

const products = ref<DemoProduct[]>([])
const nextCursor = ref<string | null>(null)
const error = ref('')
const loading = ref(false)
const filterError=ref('')
const filters=reactive({brand:'',min:'',max:'',sort:'new'})
let request = 0
function cents(value:string){
  const amount=value.trim()
  if(!amount)return undefined
  if(!/^\d{1,9}(\.\d{1,2})?$/.test(amount)) throw new Error('请输入有效价格，最多两位小数。')
  const [yuan,part='']=amount.split('.')
  return String(Number(yuan)*100+Number(part.padEnd(2,'0')))
}
function applyFilters(){
  try{
    const minCents=cents(filters.min), maxCents=cents(filters.max)
    if(minCents!=null&&maxCents!=null&&Number(minCents)>Number(maxCents)) throw new Error('最低价不能高于最高价。')
    filterError.value=''
    void router.push({...catalog,query:{...route.query,brand:filters.brand||undefined,minCents,maxCents,
      sort:filters.sort==='new'?undefined:filters.sort}})
  }catch(e:unknown){filterError.value=e instanceof Error?e.message:'请检查价格筛选。'}
}
async function loadPage(more=false){
  if(more && (loading.value || !nextCursor.value)) return
  const current=++request
  const before=more?nextCursor.value??undefined:undefined
  error.value=''
  loading.value=true
  if(!more){products.value=[];nextCursor.value=null}
  try {
    const page=await browseProducts({ ...search.value, before })
    if(current===request){products.value=more?[...products.value,...page.items]:page.items;nextCursor.value=page.nextCursor}
  }catch(e:unknown){if(current===request) error.value=errorText(e)}
  finally{if(current===request) loading.value=false}
}
watch(()=>route.query,()=>{
  filters.brand=search.value.brand??''
  filters.sort=search.value.sort??'new'
  filters.min=typeof route.query.minCents==='string'?String(Number(route.query.minCents)/100):''
  filters.max=typeof route.query.maxCents==='string'?String(Number(route.query.maxCents)/100):''
  void loadPage()
},{immediate:true})
</script>

<template>
  <div class="store-container home">
    <div class="home-feature">
      <nav class="category-rail" aria-labelledby="home-category-title">
        <div class="rail-heading">
          <p id="home-category-title">商品分类</p>
          <span>按你的需要开始逛</span>
        </div>
        <ul class="rail-list">
          <li v-for="category in categories" :key="category.id">
            <RouterLink
              :to="{ ...catalog, query: { category: category.id } }"
              class="category-tile"
              :class="{ selected: selectedCategory?.id === category.id }"
              :aria-current="selectedCategory?.id === category.id ? 'location' : undefined"
              aria-current-value="false"
            >
              <span class="tile-icon"><StoreIcon :name="category.icon" /></span>
              <span>
                <strong>{{ category.label }}</strong>
                <small>{{ category.description }}</small>
              </span>
            </RouterLink>
          </li>
        </ul>
        <RouterLink :to="catalog" class="rail-all">查看全部商品</RouterLink>
      </nav>
      <HomeCarousel />
    </div>

    <section id="catalog" class="catalog" aria-labelledby="catalog-title">
      <div class="catalog-heading">
        <div>
          <h2 id="catalog-title">{{ title }}</h2>
          <p v-if="keyword" class="catalog-subtitle">
            「{{ keyword }}」已展示 {{ products.length }} 件商品
          </p>
          <p v-else class="catalog-subtitle">
            {{
              filtered
                ? `已展示 ${products.length} 件商品`
                : '从声音、桌面到随身装备，挑一件喜欢的。'
            }}
          </p>
        </div>
        <RouterLink v-if="filtered" :to="catalog" class="catalog-reset">清除筛选</RouterLink>
        <span v-else class="modest-badge">商城商品</span>
      </div>
      <form class="catalog-filters" @submit.prevent="applyFilters">
        <label>品牌 <select v-model="filters.brand"><option value="">全部品牌</option><option v-for="b in brands" :key="b.id" :value="b.id">{{ b.name }}</option></select></label>
        <label>最低价（元） <input v-model="filters.min" inputmode="decimal" maxlength="12"/></label>
        <label>最高价（元） <input v-model="filters.max" inputmode="decimal" maxlength="12"/></label>
        <label>排序 <select v-model="filters.sort"><option value="new">最新商品</option><option value="price_asc">价格升序</option><option value="price_desc">价格降序</option></select></label>
        <button class="demo-btn" type="submit">应用筛选</button>
        <span v-if="filterError" role="alert">{{ filterError }}</span>
      </form>

      <p v-if="error" class="empty-result" role="alert">{{ error }} <button class="demo-btn" @click="loadPage(Boolean(nextCursor))">重试</button></p>
      <p v-if="loading && !products.length" class="empty-result" role="status">正在加载商品…</p>
      <ul v-if="products.length" class="product-grid" aria-label="商品" aria-live="polite">
        <li v-for="product in products" :key="product.id" class="product-card">
          <div class="product-image" :class="`image-${product.art}`">
            <ProductIllustration :art="product.art" />
            <span v-if="product.isNew" class="product-tag">新品</span>
          </div>
          <div class="product-copy">
            <h3><RouterLink :to="{name:'product-detail',params:{id:product.id},query:{sku:product.skuId}}">{{ product.name }}</RouterLink></h3>
            <p>{{ product.description }}</p>
            <div class="product-meta">
              <span class="price">{{ priceLabel(product.price) }}</span>
              <ShopTag :shop-id="product.shopId" />
            </div>
            <ProductActions :product="product" />
            <CompareToggle :product="product" />
          </div>
        </li>
      </ul>
      <SearchAlternatives v-else-if="!loading && !error" :key="route.fullPath" :query="route.query" class="empty-result" />
      <p v-if="nextCursor" class="catalog-pager">
        <button type="button" class="demo-btn" :disabled="loading" @click="loadPage(true)">{{ loading ? '正在加载…' : '加载更多商品' }}</button>
      </p>
    </section>
    <CompareDrawer />
  </div>
</template>

<style scoped lang="less">
.home {
  padding-top: 26px;
}
.catalog-pager { text-align: center; padding: 18px 0; }
.catalog-filters { display:flex; gap:12px; align-items:center; flex-wrap:wrap; margin-bottom:15px; }
.catalog-filters input,.catalog-filters select { width:auto; max-width:120px; border:1px solid var(--mall-border); background:var(--mall-surface); color:inherit; border-radius:6px; padding:6px; }
.home-feature {
  display: grid;
  grid-template-columns: clamp(206px, 19vw, 248px) minmax(0, 1fr);
  align-items: stretch;
  gap: 17px;
}
.category-rail {
  display: grid;
  grid-template-rows: auto 1fr auto;
  padding: 17px 13px 13px;
  border: 1px solid var(--mall-border);
  border-radius: 16px;
  background: var(--mall-surface);
}
.rail-heading {
  margin: 0 9px 11px;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--mall-border-muted);
}
.rail-heading p {
  margin: 0;
  font-size: 17px;
  font-weight: 780;
}
.rail-heading span {
  display: block;
  margin-top: 4px;
  color: var(--mall-muted);
  font-size: 13px;
}
.rail-list {
  display: grid;
  align-content: center;
  gap: 3px;
  margin: 0;
  padding: 0;
  list-style: none;
}
.category-tile {
  display: flex;
  min-height: 55px;
  align-items: center;
  gap: 10px;
  padding: 6px 8px;
  border: 1px solid transparent;
  border-radius: 9px;
  transition:
    background-color 0.18s,
    border-color 0.18s;
}
.category-tile:hover,
.category-tile.selected {
  border-color: var(--mall-accent-border);
  background: var(--mall-tint);
}
.tile-icon {
  display: grid;
  flex: none;
  width: 34px;
  height: 34px;
  place-items: center;
  border-radius: 8px;
  background: var(--mall-canvas);
  color: var(--mall-muted);
}
.tile-icon svg {
  width: 19px;
  height: 19px;
}
.category-tile:hover .tile-icon,
.category-tile.selected .tile-icon {
  background: var(--mall-surface);
  color: var(--mall-accent);
}
.category-tile strong,
.category-tile small {
  display: block;
}
.category-tile strong {
  font-size: 14px;
  font-weight: 730;
}
.category-tile small {
  margin-top: 2px;
  color: var(--mall-muted);
  font-size: 12px;
}
.rail-all {
  margin-top: 11px;
  padding: 8px;
  border: 1px solid var(--mall-border-muted);
  border-radius: 8px;
  background: var(--mall-canvas);
  color: var(--mall-accent);
  font-size: 14px;
  font-weight: 650;
  text-align: center;
}
.rail-all:hover {
  border-color: var(--mall-accent-border);
  background: var(--mall-tint);
}

.catalog {
  min-height: 220px;
  margin-top: 31px;
}
.catalog-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  margin-bottom: 15px;
}
.catalog-heading h2 {
  margin: 0;
  color: var(--mall-ink);
  font-size: 28px;
  font-weight: 800;
  letter-spacing: -0.035em;
}
.catalog-subtitle {
  margin: 5px 0 0;
  color: var(--mall-muted);
  font-size: 14px;
}
.modest-badge,
.catalog-reset {
  flex: none;
  padding: 5px 10px;
  border: 1px solid var(--mall-border);
  border-radius: 6px;
  background: var(--mall-surface);
  color: var(--mall-muted);
  font-size: 13px;
}
.catalog-reset:hover {
  border-color: var(--mall-accent-border);
  color: var(--mall-accent);
}
.product-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
  margin: 0;
  padding: 0;
  list-style: none;
}
.product-card {
  overflow: hidden;
  border: 1px solid var(--mall-border);
  border-radius: 13px;
  background: var(--mall-surface);
}
.product-image {
  position: relative;
  display: grid;
  height: clamp(150px, 14vw, 205px);
  overflow: hidden;
  place-items: center;
  background: radial-gradient(ellipse at 44% 40%, var(--mall-surface), var(--mall-canvas));
}
.product-image svg {
  width: 91%;
  height: 91%;
}
.image-headphones {
  background: radial-gradient(ellipse at 44% 40%, var(--mall-surface), #ebf8ee);
}
.product-tag {
  position: absolute;
  top: 11px;
  left: 11px;
  padding: 3px 7px;
  border-radius: 5px;
  background: var(--mall-success-tint);
  color: var(--mall-success-text);
  font-size: 12px;
  font-weight: 700;
}
.product-copy {
  padding: 15px 14px 16px;
}
.product-copy h3 {
  margin: 0;
  font-size: 15px;
  font-weight: 720;
}
.product-copy p {
  margin: 5px 0 10px;
  color: var(--mall-muted);
  font-size: 13px;
}
.product-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 7px;
  margin-bottom: 10px;
}
.price {
  color: var(--mall-ink);
  font-size: 19px;
  font-weight: 800;
}
.empty-result {
  min-height: 110px;
  margin: 0;
  padding: 32px 20px;
  border: 1px dashed var(--mall-border);
  border-radius: 12px;
  background: var(--mall-surface);
  color: var(--mall-muted);
  text-align: center;
}
</style>
