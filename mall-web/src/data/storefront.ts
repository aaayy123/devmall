import { reactive, ref } from 'vue'
import { errorText, http } from '@/api/http'

export type ProductArt = 'headphones' | 'keyboard' | 'watch' | 'speaker'
export type ShopId = string
interface Category { id: string; parentId?: string; label: string; description: string; icon: ProductArt }
interface Shop { id: string; name: string; initial: string; intro: string }
export interface DemoProduct {
  id: string
  skuId: string
  category: string
  shopId: string
  name: string
  description: string
  price: number
  imagePath?: string
  art: ProductArt
  isNew: boolean
  available: boolean
  spec: string
}
interface Incoming extends Omit<DemoProduct, 'price' | 'art'> { priceCents: number }
interface ProductPage { items: Incoming[]; nextCursor: string | null }
interface Banner { id: string; title: string; subtitle: string; imagePath: string; linkPath: string }
interface Brand { id:string; name:string }
interface Catalog { categories: Category[]; shops: Shop[]; brands:Brand[]; products: Incoming[]; banners: Banner[]; sandboxPayments: boolean }
export const categories = reactive<Category[]>([])
export const demoShops = reactive<Shop[]>([])
export const brands=reactive<Brand[]>([])
export const sampleProducts = reactive<DemoProduct[]>([])
const productsById = reactive(new Map<string, DemoProduct>())
export const banners = reactive<Banner[]>([])
export const catalogError = ref('')
export const sandboxPayments=ref(false)
export const catalogLoading = ref(false)
let task: Promise<void> | undefined
export function productView(row: Incoming): DemoProduct {
  const art = row.name.includes('耳机') ? 'headphones' : row.name.includes('键盘') ? 'keyboard' : 'speaker'
  return { ...row, price: row.priceCents / 100, art }
}
export async function browseProducts(query: {
  q?: string; category?: string; shop?: string; brand?: string; minCents?:string; maxCents?:string;
  sort?:string; recent?: boolean; before?: string; limit?: number
}) {
  const { data } = await http.get<ProductPage>('/catalog/products', { params: query })
  const items = data.items.map(productView)
  for (const item of items) productsById.set(item.id, item)
  return { items, nextCursor: data.nextCursor }
}
export async function lookupProduct(id: string, sku?: string) {
  const { data } = await http.get<Incoming[]>('/catalog/products/'+encodeURIComponent(id))
  const rows = data.map(productView)
  if(rows[0]) productsById.set(id, rows[0])
  return sku ? rows.find((p)=>p.skuId===sku) : rows[0]
}
export function loadCatalog() {
  if (task) return task
  catalogLoading.value = true
  catalogError.value = ''
  const icons: ProductArt[] = ['headphones', 'keyboard', 'watch', 'speaker']
  task = http.get<Catalog>('/catalog').then(({ data }) => {
    categories.splice(0, categories.length, ...data.categories.filter((c) => c.parentId).map((c, i) => ({
      ...c, icon: icons[i % icons.length] ?? 'speaker', description: '浏览分类商品',
    })))
    demoShops.splice(0, demoShops.length, ...data.shops.map((s) => ({ ...s, initial: s.name.slice(0, 1), intro: '查看本店在售商品' })))
    brands.splice(0,brands.length,...data.brands)
    const products = data.products.map(productView)
    sampleProducts.splice(0, sampleProducts.length, ...products)
    for (const product of products) productsById.set(product.id, product)
    sandboxPayments.value=data.sandboxPayments
    banners.splice(0, banners.length, ...data.banners)
  }).catch((e: unknown) => { catalogError.value = errorText(e) }).finally(() => {
    catalogLoading.value = false
    task = undefined
  })
  return task
}
export function findShop(id: unknown) { return demoShops.find((s) => s.id === id) }
export function shopName(id: ShopId) { return findShop(id)?.name ?? '店铺' }
export function findProduct(id: unknown) { return typeof id==='string' ? productsById.get(id) : undefined }
const currency = new Intl.NumberFormat('zh-CN', { style: 'currency', currency: 'CNY', maximumFractionDigits: 2, minimumFractionDigits: 0 })
export function priceLabel(value: number) { return currency.format(value) }
