<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { isAxiosError } from 'axios'
import { ElButton, ElDialog, ElInputNumber, ElTag } from 'element-plus'
import 'element-plus/es/components/button/style/css'
import 'element-plus/es/components/dialog/style/css'
import 'element-plus/es/components/input-number/style/css'
import 'element-plus/es/components/tag/style/css'
import { errorText, http } from '@/api/http'

const props=defineProps<{product:{id:string;name:string}}>()
const emit=defineEmits<{close:[]}>()
interface Sku {id:string;spec:string;initialQuantity:number|null}
const rows=ref<Sku[]>([])
const counts=ref<Record<string,number|undefined>>({})
const attempts=ref<Record<string,{key:string;quantity:number}>>({})
const loading=ref(false)
const saving=ref<string|null>(null)
const error=ref('')
const notice=ref('')
const base=()=>'/operations/products/'+encodeURIComponent(props.product.id)+'/draft-inventory'

async function load(){
  loading.value=true;error.value=''
  try{rows.value=(await http.get<Sku[]>(base())).data}
  catch(e:unknown){error.value=errorText(e)}
  finally{loading.value=false}
}
onMounted(()=>void load())

async function initialize(row:Sku){
  if(saving.value!==null)return
  error.value='';notice.value=''
  const amount=counts.value[row.id]
  let attempt=attempts.value[row.id]
  if(!attempt){
    if(amount===undefined||!Number.isSafeInteger(amount)||amount<1||amount>100_000){
      error.value='初始库存须为 1 到 100,000 之间的整数。';return
    }
    attempt={key:crypto.randomUUID(),quantity:amount}
    attempts.value[row.id]=attempt
  }
  saving.value=row.id
  try{
    const {data}=await http.post<{initialQuantity:number}>(`${base()}/${encodeURIComponent(row.id)}`,{quantity:attempt.quantity},{
      headers:{'Idempotency-Key':attempt.key,'X-Request-Nonce':crypto.randomUUID(),'X-Request-Time':Date.now()},
    })
    row.initialQuantity=data.initialQuantity
    delete attempts.value[row.id]
    notice.value='初始库存已保存，商品仍未上架。'
  }catch(e:unknown){
    const status=isAxiosError(e)?e.response?.status:undefined
    if(status===409){
      delete attempts.value[row.id]
      await load()
    }else if(status===400||status===403||status===404)delete attempts.value[row.id]
    error.value=errorText(e)+(attempts.value[row.id]?' 重试会使用原请求。':'')
  }finally{saving.value=null}
}
</script>

<template>
  <ElDialog :model-value="true" title="设置初始库存" width="600px" :show-close="!saving" :close-on-press-escape="!saving"
    :close-on-click-modal="false" @update:model-value="value=>{if(!value&&!saving)emit('close')}">
    <p>{{ product.name }} · 每个未上架规格只可设置一次。设置后仍不会公开销售。</p>
    <p v-if="notice" role="status">{{ notice }}</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="loading" aria-live="polite">正在读取规格库存…</p>
    <ElButton v-else-if="!rows.length&&error" @click="load">重新加载</ElButton>
    <article v-for="row in rows" :key="row.id" class="inventory-row">
      <strong>{{ row.spec }}</strong>
      <ElTag v-if="row.initialQuantity!==null" type="success">已初始化 {{ row.initialQuantity }} 件</ElTag>
      <form v-else @submit.prevent="initialize(row)">
        <ElInputNumber v-model="counts[row.id]" :aria-label="`${row.spec} 初始库存`" :min="1" :max="100_000" :precision="0"
          :disabled="!!saving||!!attempts[row.id]" />
        <ElButton native-type="submit" type="primary" :loading="saving===row.id" :disabled="!!saving&&saving!==row.id">
          {{ attempts[row.id]&&!saving?'重试保存':'保存库存' }}
        </ElButton>
      </form>
    </article>
    <template #footer><ElButton :disabled="!!saving" @click="emit('close')">关闭</ElButton></template>
  </ElDialog>
</template>

<style scoped>
.inventory-row{display:flex;align-items:center;justify-content:space-between;gap:12px;padding:12px 0}
.inventory-row form{display:flex;align-items:center;gap:8px}
</style>
