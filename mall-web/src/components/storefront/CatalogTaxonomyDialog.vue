<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { ElButton, ElDialog, ElInput, ElInputNumber, ElOption, ElSelect, ElTag } from 'element-plus'
import 'element-plus/es/components/button/style/css'
import 'element-plus/es/components/dialog/style/css'
import 'element-plus/es/components/input/style/css'
import 'element-plus/es/components/input-number/style/css'
import 'element-plus/es/components/option/style/css'
import 'element-plus/es/components/select/style/css'
import 'element-plus/es/components/tag/style/css'
import { errorText, http } from '@/api/http'

interface Item {
  id: string
  parentId: string | null
  name: string
  sortNo: number
  active: boolean
  version: string
}

interface Draft {
  name: string
  parentId: string
  sortNo: number | undefined
  active: boolean
  original?: Item
}

interface Revision {
  version: string
  name: string
  sortNo: number
  active: boolean
  actorId: string
  createdAt: number
}

const emit = defineEmits<{
  close: []
  products: [filter: { kind: 'category' | 'brand'; id: string; name: string }]
}>()
const base = '/operations/taxonomy'
const abort = new AbortController()
const kind = ref<'categories' | 'brands'>('categories')
const isCategory = computed(() => kind.value === 'categories')
const label = computed(() => isCategory.value ? '二级分类' : '品牌')
const roots = ref<{ id: string; label: string }[]>([])
const rows = ref<Item[]>([])
const draft = ref<Draft>()
const loading = ref(false)
const loadingOptions = ref(false)
const saving = ref(false)
const error = ref('')
const optionsError = ref('')
const notice = ref('')
const keyword = ref('')
const applied = ref('')
const after = ref<string | null>(null)
const next = ref<string | null>(null)
const previous = ref<(string | null)[]>([])
const historyItem = ref<Item>()
const revisions = ref<Revision[]>([])
const beforeRevision = ref<string | null>(null)
const dateFormat = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' })
const maxSort = 9_000_000_000_000_000

async function loadRoots() {
  loadingOptions.value = true
  optionsError.value = ''
  try {
    const { data } = await http.get<{ categories: { id: string; parentId: string | null; label: string }[] }>(
      base + '/options', { signal: abort.signal },
    )
    roots.value = data.categories.filter(c => c.parentId === null)
  } catch (e: unknown) {
    optionsError.value = errorText(e)
  } finally {
    loadingOptions.value = false
  }
}

async function loadPage(cursor: string | null) {
  loading.value = true
  error.value = ''
  try {
    const { data } = await http.get<{ items: Item[]; next: string | null }>(base + '/' + kind.value, {
      params: { after: cursor ?? undefined, keyword: applied.value || undefined }, signal: abort.signal,
    })
    rows.value = data.items
    next.value = data.next
    after.value = cursor
    return true
  } catch (e: unknown) {
    error.value = errorText(e)
    return false
  } finally {
    loading.value = false
  }
}

function restart() {
  rows.value = []
  next.value = null
  previous.value = []
  after.value = null
  applied.value = keyword.value.trim()
  return loadPage(null)
}

function search() {
  if (!loading.value) void restart()
}

function changeKind(value: typeof kind.value) {
  if (value === kind.value || loading.value || saving.value) return
  kind.value = value
  draft.value = undefined
  keyword.value = ''
  notice.value = ''
  void restart()
}

async function navigate(forward: boolean) {
  if (loading.value || saving.value) return
  const cursor = forward ? next.value : previous.value.at(-1)
  if (cursor === undefined || (forward && cursor === null)) return
  const from = after.value
  if (!(await loadPage(cursor))) return
  if (forward) previous.value.push(from)
  else previous.value.pop()
}

function edit(row?: Item) {
  error.value = ''
  notice.value = ''
  draft.value = { name: row?.name ?? '', parentId: row?.parentId ?? '', sortNo: row?.sortNo ?? 0,
    active: row?.active ?? true, original: row }
}

async function loadHistory(more = false) {
  const id = historyItem.value?.id
  if (!id || loading.value || (more && beforeRevision.value === null)) return
  loading.value = true
  error.value = ''
  try {
    const { data } = await http.get<{ entries: Revision[]; next: string | null }>(
      base + '/' + kind.value + '/' + encodeURIComponent(id) + '/history', {
        params: { before: more ? beforeRevision.value : undefined }, signal: abort.signal,
      },
    )
    revisions.value = more ? [...revisions.value, ...data.entries] : data.entries
    beforeRevision.value = data.next
  } catch (e: unknown) {
    error.value = errorText(e)
  } finally {
    loading.value = false
  }
}

function viewHistory(row: Item) {
  historyItem.value = row
  revisions.value = []
  beforeRevision.value = null
  notice.value = ''
  void loadHistory()
}

async function save() {
  const form = draft.value
  if (!form || saving.value || loading.value) return
  const name = form.name.trim()
  const sortNo = form.sortNo
  if (!name || sortNo === undefined || !Number.isSafeInteger(sortNo) || sortNo < 0 || sortNo > maxSort) {
    error.value = '请填写名称和有效的展示顺序。'
    return
  }
  if (isCategory.value && !form.original && !form.parentId) {
    error.value = '请选择一级分类。'
    return
  }
  saving.value = true
  error.value = ''
  notice.value = ''
  try {
    const endpoint = base + '/' + kind.value
    const config = { signal: abort.signal }
    const { data } = form.original
      ? await http.put<Item>(endpoint + '/' + encodeURIComponent(form.original.id),
        { name, sortNo, version: form.original.version, active: form.active }, config)
      : await http.post<Item>(endpoint, { name, sortNo, parentId: form.parentId || null }, config)
    draft.value = undefined
    notice.value = '已保存「' + data.name + '」。'
    keyword.value = data.name
    await restart()
  } catch (e: unknown) {
    error.value = errorText(e)
  } finally {
    saving.value = false
  }
}

onMounted(() => { void loadRoots(); void loadPage(null) })
onUnmounted(() => abort.abort())
</script>

<template>
  <ElDialog :model-value="true" title="分类与品牌" width="min(680px, calc(100vw - 28px))"
    :close-on-click-modal="false" :show-close="!saving" :close-on-press-escape="!saving"
    @update:model-value="value => { if (!value && !saving) emit('close') }">
    <div class="taxonomy-actions" role="group" aria-label="管理项目">
      <ElButton :type="isCategory ? 'primary' : 'default'" :aria-pressed="isCategory"
        :disabled="loading || saving || !!draft || !!historyItem" @click="changeKind('categories')">商品分类</ElButton>
      <ElButton :type="isCategory ? 'default' : 'primary'" :aria-pressed="!isCategory"
        :disabled="loading || saving || !!draft || !!historyItem" @click="changeKind('brands')">品牌</ElButton>
    </div>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="notice" role="status">{{ notice }}</p>
    <section v-if="historyItem" aria-label="词条修改记录">
      <div class="taxonomy-actions">
        <strong>{{ historyItem.name }}的修改记录</strong>
        <ElButton size="small" :disabled="loading" @click="historyItem = undefined; error = ''">返回列表</ElButton>
        <ElButton v-if="error" size="small" :disabled="loading" @click="loadHistory()">重新加载记录</ElButton>
      </div>
      <p v-if="loading" role="status">正在加载记录…</p>
      <p v-else-if="!revisions.length && !error">暂无修改记录。</p>
      <ul v-if="revisions.length" class="taxonomy-items">
        <li v-for="revision in revisions" :key="revision.version">
          <span>
            <strong>{{ revision.name }}</strong>
            <span class="taxonomy-parent">
              {{ dateFormat.format(revision.createdAt) }} · 操作人 {{ revision.actorId }}
              <template v-if="isCategory"> · 顺序 {{ revision.sortNo }}</template>
            </span>
          </span>
          <ElTag :type="revision.active ? 'success' : 'info'">{{ revision.active ? '启用' : '停用' }}</ElTag>
        </li>
      </ul>
      <ElButton v-if="beforeRevision !== null" size="small" :disabled="loading" @click="loadHistory(true)">加载更早记录</ElButton>
    </section>
    <form v-else-if="draft" class="taxonomy-edit" @submit.prevent="save">
      <label for="taxonomy-name">{{ label }}名称</label>
      <ElInput id="taxonomy-name" v-model="draft.name" maxlength="80" :disabled="saving" />
      <template v-if="isCategory">
        <template v-if="!draft.original">
          <label for="taxonomy-parent">一级分类</label>
          <ElSelect id="taxonomy-parent" v-model="draft.parentId" filterable :loading="loadingOptions" :disabled="saving">
            <ElOption v-for="root in roots" :key="root.id" :value="root.id" :label="root.label" />
          </ElSelect>
          <p v-if="optionsError" role="alert">{{ optionsError }} <ElButton link @click="loadRoots">重试</ElButton></p>
        </template>
        <label for="taxonomy-sort">展示顺序</label>
        <ElInputNumber id="taxonomy-sort" v-model="draft.sortNo" :disabled="saving" :min="0" :max="maxSort" :controls="false" />
      </template>
      <label v-if="draft.original"><input v-model="draft.active" type="checkbox" :disabled="saving" /> 启用{{ label }}</label>
      <div class="taxonomy-actions">
        <ElButton :disabled="saving" @click="draft = undefined; void loadPage(after)">返回列表</ElButton>
        <ElButton type="primary" native-type="submit" :loading="saving">保存{{ label }}</ElButton>
      </div>
    </form>
    <template v-else>
      <form class="taxonomy-actions" @submit.prevent="search">
        <ElInput v-model="keyword" maxlength="80" aria-label="按名称筛选" placeholder="按名称筛选" />
        <ElButton native-type="submit" :disabled="loading">筛选</ElButton>
        <ElButton :disabled="loading" @click="edit()">新增{{ label }}</ElButton>
      </form>
      <p v-if="loading" role="status">正在加载…</p>
      <p v-else-if="!rows.length && !error">没有符合条件的记录。</p>
      <ul v-if="rows.length" class="taxonomy-items">
        <li v-for="row in rows" :key="row.id">
          <span>
            <strong>{{ row.name }}</strong>
            <span v-if="isCategory && row.parentId" class="taxonomy-parent">
              {{ roots.find(root => root.id === row.parentId)?.label ?? row.parentId }} · 顺序 {{ row.sortNo }}
            </span>
          </span>
          <ElTag v-if="isCategory && !row.parentId" type="info">一级分类</ElTag>
          <ElTag v-else :type="row.active ? 'success' : 'info'">{{ row.active ? '启用' : '停用' }}</ElTag>
          <div v-if="!isCategory || row.parentId" class="taxonomy-item-actions">
            <ElButton size="small" :disabled="loading" @click="edit(row)">编辑</ElButton>
            <ElButton size="small" :disabled="loading" @click="viewHistory(row)">修改记录</ElButton>
            <ElButton size="small" :disabled="loading" @click="emit('products', {
              kind: isCategory ? 'category' : 'brand', id: row.id, name: row.name,
            })">查看关联商品</ElButton>
          </div>
        </li>
      </ul>
      <div v-if="previous.length || next" class="taxonomy-actions" aria-label="分类与品牌分页">
        <ElButton size="small" :disabled="!previous.length || loading" @click="navigate(false)">上一页</ElButton>
        <ElButton size="small" :disabled="!next || loading" @click="navigate(true)">下一页</ElButton>
      </div>
    </template>
    <template #footer><ElButton :disabled="saving" @click="emit('close')">关闭</ElButton></template>
  </ElDialog>
</template>

<style scoped>
.taxonomy-actions { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-block: 10px; }
.taxonomy-item-actions { display: flex; flex-wrap: wrap; gap: 8px; }
.taxonomy-actions :deep(.el-button + .el-button), .taxonomy-item-actions :deep(.el-button + .el-button) { margin-left: 0; }
.taxonomy-actions :deep(.el-input) { flex: 1 1 160px; }
.taxonomy-edit { display: grid; gap: 8px; max-width: 430px; margin-top: 16px; }
.taxonomy-items { list-style: none; margin: 0; padding: 0; }
.taxonomy-items li { display: grid; grid-template-columns: minmax(0, 1fr) auto auto; gap: 8px; align-items: center;
  padding: 10px 0; border-bottom: 1px solid var(--mall-border-muted); }
.taxonomy-items strong { overflow-wrap: anywhere; }
.taxonomy-parent { display: block; font-size: 0.85rem; overflow-wrap: anywhere; }
@media (max-width: 520px) {
  .taxonomy-items li { grid-template-columns: minmax(0, 1fr) auto; }
  .taxonomy-item-actions { grid-column: 1 / -1; }
}
</style>
