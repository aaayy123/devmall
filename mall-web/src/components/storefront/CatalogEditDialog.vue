<script setup lang="ts">
import { isAxiosError } from 'axios'
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import { ElButton, ElDialog, ElForm, ElFormItem, ElInput, ElInputNumber, ElOption, ElSelect } from 'element-plus'
import 'element-plus/es/components/button/style/css'
import 'element-plus/es/components/dialog/style/css'
import 'element-plus/es/components/form/style/css'
import 'element-plus/es/components/form-item/style/css'
import 'element-plus/es/components/input/style/css'
import 'element-plus/es/components/input-number/style/css'
import 'element-plus/es/components/option/style/css'
import 'element-plus/es/components/select/style/css'
import { errorText, http } from '@/api/http'

interface Category { id: string; parentId: string | null; label: string }
interface Brand { id: string; name: string }
interface Variant { id: string; spec: string; saleCents: number; listCents: number; enabled: boolean }
interface EditableVariant extends Omit<Variant, 'id' | 'saleCents' | 'listCents'> {
  rowKey: string
  id?: string
  saleCents: number | undefined
  listCents: number | undefined
}
interface Editor {
  id: string; version: string; status: number; categoryId: string; brandId: string | null
  name: string; summary: string; variants: Variant[]; nextSku: string | null
}

const props = defineProps<{ productId: string }>()
const emit = defineEmits<{ close: []; saved: [name: string] }>()
const endpoint = '/operations/products/' + encodeURIComponent(props.productId) + '/editor'
const abort = new AbortController()
const editor = ref<Editor>()
const categories = ref<Category[]>([])
const brands = ref<Brand[]>([])
const brand = ref('')
const rows = ref<EditableVariant[]>([])
const original = new Map<string, Variant>()
const busy = ref(false)
const conflict = ref(false)
const error = ref('')
const maxVariants = 30
const maxPriceCents = 100_000_000
let nextDraftRow = 0

const isDraft = computed(() => editor.value?.status === 0)
const variantLimitReached = computed(() => rows.value.length >= maxVariants || Boolean(editor.value?.nextSku))

const categoryOptions = computed(() => {
  const parents = new Map(categories.value.filter(c => c.parentId === null).map(c => [c.id, c.label]))
  return categories.value.flatMap(c => {
    const parent = c.parentId === null ? undefined : parents.get(c.parentId)
    return parent ? [{ id: c.id, label: `${parent} / ${c.label}` }] : []
  })
})

function addRows(variants: Variant[]) {
  for (const variant of variants) {
    original.set(variant.id, variant)
    rows.value.push({ ...variant, rowKey: variant.id })
  }
}

async function addDraftVariant() {
  if (!isDraft.value || variantLimitReached.value || busy.value || conflict.value) return
  const rowKey = `new-${++nextDraftRow}`
  rows.value.push({ rowKey, spec: '', saleCents: undefined, listCents: undefined, enabled: false })
  await nextTick()
  document.getElementById('edit-spec-' + rowKey)?.focus()
}

async function removeDraftVariant(row: EditableVariant, index: number) {
  if (!isDraft.value || row.id || busy.value || conflict.value) return
  rows.value.splice(index, 1)
  await nextTick()
  document.getElementById('edit-variant-add')?.focus()
}

async function loadEditor() {
  busy.value = true
  error.value = ''
  try {
    const [detail, catalog] = await Promise.all([
      http.get<Editor>(endpoint, { signal: abort.signal }),
      http.get<{ categories: Category[]; brands: Brand[] }>('/operations/taxonomy/options', { signal: abort.signal }),
    ])
    editor.value = detail.data
    brand.value = detail.data.brandId ?? ''
    categories.value = catalog.data.categories
    brands.value = catalog.data.brands
    rows.value = []
    original.clear()
    addRows(detail.data.variants)
    conflict.value = false
  } catch (e: unknown) {
    error.value = errorText(e)
  } finally {
    busy.value = false
  }
}

async function loadMore() {
  const current = editor.value
  if (!current?.nextSku || busy.value || conflict.value) return
  busy.value = true
  error.value = ''
  try {
    const { data } = await http.get<Editor>(endpoint, { params: { afterSku: current.nextSku }, signal: abort.signal })
    if (data.version !== current.version) {
      conflict.value = true
      error.value = '商品在其他地方已更新，请重新加载后再编辑。'
      return
    }
    addRows(data.variants)
    current.nextSku = data.nextSku
  } catch (e: unknown) {
    error.value = errorText(e)
  } finally {
    busy.value = false
  }
}

async function save() {
  const current = editor.value
  if (!current || busy.value || conflict.value) return
  if (!current.name.trim()) { error.value = '请输入商品名称。'; return }
  const variants: (Pick<Variant, 'saleCents' | 'listCents'> & { id?: string; spec?: string })[] = []
  for (const row of rows.value) {
    const { id, spec, saleCents, listCents } = row
    const old = id ? original.get(id) : undefined
    if (old && old.spec === spec && old.saleCents === saleCents && old.listCents === listCents) continue
    if ((isDraft.value && !spec.trim()) || saleCents === undefined || listCents === undefined
        || !Number.isSafeInteger(saleCents) || !Number.isSafeInteger(listCents)
        || saleCents < 1 || listCents < saleCents || listCents > maxPriceCents) {
      error.value = '请检查规格和价格，划线价须大于或等于售价。'
      return
    }
    variants.push({ id, spec: isDraft.value ? spec : undefined, saleCents, listCents })
  }
  if (variants.length > maxVariants) { error.value = '每次最多保存 30 项规格变动。'; return }
  busy.value = true
  error.value = ''
  try {
    await http.put(endpoint, {
      version: current.version, categoryId: current.categoryId, brandId: brand.value || null,
      name: current.name, summary: current.summary, variants,
    }, { signal: abort.signal })
    emit('saved', current.name.trim())
  } catch (e: unknown) {
    const code: unknown = isAxiosError(e) ? e.response?.data?.code : undefined
    conflict.value = code === 'CATALOG_EDIT_CONFLICT' || code === 'PRODUCT_NOT_DRAFT'
    error.value = errorText(e)
  } finally {
    busy.value = false
  }
}

onMounted(() => void loadEditor())
onUnmounted(() => abort.abort())
</script>

<template>
  <el-dialog :model-value="true" title="编辑商品" width="min(760px, calc(100vw - 28px))"
    :close-on-click-modal="false" :close-on-press-escape="!busy" :show-close="!busy" @close="emit('close')">
    <p v-if="error" role="alert">{{ error }}</p>
    <el-button v-if="conflict || (!editor && error)" :disabled="busy" @click="loadEditor">
      {{ conflict ? '重新加载并放弃本次修改' : '重新加载' }}
    </el-button>
    <p v-if="!editor && busy" role="status">正在读取商品…</p>
    <el-form v-if="editor" label-width="92px" :disabled="busy || conflict" @submit.prevent="save">
      <el-form-item label="商品名称"><el-input v-model="editor.name" aria-label="编辑商品名称" maxlength="128" /></el-form-item>
      <el-form-item label="商品简介"><el-input v-model="editor.summary" aria-label="编辑商品简介" maxlength="255" /></el-form-item>
      <el-form-item label="二级分类">
        <el-select v-model="editor.categoryId" aria-label="编辑商品分类" filterable>
          <el-option v-if="!categoryOptions.some(c => c.id === editor?.categoryId)" :value="editor.categoryId" label="当前分类（不可改选）" />
          <el-option v-for="c in categoryOptions" :key="c.id" :value="c.id" :label="c.label" />
        </el-select>
      </el-form-item>
      <el-form-item label="品牌">
        <el-select v-model="brand" aria-label="编辑商品品牌" filterable>
          <el-option value="" label="无品牌" />
          <el-option v-if="brand && !brands.some(b => b.id === brand)" :value="brand" label="当前品牌（不可改选）" />
          <el-option v-for="b in brands" :key="b.id" :value="b.id" :label="b.name" />
        </el-select>
      </el-form-item>
      <h3>规格与价格</h3>
      <p v-if="isDraft">新规格保存后，请在「设置初始库存」中填写数量。</p>
      <p v-else>已发布商品可以调价，规格名称只能在草稿时修改。</p>
      <p v-if="!rows.length">暂无规格。</p>
      <div v-for="(row, index) in rows" :key="row.rowKey" class="edit-variant" role="group"
        :aria-label="`${row.id ? '规格' : '新规格'} ${index + 1}`">
        <div>
          <template v-if="isDraft">
            <div class="edit-variant-name">
              <label :for="'edit-spec-' + row.rowKey">{{ row.id ? '规格名称' : '新规格名称' }}</label>
              <el-button v-if="!row.id" link :aria-label="`移除新规格 ${index + 1}`"
                @click="removeDraftVariant(row, index)">移除</el-button>
            </div>
            <el-input :id="'edit-spec-' + row.rowKey" v-model="row.spec" maxlength="128" />
          </template>
          <span v-else>{{ row.spec }}{{ row.enabled ? '' : '（禁售）' }}</span>
        </div>
        <div>
          <label :for="'edit-sale-' + row.rowKey">售价（分）</label>
          <el-input-number :id="'edit-sale-' + row.rowKey" v-model="row.saleCents" :min="1" :precision="0" :controls="false" />
        </div>
        <div>
          <label :for="'edit-list-' + row.rowKey">划线价（分）</label>
          <el-input-number :id="'edit-list-' + row.rowKey" v-model="row.listCents" :min="1" :precision="0" :controls="false" />
        </div>
      </div>
      <div class="edit-variant-actions">
        <el-button v-if="editor.nextSku" @click="loadMore">加载更多规格</el-button>
        <el-button v-if="isDraft" id="edit-variant-add" :disabled="variantLimitReached" @click="addDraftVariant">添加规格</el-button>
        <span v-if="isDraft && variantLimitReached">每个商品最多 {{ maxVariants }} 个规格。</span>
      </div>
    </el-form>
    <template #footer>
      <el-button :disabled="busy" @click="emit('close')">关闭</el-button>
      <el-button type="primary" :loading="busy" :disabled="!editor || conflict" @click="save">保存商品</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.edit-variant { display: grid; grid-template-columns: minmax(120px, 1fr) minmax(100px, 135px) minmax(100px, 135px); align-items: end; gap: 12px; padding: 10px 0; border-bottom: 1px solid var(--mall-border-muted); }
.edit-variant label { display: block; margin-bottom: 4px; }
.edit-variant-name, .edit-variant-actions { display: flex; align-items: center; gap: 12px; }
.edit-variant-name { justify-content: space-between; }
.edit-variant :deep(.el-input-number) { width: 100%; }
.edit-variant-actions { margin-top: 12px; flex-wrap: wrap; }
@media (max-width: 520px) {
  .edit-variant { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .edit-variant > :first-child { grid-column: 1 / -1; }
}
</style>
