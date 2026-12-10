<script setup lang="ts">
import { isAxiosError } from 'axios'
import dayjs from 'dayjs'
import { onMounted, onUnmounted, ref } from 'vue'
import { ElButton, ElDialog, ElForm, ElFormItem, ElInput } from 'element-plus'
import 'element-plus/es/components/button/style/css'
import 'element-plus/es/components/dialog/style/css'
import 'element-plus/es/components/form/style/css'
import 'element-plus/es/components/form-item/style/css'
import 'element-plus/es/components/input/style/css'
import { errorText, http } from '@/api/http'
import CopyValueButton from '@/components/storefront/CopyValueButton.vue'

interface Shipping { carrier: string; trackingNumber: string }
interface Shipment extends Shipping { shippedAt: number }

const props = defineProps<{ orderId: string; mode: 'ship' | 'view' }>()
const emit = defineEmits<{ close: []; saved: [] }>()
const endpoint = '/operations/orders/' + encodeURIComponent(props.orderId)
const abort = new AbortController()
const carrier = ref('')
const trackingNumber = ref('')
const shipment = ref<Shipment>()
const pending = ref<Shipping>()
const loading = ref(false)
const missing = ref(false)
const error = ref('')

async function load() {
  loading.value = true
  error.value = ''
  missing.value = false
  try {
    shipment.value = (await http.get<Shipment>(endpoint + '/shipment', { signal: abort.signal })).data
  } catch (e: unknown) {
    if (isAxiosError(e) && e.response?.status === 404) missing.value = true
    else error.value = errorText(e)
  } finally {
    loading.value = false
  }
}

async function save() {
  if (loading.value) return
  const body = pending.value ?? { carrier: carrier.value.trim(), trackingNumber: trackingNumber.value.trim() }
  if (!body.carrier || !/^[a-zA-Z0-9][a-zA-Z0-9-]{0,79}$/.test(body.trackingNumber)) {
    error.value = '请填写物流公司。运单号须由字母、数字和连字符组成，并以字母或数字开头。'
    return
  }
  pending.value = body
  loading.value = true
  error.value = ''
  try {
    await http.post(endpoint + '/ship', body, { signal: abort.signal })
    emit('saved')
  } catch (e: unknown) {
    const status = isAxiosError(e) ? e.response?.status : undefined
    if (status !== undefined && status >= 400 && status < 500 && status !== 408 && status !== 429) {
      pending.value = undefined
    }
    error.value = errorText(e)
  } finally {
    loading.value = false
  }
}

onMounted(() => { if (props.mode === 'view') void load() })
onUnmounted(() => abort.abort())
</script>

<template>
  <ElDialog :model-value="true" :title="mode === 'ship' ? '录入物流并发货' : '查看物流'"
    width="min(520px, calc(100vw - 28px))" :close-on-click-modal="false" :close-on-press-escape="!loading"
    :show-close="!loading" @close="emit('close')">
    <p v-if="error" role="alert">{{ error }}</p>
    <ElForm v-if="mode === 'ship'" label-width="86px" :disabled="loading || !!pending" @submit.prevent="save">
      <ElFormItem label="物流公司"><ElInput v-model="carrier" aria-label="物流公司" maxlength="64" /></ElFormItem>
      <ElFormItem label="运单号"><ElInput v-model="trackingNumber" aria-label="运单号" maxlength="80" /></ElFormItem>
    </ElForm>
    <template v-else>
      <p v-if="loading" role="status">正在读取物流…</p>
      <dl v-else-if="shipment" class="shipment-details">
        <dt>物流公司</dt><dd>{{ shipment.carrier }}</dd>
        <dt>运单号</dt>
        <dd class="tracking-number">
          <span>{{ shipment.trackingNumber }}</span>
          <CopyValueButton :value="shipment.trackingNumber" label="复制运单号" />
        </dd>
        <dt>发货时间</dt><dd>{{ dayjs(shipment.shippedAt).format('YYYY-MM-DD HH:mm') }}</dd>
      </dl>
      <p v-else-if="missing">此订单没有录入物流信息。</p>
      <ElButton v-else-if="error" @click="load">重新读取</ElButton>
    </template>
    <p v-if="mode === 'ship' && pending && !loading" role="status">发货结果待确认，重试将沿用原运单。</p>
    <template #footer>
      <ElButton :disabled="loading" @click="emit('close')">关闭</ElButton>
      <ElButton v-if="mode === 'ship'" type="primary" :loading="loading" @click="save">
        {{ pending ? '重试发货' : '确认发货' }}
      </ElButton>
    </template>
  </ElDialog>
</template>

<style scoped>
.shipment-details { display: grid; grid-template-columns: 86px minmax(0, 1fr); gap: 10px; }
.shipment-details dd { margin: 0; overflow-wrap: anywhere; }
.tracking-number { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
</style>
